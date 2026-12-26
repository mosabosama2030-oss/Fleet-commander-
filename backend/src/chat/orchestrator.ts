import type { LlmGateway } from '../ai/gateway.ts';
import type { LlmRequest, LlmResponse } from '../ai/contracts.ts';
import type { ToolFact, ToolName, ToolResult, ToolSource } from './tool-contract.ts';
import type { ReadOnlyAssistantTools } from './tools.ts';

export type CaptainChatGuard =
  | 'passed'
  | 'blocked_number'
  | 'blocked_citation'
  | 'llm_unavailable'
  | 'no_evidence'
  | 'action_requires_confirmation';

export type CaptainChatStatus = 'answered' | 'needs_confirmation' | 'refused';

export interface CaptainChatSource {
  readonly id: string;
  readonly key: string;
  readonly source: ToolSource;
  readonly evidence: ToolFact['evidence'];
  readonly asOf: string;
  readonly unit?: string;
}

export interface CaptainChatResult {
  readonly status: CaptainChatStatus;
  readonly answer: string;
  readonly guard: CaptainChatGuard;
  readonly tool: ToolName | null;
  readonly sources: readonly CaptainChatSource[];
  readonly requestId: string;
  readonly confirmationRequired: boolean;
}

export interface CaptainChatOrchestratorDeps {
  readonly tools: ReadOnlyAssistantTools;
  readonly gateway: Pick<LlmGateway, 'complete'>;
  readonly now: () => string;
}

export interface CaptainChatInput {
  readonly requestId: string;
  readonly message: string;
  /** Explicit structured input for offer_evaluate / advisor_guidance only. */
  readonly toolInput?: unknown;
  /** Optional UI-level route hint; still restricted to the closed tool union. */
  readonly toolName?: ToolName;
}

interface EvidenceBundle {
  readonly facts: readonly ToolFact[];
  readonly sources: readonly CaptainChatSource[];
  readonly promptText: string;
  readonly numericValues: ReadonlySet<number>;
}

const MAX_MESSAGE_CHARS = 4_000;
const GATEWAY_TIMEOUT_MS = 15_000;
const GATEWAY_OUTPUT_TOKENS = 256;

const ARABIC_DIGITS: Readonly<Record<string, string>> = Object.freeze({
  '٠': '0', '١': '1', '٢': '2', '٣': '3', '٤': '4',
  '٥': '5', '٦': '6', '٧': '7', '٨': '8', '٩': '9',
  '۰': '0', '۱': '1', '۲': '2', '۳': '3', '۴': '4',
  '۵': '5', '۶': '6', '۷': '7', '۸': '8', '۹': '9',
});

function normalizeDigits(value: string): string {
  return value.replace(/[٠-٩۰-۹]/g, (digit) => ARABIC_DIGITS[digit] ?? digit);
}

function normalizeQuestion(value: string): string {
  return normalizeDigits(value)
    .toLowerCase()
    .replace(/[\u064B-\u065F\u0670]/g, '')
    .replace(/[أإآ]/g, 'ا')
    .replace(/ى/g, 'ي')
    .replace(/ة/g, 'ه')
    .replace(/[ـ]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

const ACTION_PATTERNS: readonly RegExp[] = [
  /(?:اقبل|قبول)\s+(?:الرحله|العرض|المشوار|الطلب)/u,
  /(?:ارفض|رفض)\s+(?:الرحله|العرض|المشوار|الطلب)/u,
  /(?:سيب|اترك)\s+(?:الرحله|العرض|المشوار|الطلب)/u,
  /(?:اقفل|اغلق|انهي|انه)\s+(?:الشيفت|الورديه)/u,
  /(?:سجل|اضف|سجّل)\s+(?:رحله|مشوار)/u,
  /(?:ابدأ|ابدا|شغل)\s+(?:الورديه|الشيفت)/u,
  /(?:انه|انهي|اقفل)\s+(?:الرحله|المشوار)/u,
  /\b(?:accept|reject|skip)\s+(?:the\s+)?(?:ride|offer|trip)\b/i,
  /\b(?:close|end|start)\s+(?:the\s+)?(?:shift|trip)\b/i,
  /\b(?:record|log)\s+(?:a\s+)?(?:ride|trip)\b/i,
];

function isActionRequest(message: string): boolean {
  const normalized = normalizeQuestion(message);
  return ACTION_PATTERNS.some((pattern) => pattern.test(normalized));
}

/** Deterministic routing: the LLM never chooses its own tools. */
export function selectCaptainChatTool(message: string): ToolName {
  const normalized = normalizeQuestion(message);
  if (/(هدف|صافي|صافي الربح|متبقي|الفجوه|المطلوب في الساعه|shift goal|net target|net profit)/u.test(normalized)) {
    return 'shift_goal';
  }
  if (/(الرحلات الاخيره|اخر الرحلات|عدد الرحلات|اجمالي الاجور|كل منصه|trips recent|recent trips|fares by platform)/u.test(normalized)) {
    return 'trips_recent';
  }
  if (/(قيم العرض|حلل العرض|تحليل العرض|تقييم الرحله|offer evaluate|evaluate offer)/u.test(normalized)) {
    return 'offer_evaluate';
  }
  if (/(انصحني|بماذا تنصح|ما الافضل|ماذا افعل|ارشاد|نصيحه|advisor guidance|what should i do|advise me)/u.test(normalized)) {
    return 'advisor_guidance';
  }
  return 'shift_state';
}

function refused(
  requestId: string,
  tool: ToolName | null,
  guard: CaptainChatGuard,
  answer: string,
  status: CaptainChatStatus = 'refused',
): CaptainChatResult {
  return Object.freeze({
    status,
    answer,
    guard,
    tool,
    sources: Object.freeze([]),
    requestId,
    confirmationRequired: status === 'needs_confirmation',
  });
}

function sourceId(index: number): string {
  return `S${index + 1}`;
}

function buildEvidenceBundle(facts: readonly ToolFact[]): EvidenceBundle {
  const sources: CaptainChatSource[] = [];
  const numericValues = new Set<number>();
  const rows: string[] = [];

  facts.forEach((fact, index) => {
    const id = sourceId(index);
    const source: CaptainChatSource = Object.freeze({
      id,
      key: fact.key,
      source: fact.source,
      evidence: fact.evidence,
      asOf: fact.asOf,
      ...(fact.unit === undefined ? {} : { unit: fact.unit }),
    });
    sources.push(source);
    if (typeof fact.value === 'number' && Number.isFinite(fact.value)) {
      numericValues.add(fact.value);
    }
    const unit = fact.unit ? ` ${fact.unit}` : '';
    rows.push(`[${id}] ${fact.key} = ${String(fact.value)}${unit}; evidence=${fact.evidence}; asOf=${fact.asOf}`);
  });

  return Object.freeze({
    facts: Object.freeze([...facts]),
    sources: Object.freeze(sources),
    promptText: rows.join('\n'),
    numericValues,
  });
}

function deterministicAnswer(bundle: EvidenceBundle): string {
  return [
    'البيانات المتاحة من أدوات Fleet Commander:',
    ...bundle.facts.map((fact, index) => {
      const unit = fact.unit ? ` ${fact.unit}` : '';
      return `- ${fact.key}: ${String(fact.value)}${unit} [${sourceId(index)}]`;
    }),
  ].join('\n');
}

/** Extracts explicit numeric literals; citation labels are removed first. */
function numericLiterals(answer: string): readonly number[] {
  const withoutCitations = answer.replace(/\[S\d+\]/g, ' ');
  const normalized = normalizeDigits(withoutCitations);
  const matches = normalized.match(/[-+]?\d[\d,٬٫.]*/gu) ?? [];
  const values: number[] = [];
  for (const match of matches) {
    const canonical = match.replace(/[,٬]/g, '').replace(/٫/g, '.').replace(/\.$/, '');
    if (canonical === '' || canonical === '+' || canonical === '-') continue;
    const value = Number(canonical);
    if (!Number.isFinite(value)) {
      values.push(Number.NaN);
    } else {
      values.push(value);
    }
  }
  return Object.freeze(values);
}

function citationState(answer: string, sources: readonly CaptainChatSource[]): 'valid' | 'missing' | 'invalid' {
  const citations = [...answer.matchAll(/\[(S\d+)\]/g)].map((match) => match[1] ?? '');
  if (citations.length === 0) return 'missing';
  const available = new Set(sources.map((source) => source.id));
  return citations.every((citation) => available.has(citation)) ? 'valid' : 'invalid';
}

function hasOnlyGroundedNumbers(answer: string, allowed: ReadonlySet<number>): boolean {
  return numericLiterals(answer).every((value) => Number.isFinite(value) && allowed.has(value));
}

function systemPrompt(): string {
  return [
    'أنت مساعد الكابتن في Fleet Commander.',
    'أجب بالعربية الواضحة اعتمادًا حصريًا على حقائق الأدوات الموجودة بين EVIDENCE_START وEVIDENCE_END.',
    'كل حقيقة تعرضها يجب أن تتبعها إحالة مصدر مثل [S1]. استخدم أرقام الحقائق كما هي حرفيًا ولا تحسب أو تحوّل أو تستنتج أرقامًا جديدة.',
    'لا تعتبر أسماء المصادر أو معرّفاتها حقائق مالية. لا تخمّن ولا تكمل البيانات الناقصة. إن لم تكف الأدلة، صرّح بأن البيانات غير كافية.',
    'هذه المحادثة للقراءة والاقتراح فقط. لا تنفذ قبولًا أو رفضًا أو تسجيلًا أو إغلاقًا لأي شيء.',
    'أعد نصًا عاديًا فقط. لا تنشئ مراجع جديدة.',
  ].join('\n');
}

function validRequest(input: CaptainChatInput): string | null {
  if (typeof input.requestId !== 'string' || input.requestId.trim() === '' || input.requestId.length > 128) {
    return 'معرّف الطلب غير صالح؛ لم يبدأ أي استدعاء.';
  }
  if (typeof input.message !== 'string' || input.message.trim() === '' || input.message.length > MAX_MESSAGE_CHARS) {
    return 'نص السؤال فارغ أو يتجاوز الحد المسموح؛ لم يبدأ أي استدعاء.';
  }
  return null;
}

export async function orchestrateCaptainChat(
  deps: CaptainChatOrchestratorDeps,
  input: CaptainChatInput,
): Promise<CaptainChatResult> {
  const validationMessage = validRequest(input);
  if (validationMessage) {
    return refused(input.requestId, null, 'no_evidence', validationMessage);
  }

  if (isActionRequest(input.message)) {
    return refused(
      input.requestId,
      null,
      'action_requires_confirmation',
      'هذا طلب إجراء يغيّر حالة التشغيل. لم أستدعِ أي أداة أو نموذج ولم أنفّذ شيئًا. يلزم عرض الإجراء المقترح والحصول على تأكيد صريح من الكابتن عبر مسار التأكيد المخصص.',
      'needs_confirmation',
    );
  }

  const toolName = input.toolName ?? selectCaptainChatTool(input.message);
  const toolResult: ToolResult = deps.tools.execute(toolName, input.toolInput);

  if (toolResult.status === 'refused') {
    return refused(
      input.requestId,
      toolName,
      'no_evidence',
      toolResult.refusal.message || 'لا توجد أدلة موثقة كافية للإجابة؛ لم يتم إنشاء أرقام.',
    );
  }

  if (toolResult.facts.length === 0) {
    return refused(
      input.requestId,
      toolName,
      'no_evidence',
      'لم تُرجع الأداة حقائق موثقة؛ لا توجد أدلة كافية للإجابة ولا يمكن إنشاء أرقام.',
    );
  }

  const bundle = buildEvidenceBundle(toolResult.facts);
  if (bundle.sources.length === 0 || bundle.promptText === '') {
    return refused(
      input.requestId,
      toolName,
      'no_evidence',
      'تعذر بناء حزمة أدلة ذات مصادر؛ لم يتم استدعاء النموذج.',
    );
  }

  const fallback = deterministicAnswer(bundle);
  const request: LlmRequest = {
    requestId: input.requestId,
    purpose: 'captain_chat',
    messages: [
      { role: 'system', content: systemPrompt() },
      {
        role: 'user',
        content: [
          'QUESTION_START',
          input.message,
          'QUESTION_END',
          'EVIDENCE_START',
          bundle.promptText,
          'EVIDENCE_END',
        ].join('\n'),
      },
    ],
    maxOutputTokens: GATEWAY_OUTPUT_TOKENS,
    responseFormat: 'text',
    timeoutMs: GATEWAY_TIMEOUT_MS,
  };

  let response: LlmResponse;
  try {
    response = await deps.gateway.complete(request);
  } catch {
    return Object.freeze({
      status: 'answered',
      answer: fallback,
      guard: 'llm_unavailable',
      tool: toolName,
      sources: bundle.sources,
      requestId: input.requestId,
      confirmationRequired: false,
    });
  }

  const citations = citationState(response.text, bundle.sources);
  if (!hasOnlyGroundedNumbers(response.text, bundle.numericValues)) {
    return Object.freeze({
      status: 'answered',
      answer: fallback,
      guard: 'blocked_number',
      tool: toolName,
      sources: bundle.sources,
      requestId: input.requestId,
      confirmationRequired: false,
    });
  }
  if (citations !== 'valid') {
    return Object.freeze({
      status: 'answered',
      answer: fallback,
      guard: 'blocked_citation',
      tool: toolName,
      sources: bundle.sources,
      requestId: input.requestId,
      confirmationRequired: false,
    });
  }

  return Object.freeze({
    status: 'answered',
    answer: response.text.trim(),
    guard: 'passed',
    tool: toolName,
    sources: bundle.sources,
    requestId: input.requestId,
    confirmationRequired: false,
  });
}
