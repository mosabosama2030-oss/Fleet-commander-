import { buildAdvisorGuidance } from './advisor-guidance.ts';
import type {
  AdvisorDriverState,
  AdvisorEvidence,
  AdvisorGuidanceCard,
  AdvisorGuidanceInput,
  AdvisorGuidanceResult,
  AdvisorPriority,
  AdvisorShiftState,
} from './advisor-guidance.ts';
import type { ManualOfferAdvisorResult } from './manual-offer-advisor.ts';
import type { ManualOfferIntakeIssue, ManualOfferIntakeIssueCode } from './manual-offer-intake.ts';
import type { OfferDecisionMetrics, OfferDecisionReason } from './offer-decision.ts';

export type AdvisorBriefingStatus =
  | 'safety_only'
  | 'context_rejected'
  | 'action_required'
  | 'informational';

export interface AdvisorBriefingResult {
  readonly status: AdvisorBriefingStatus;
  readonly mode: 'normal' | 'safety_only';
  readonly canInteract: boolean;
  readonly priority: AdvisorPriority;
  readonly headline: string;
  readonly summary: string;
  readonly nextAction: string | null;
  readonly evidence: AdvisorEvidence;
  readonly cards: readonly AdvisorGuidanceCard[];
}

type UnknownRecord = Record<string, unknown>;

const INPUT_KEYS = ['driverState', 'shiftState', 'offer', 'selfReportedFatigue'] as const;
const SHIFT_STATES = ['not_started', 'active', 'paused', 'ended'] as const;
const FATIGUE_LEVELS = ['okay', 'tired', 'very_tired'] as const;
const PRIORITY_RANK: Readonly<Record<AdvisorPriority, number>> = {
  critical: 4,
  high: 3,
  normal: 2,
  info: 1,
};

const OFFER_REASONS: readonly OfferDecisionReason[] = [
  'POLICY_NOT_APPROVED',
  'POLICY_INVALID',
  'OFFER_INVALID',
  'CALCULATION_OVERFLOW',
  'OFFER_STALE',
  'LOW_CONFIDENCE',
  'CURRENCY_MISMATCH',
  'PLATFORM_FEE_UNKNOWN',
  'PICKUP_TIME_LIMIT',
  'TOTAL_TIME_LIMIT',
  'BELOW_SKIP_FLOOR',
  'BETWEEN_DECISION_FLOORS',
  'AT_OR_ABOVE_ACCEPT_FLOOR',
];

const INTAKE_ISSUE_CODES: readonly ManualOfferIntakeIssueCode[] = [
  'MISSING_FIELD',
  'UNSUPPORTED_FIELD',
  'INVALID_TYPE',
  'INVALID_FORMAT',
  'PRECISION_LOSS',
  'OUT_OF_RANGE',
  'UNSUPPORTED_VALUE',
  'INVALID_TIMESTAMP',
  'INVALID_CONFIDENCE',
];

const METRIC_KEYS = [
  'fareMinor',
  'platformFeeMinor',
  'knownVariableCostMinor',
  'knownContributionMinor',
  'totalDistanceMeters',
  'totalTimeSeconds',
  'knownContributionPerHourMinor',
  'metricBasis',
  'timeBasis',
] as const;

function isPlainObject(value: unknown): value is object {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) return false;
  const prototype = Object.getPrototypeOf(value);
  return prototype === Object.prototype || prototype === null;
}

/**
 * Copies JSON-like own data properties and rejects unknown keys and accessors.
 * Copying prevents downstream guidance from invoking getters on untrusted objects.
 */
function copyOwnDataRecord(value: unknown, allowedKeys: readonly string[]): UnknownRecord | null {
  if (!isPlainObject(value)) return null;

  const output: UnknownRecord = Object.create(null) as UnknownRecord;
  for (const key of Reflect.ownKeys(value)) {
    if (typeof key !== 'string' || !allowedKeys.includes(key)) return null;
    const descriptor = Object.getOwnPropertyDescriptor(value, key);
    if (!descriptor || !Object.prototype.hasOwnProperty.call(descriptor, 'value')) return null;
    output[key] = descriptor.value;
  }
  return output;
}

function hasExactKeys(value: UnknownRecord, expected: readonly string[]): boolean {
  return Reflect.ownKeys(value).length === expected.length
    && expected.every((key) => Object.prototype.hasOwnProperty.call(value, key));
}

function copyDenseArray(value: unknown, maximumLength = 64): unknown[] | null {
  if (!Array.isArray(value) || Object.getPrototypeOf(value) !== Array.prototype) return null;
  const lengthDescriptor = Object.getOwnPropertyDescriptor(value, 'length');
  const length = lengthDescriptor?.value;
  if (typeof length !== 'number' || !Number.isSafeInteger(length) || length < 0 || length > maximumLength) {
    return null;
  }

  const keys = Reflect.ownKeys(value);
  if (keys.length !== length + 1 || !keys.includes('length')) return null;

  const copied: unknown[] = [];
  for (let index = 0; index < length; index += 1) {
    const descriptor = Object.getOwnPropertyDescriptor(value, String(index));
    if (!descriptor || !Object.prototype.hasOwnProperty.call(descriptor, 'value')) return null;
    copied.push(descriptor.value);
  }
  return copied;
}

function isOneOf<T extends string>(value: unknown, choices: readonly T[]): value is T {
  return typeof value === 'string' && choices.includes(value as T);
}

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length > 0;
}

function isSafeInteger(value: unknown, allowNegative = false): value is number {
  return typeof value === 'number'
    && Number.isSafeInteger(value)
    && (allowNegative || value >= 0);
}

function normalizeMetrics(value: unknown): OfferDecisionMetrics | null {
  const record = copyOwnDataRecord(value, METRIC_KEYS);
  if (!record || !hasExactKeys(record, METRIC_KEYS)) return null;

  if (!isSafeInteger(record.fareMinor)
    || !isSafeInteger(record.platformFeeMinor)
    || !isSafeInteger(record.knownVariableCostMinor)
    || !isSafeInteger(record.knownContributionMinor, true)
    || !isSafeInteger(record.totalDistanceMeters)
    || !isSafeInteger(record.totalTimeSeconds)
    || record.totalTimeSeconds <= 0
    || !isSafeInteger(record.knownContributionPerHourMinor, true)
    || record.metricBasis !== 'known-variable-contribution-only'
    || record.timeBasis !== 'pickup-plus-trip-eta-only') {
    return null;
  }

  return {
    fareMinor: record.fareMinor,
    platformFeeMinor: record.platformFeeMinor,
    knownVariableCostMinor: record.knownVariableCostMinor,
    knownContributionMinor: record.knownContributionMinor,
    totalDistanceMeters: record.totalDistanceMeters,
    totalTimeSeconds: record.totalTimeSeconds,
    knownContributionPerHourMinor: record.knownContributionPerHourMinor,
    metricBasis: 'known-variable-contribution-only',
    timeBasis: 'pickup-plus-trip-eta-only',
  };
}

function normalizeIssues(value: unknown): readonly ManualOfferIntakeIssue[] | null {
  const rawIssues = copyDenseArray(value);
  if (!rawIssues || rawIssues.length === 0) return null;

  const issues: ManualOfferIntakeIssue[] = [];
  for (const rawIssue of rawIssues) {
    const issue = copyOwnDataRecord(rawIssue, ['field', 'code']);
    if (!issue || !hasExactKeys(issue, ['field', 'code'])
      || !isNonEmptyString(issue.field)
      || !isOneOf(issue.code, INTAKE_ISSUE_CODES)) {
      return null;
    }
    issues.push({ field: issue.field, code: issue.code });
  }
  return issues;
}

function normalizeOfferResult(value: unknown): ManualOfferAdvisorResult | null {
  const record = copyOwnDataRecord(value, [
    'status',
    'decision',
    'reasons',
    'issues',
    'metrics',
    'policyVersion',
    'result',
  ]);
  if (!record) return null;

  if (record.status === 'rejected') {
    if (!hasExactKeys(record, ['status', 'decision', 'reasons', 'issues', 'metrics', 'policyVersion'])
      || record.decision !== 'wait'
      || record.metrics !== null
      || record.policyVersion !== null) {
      return null;
    }

    const reasons = copyDenseArray(record.reasons, 1);
    const issues = normalizeIssues(record.issues);
    if (!reasons || reasons.length !== 1 || reasons[0] !== 'OFFER_INPUT_REJECTED' || !issues) return null;

    return {
      status: 'rejected',
      decision: 'wait',
      reasons: ['OFFER_INPUT_REJECTED'],
      issues,
      metrics: null,
      policyVersion: null,
    };
  }

  if (record.status !== 'evaluated' || !hasExactKeys(record, ['status', 'result'])) return null;

  const result = copyOwnDataRecord(record.result, [
    'decision',
    'status',
    'reasons',
    'metrics',
    'policyVersion',
  ]);
  if (!result || !hasExactKeys(result, ['decision', 'status', 'reasons', 'metrics', 'policyVersion'])) {
    return null;
  }

  const reasons = copyDenseArray(result.reasons, OFFER_REASONS.length);
  if (!reasons || reasons.length === 0 || !reasons.every((reason) => isOneOf(reason, OFFER_REASONS))) {
    return null;
  }

  if (result.status === 'blocked') {
    if (result.decision !== 'wait' || result.metrics !== null || result.policyVersion !== null) return null;
    return {
      status: 'evaluated',
      result: {
        decision: 'wait',
        status: 'blocked',
        reasons: reasons as OfferDecisionReason[],
        metrics: null,
        policyVersion: null,
      },
    };
  }

  if (result.status !== 'evaluated'
    || !isOneOf(result.decision, ['accept', 'skip', 'wait'] as const)
    || !isNonEmptyString(result.policyVersion)) {
    return null;
  }

  const metrics = normalizeMetrics(result.metrics);
  if (!metrics) return null;

  if (result.decision === 'accept'
    && (reasons.length !== 1 || reasons[0] !== 'AT_OR_ABOVE_ACCEPT_FLOOR')) return null;
  if (result.decision === 'skip'
    && (reasons.length !== 1
      || !['PICKUP_TIME_LIMIT', 'TOTAL_TIME_LIMIT', 'BELOW_SKIP_FLOOR'].includes(String(reasons[0])))) return null;
  if (result.decision === 'wait'
    && (reasons.length !== 1 || reasons[0] !== 'BETWEEN_DECISION_FLOORS')) return null;

  return {
    status: 'evaluated',
    result: {
      decision: result.decision,
      status: 'evaluated',
      reasons: reasons as OfferDecisionReason[],
      metrics,
      policyVersion: result.policyVersion,
    },
  };
}

type NormalizedInput =
  | { readonly kind: 'safety'; readonly driverState: AdvisorDriverState }
  | { readonly kind: 'invalid' }
  | { readonly kind: 'valid'; readonly input: AdvisorGuidanceInput };

function normalizeInput(value: unknown): NormalizedInput {
  const record = copyOwnDataRecord(value, INPUT_KEYS);
  if (!record) return { kind: 'invalid' };

  if (record.driverState !== 'parked') {
    return {
      kind: 'safety',
      driverState: record.driverState === 'driving' ? 'driving' : 'unknown',
    };
  }

  if (!isOneOf(record.shiftState, SHIFT_STATES)) return { kind: 'invalid' };

  const normalized: {
    driverState: 'parked';
    shiftState: AdvisorShiftState;
    offer?: ManualOfferAdvisorResult | null;
    selfReportedFatigue?: AdvisorGuidanceInput['selfReportedFatigue'];
  } = {
    driverState: 'parked',
    shiftState: record.shiftState,
  };

  if (Object.prototype.hasOwnProperty.call(record, 'offer')) {
    if (record.offer === null || record.offer === undefined) {
      normalized.offer = record.offer;
    } else {
      const offer = normalizeOfferResult(record.offer);
      if (!offer) return { kind: 'invalid' };
      normalized.offer = offer;
    }
  }

  if (Object.prototype.hasOwnProperty.call(record, 'selfReportedFatigue')) {
    if (record.selfReportedFatigue !== null
      && record.selfReportedFatigue !== undefined
      && !isOneOf(record.selfReportedFatigue, FATIGUE_LEVELS)) {
      return { kind: 'invalid' };
    }
    normalized.selfReportedFatigue = record.selfReportedFatigue as AdvisorGuidanceInput['selfReportedFatigue'];
  }

  return { kind: 'valid', input: normalized };
}

function safetyBriefing(
  status: 'safety_only' | 'context_rejected',
  guidance: AdvisorGuidanceResult,
): AdvisorBriefingResult {
  const card = guidance.cards[0] ?? {
    code: 'safety.context_invalid',
    category: 'safety' as const,
    priority: 'high' as const,
    title: 'توقف مؤقت — تعذّر التحقق من السياق',
    message: 'تعذّر التحقق من حالة السائق أو بيانات المستشار. أوقفت التوصيات وخطوات التفاعل حفاظًا على السلامة.',
    nextStep: null,
    evidence: 'UNKNOWN' as const,
    requiresParked: false,
  };

  return {
    status,
    mode: 'safety_only',
    canInteract: false,
    priority: card.priority,
    headline: card.title,
    summary: card.message,
    nextAction: null,
    evidence: card.evidence,
    cards: [card],
  };
}

function invalidContextBriefing(): AdvisorBriefingResult {
  const card: AdvisorGuidanceCard = {
    code: 'safety.context_invalid',
    category: 'safety',
    priority: 'high',
    title: 'توقف مؤقت — تعذّر التحقق من السياق',
    message: 'بعض مدخلات المستشار غير صالحة أو غير مكتملة. أوقفت التوصيات وخطوات التفاعل؛ راجع البيانات بعد التوقف في مكان آمن.',
    nextStep: null,
    evidence: 'UNKNOWN',
    requiresParked: false,
  };

  return safetyBriefing('context_rejected', {
    mode: 'safety_only',
    canInteract: false,
    cards: [card],
  });
}

function summarizeGuidance(guidance: AdvisorGuidanceResult): AdvisorBriefingResult {
  if (guidance.mode === 'safety_only' || !guidance.canInteract) {
    return safetyBriefing('safety_only', guidance);
  }

  let lead: AdvisorGuidanceCard | undefined;
  for (const card of guidance.cards) {
    if (!lead || PRIORITY_RANK[card.priority] > PRIORITY_RANK[lead.priority]) lead = card;
  }
  if (!lead) return invalidContextBriefing();

  const status: AdvisorBriefingStatus = lead.priority === 'critical' || lead.priority === 'high'
    ? 'action_required'
    : 'informational';

  return {
    status,
    mode: 'normal',
    canInteract: true,
    priority: lead.priority,
    headline: lead.title,
    summary: lead.message,
    nextAction: lead.nextStep,
    evidence: lead.evidence,
    cards: guidance.cards,
  };
}

/**
 * Builds a deterministic, priority-ordered top-line briefing from untrusted runtime input.
 * Unknown or malformed driver context fails closed to a single safety card.
 * No clock, network, GPS, LLM, platform API, storage, or financial policy is accessed.
 */
export function buildAdvisorBriefing(input: unknown): AdvisorBriefingResult {
  try {
    const normalized = normalizeInput(input);

    if (normalized.kind === 'safety') {
      const guidance = buildAdvisorGuidance({
        driverState: normalized.driverState,
        shiftState: 'not_started',
      });
      return summarizeGuidance(guidance);
    }

    if (normalized.kind === 'invalid') return invalidContextBriefing();

    return summarizeGuidance(buildAdvisorGuidance(normalized.input));
  } catch {
    return invalidContextBriefing();
  }
}
