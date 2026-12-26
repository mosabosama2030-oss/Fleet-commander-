import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import type { LlmRequest, LlmResponse } from '../src/ai/contracts.ts';
import type { ReadOnlyAssistantTools } from '../src/chat/tools.ts';
import {
  orchestrateCaptainChat,
  selectCaptainChatTool,
} from '../src/chat/orchestrator.ts';
import type { ToolResult } from '../src/chat/tool-contract.ts';

const requestId = 'captain-chat-test-001';

function evidenceResult(value = 10_000): ToolResult {
  return {
    status: 'ok',
    tool: 'shift_goal',
    asOf: '2026-12-26T07:00:00.000Z',
    facts: [{
      key: 'shift_goal.gapToTargetMinor',
      value,
      unit: 'EGP_MINOR',
      evidence: 'DERIVED',
      source: { kind: 'derived', ref: 'shift-goal:shift-1:gross-fees-costs' },
      asOf: '2026-12-26T07:00:00.000Z',
    }],
  };
}

function gatewayResponse(text: string): LlmResponse {
  return {
    requestId,
    provider: 'test-provider',
    model: 'test-model',
    text,
    finishReason: 'stop',
    usage: { inputTokens: 10, outputTokens: 10 },
    latencyMs: 5,
    attempts: [{ provider: 'test-provider', outcome: 'ok' }],
  };
}

function harness(options: {
  readonly toolResult?: ToolResult;
  readonly responseText?: string;
  readonly gatewayError?: boolean;
} = {}) {
  const calls: Array<{ name: string; input: unknown }> = [];
  const gatewayCalls: LlmRequest[] = [];
  const tools: ReadOnlyAssistantTools = {
    execute(name, input) {
      calls.push({ name, input });
      return options.toolResult ?? evidenceResult();
    },
  };
  const gateway = {
    async complete(request: LlmRequest): Promise<LlmResponse> {
      gatewayCalls.push(request);
      if (options.gatewayError) throw new Error('provider unavailable');
      return gatewayResponse(options.responseText ?? 'المبلغ ١٠٬٠٠٠ قرش [S1]');
    },
  };
  return {
    calls,
    gatewayCalls,
    tools,
    gateway,
    now: () => '2026-12-26T07:00:00.000Z',
  };
}

describe('FC-ASST-04 evidence-grounded captain chat orchestration', () => {
  it('routes common captain questions deterministically without asking the model to select tools', () => {
    assert.equal(selectCaptainChatTool('ما حالة الوردية الحالية؟'), 'shift_state');
    assert.equal(selectCaptainChatTool('ما صافي الربح والفجوة حتى الهدف؟'), 'shift_goal');
    assert.equal(selectCaptainChatTool('اعرض الرحلات الأخيرة وإجمالي كل منصة'), 'trips_recent');
    assert.equal(selectCaptainChatTool('حلل العرض الحالي'), 'offer_evaluate');
    assert.equal(selectCaptainChatTool('بماذا تنصحني الآن؟'), 'advisor_guidance');
  });

  it('returns needs_confirmation for a requested action and makes zero tool or gateway calls', async () => {
    const h = harness();
    const result = await orchestrateCaptainChat(h, {
      requestId,
      message: 'اقبل الرحلة الحالية',
    });
    assert.equal(result.status, 'needs_confirmation');
    assert.equal(result.guard, 'action_requires_confirmation');
    assert.equal(result.confirmationRequired, true);
    assert.equal(result.tool, null);
    assert.equal(h.calls.length, 0);
    assert.equal(h.gatewayCalls.length, 0);
  });

  it('refuses when the selected tool provides no evidence and does not call the gateway', async () => {
    const h = harness({
      toolResult: {
        status: 'refused',
        tool: 'shift_goal',
        asOf: '2026-12-26T07:00:00.000Z',
        refusal: { reason: 'NO_DATA', message: 'لا توجد بيانات مالية موثقة.' },
      },
    });
    const result = await orchestrateCaptainChat(h, {
      requestId,
      message: 'ما صافي الربح؟',
    });
    assert.equal(result.status, 'refused');
    assert.equal(result.guard, 'no_evidence');
    assert.match(result.answer, /لا توجد بيانات مالية موثقة/);
    assert.equal(result.answer.match(/\d/g), null);
    assert.equal(h.gatewayCalls.length, 0);
  });

  it('replaces a model answer containing an unsupported number with deterministic evidence', async () => {
    const h = harness({ responseText: 'الفجوة الحالية ١٠٬٠٠١ قرش [S1]' });
    const result = await orchestrateCaptainChat(h, {
      requestId,
      message: 'ما الفجوة حتى الهدف؟',
    });
    assert.equal(result.status, 'answered');
    assert.equal(result.guard, 'blocked_number');
    assert.match(result.answer, /10000/);
    assert.doesNotMatch(result.answer, /10001/);
    assert.equal(result.sources.length, 1);
  });

  it('replaces a numeric answer without a valid [S1] citation', async () => {
    const h = harness({ responseText: 'المبلغ ١٠٬٠٠٠ قرش' });
    const result = await orchestrateCaptainChat(h, {
      requestId,
      message: 'ما الفجوة حتى الهدف؟',
    });
    assert.equal(result.status, 'answered');
    assert.equal(result.guard, 'blocked_citation');
    assert.match(result.answer, /\[S1\]/);
  });

  it('falls back to a deterministic answer when the gateway or provider is unavailable', async () => {
    const h = harness({ gatewayError: true });
    const result = await orchestrateCaptainChat(h, {
      requestId,
      message: 'ما الفجوة حتى الهدف؟',
    });
    assert.equal(result.status, 'answered');
    assert.equal(result.guard, 'llm_unavailable');
    assert.match(result.answer, /\[S1\]/);
    assert.equal(result.sources[0]?.source.ref, 'shift-goal:shift-1:gross-fees-costs');
  });

  it('accepts a grounded Arabic-Indic numeric answer with an issued citation', async () => {
    const h = harness({ responseText: 'الفجوة المسجلة ١٠٬٠٠٠ قرش [S1]' });
    const result = await orchestrateCaptainChat(h, {
      requestId,
      message: 'ما الفجوة حتى الهدف؟',
    });
    assert.equal(result.status, 'answered');
    assert.equal(result.guard, 'passed');
    assert.equal(result.answer, 'الفجوة المسجلة ١٠٬٠٠٠ قرش [S1]');
    assert.deepEqual(result.sources.map((source) => source.id), ['S1']);
    assert.equal(h.gatewayCalls.length, 1);
    assert.equal(h.gatewayCalls[0]?.purpose, 'captain_chat');
    assert.match(h.gatewayCalls[0]?.messages[1]?.content ?? '', /EVIDENCE_START/);
    assert.match(h.gatewayCalls[0]?.messages[1]?.content ?? '', /\[S1\]/);
  });
});
