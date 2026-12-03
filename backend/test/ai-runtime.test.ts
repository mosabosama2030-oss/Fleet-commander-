import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  LlmError,
  MemoryBudgetStore,
  SAFE_DEFAULT_CONFIG,
} from '../src/ai/contracts.ts';
import type { GatewayConfig, LlmRequest } from '../src/ai/contracts.ts';
import { createLlmRuntime } from '../src/ai/providers/runtime.ts';
import * as PublicApi from '../src/index.ts';

function enabledVoiceConfig(providers: string[]): GatewayConfig {
  return {
    ...SAFE_DEFAULT_CONFIG,
    enabled: true,
    purposes: {
      ...SAFE_DEFAULT_CONFIG.purposes,
      voice_understanding: {
        enabled: true,
        providers,
        maxOutputTokens: 128,
        maxInputChars: 1_000,
      },
    },
    budget: { maxRequestsPerDay: 5, maxTokensPerDay: 5_000 },
  };
}

const request: LlmRequest = {
  requestId: 'runtime-test-001',
  purpose: 'voice_understanding',
  messages: [
    { role: 'system', content: 'Return JSON only.' },
    { role: 'user', content: 'سجل رحلة أوبر ٨٥' },
  ],
  maxOutputTokens: 64,
  responseFormat: 'json',
  timeoutMs: 1_500,
};

function mockCompletion(): Response {
  return new Response(JSON.stringify({
    id: 'synthetic-completion',
    model: 'mistral-small-2603',
    choices: [{
      index: 0,
      finish_reason: 'stop',
      message: {
        role: 'assistant',
        content: '{"kind":"record_trip","platform":"uber","fare_egp":85}',
      },
    }],
    usage: { prompt_tokens: 18, completion_tokens: 12 },
  }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('LLM runtime composition', () => {
  it('defaults to the closed Gateway even when a provider key exists', async () => {
    let calls = 0;
    const runtime = createLlmRuntime({
      environment: {
        FC_MISTRAL_API_KEY: 'synthetic-mistral-key',
        FC_GROQ_API_KEY: 'synthetic-groq-key',
      },
      clock: { now: () => new Date('2026-11-30T18:00:00Z') },
      fetcher: (async () => {
        calls += 1;
        return mockCompletion();
      }) as typeof fetch,
    });

    assert.deepEqual(runtime.enabledPurposes, []);
    assert.deepEqual(runtime.providers.map((provider) => provider.id), ['mistral-small-4', 'groq-gpt-oss-20b']);
    await assert.rejects(
      () => runtime.gateway.complete(request),
      (error: unknown) => error instanceof LlmError && error.code === 'DISABLED',
    );
    assert.equal(calls, 0);
  });

  it('snapshots server config so post-construction mutation cannot enable a provider', async () => {
    const mutableConfig = JSON.parse(JSON.stringify(SAFE_DEFAULT_CONFIG)) as {
      enabled: boolean;
      purposes: Record<'voice_understanding' | 'insights_summary' | 'expense_classification', {
        enabled: boolean;
        providers: string[];
        maxOutputTokens: number;
        maxInputChars: number;
      }>;
      budget: { maxRequestsPerDay: number; maxTokensPerDay: number };
      breaker: { failures: number; cooldownMs: number };
    };
    let calls = 0;
    const runtime = createLlmRuntime({
      environment: { FC_MISTRAL_API_KEY: 'synthetic-mistral-key' },
      clock: { now: () => new Date('2026-11-30T18:00:00Z') },
      config: mutableConfig,
      fetcher: (async () => {
        calls += 1;
        return mockCompletion();
      }) as typeof fetch,
    });

    mutableConfig.enabled = true;
    mutableConfig.purposes.voice_understanding!.enabled = true;
    mutableConfig.purposes.voice_understanding!.providers = ['mistral-small-4'];
    mutableConfig.budget = { maxRequestsPerDay: 5, maxTokensPerDay: 5_000 };

    await assert.rejects(
      () => runtime.gateway.complete(request),
      (error: unknown) => error instanceof LlmError && error.code === 'DISABLED',
    );
    assert.equal(calls, 0);
  });

  it('requires an explicit budget store before enabling a purpose', () => {
    assert.throws(
      () => createLlmRuntime({
        environment: { FC_MISTRAL_API_KEY: 'synthetic-mistral-key' },
        clock: { now: () => new Date('2026-11-30T18:00:00Z') },
        config: enabledVoiceConfig(['mistral-small-4']),
      }),
      /explicit BudgetStore/,
    );
  });

  it('rejects an enabled purpose when none of its configured provider keys exists', () => {
    assert.throws(
      () => createLlmRuntime({
        environment: {},
        clock: { now: () => new Date('2026-11-30T18:00:00Z') },
        config: enabledVoiceConfig(['mistral-small-4']),
        budgetStore: new MemoryBudgetStore(),
      }),
      /No configured API key matches/,
    );
  });

  it('rejects text-only providers for JSON-driven voice understanding', () => {
    assert.throws(
      () => createLlmRuntime({
        environment: { FC_GEMINI_API_KEY: 'synthetic-gemini-key' },
        clock: { now: () => new Date('2026-11-30T18:00:00Z') },
        config: enabledVoiceConfig(['gemini-flash-lite']),
        budgetStore: new MemoryBudgetStore(),
      }),
      /JSON-capable provider/,
    );
  });

  it('rejects unknown and duplicate provider IDs in an enabled policy', () => {
    const common = {
      environment: { FC_MISTRAL_API_KEY: 'synthetic-mistral-key' },
      clock: { now: () => new Date('2026-11-30T18:00:00Z') },
      budgetStore: new MemoryBudgetStore(),
    };
    assert.throws(
      () => createLlmRuntime({ ...common, config: enabledVoiceConfig(['made-up-provider']) }),
      /Unknown provider id/,
    );
    assert.throws(
      () => createLlmRuntime({
        ...common,
        config: enabledVoiceConfig(['mistral-small-4', 'mistral-small-4']),
      }),
      /Duplicate provider id/,
    );
  });

  it('routes through the Gateway to the configured JSON-capable fallback provider', async () => {
    const calls: { url: string; authorization: string | null }[] = [];
    const runtime = createLlmRuntime({
      environment: { FC_MISTRAL_API_KEY: 'synthetic-mistral-key' },
      clock: { now: () => new Date('2026-11-30T18:00:00Z') },
      config: enabledVoiceConfig(['openrouter-gemma-4', 'mistral-small-4']),
      budgetStore: new MemoryBudgetStore(),
      fetcher: (async (input: string | URL | Request, init?: RequestInit) => {
        calls.push({
          url: String(input),
          authorization: new Headers(init?.headers).get('authorization'),
        });
        return mockCompletion();
      }) as typeof fetch,
    });

    const result = await runtime.gateway.complete(request);
    assert.equal(result.provider, 'mistral-small-4');
    assert.equal(result.text, '{"kind":"record_trip","platform":"uber","fare_egp":85}');
    assert.deepEqual(result.attempts, [
      { provider: 'openrouter-gemma-4', outcome: 'PROVIDER_UNAVAILABLE' },
      { provider: 'mistral-small-4', outcome: 'ok' },
    ]);
    assert.deepEqual(calls, [{
      url: 'https://api.mistral.ai/v1/chat/completions',
      authorization: 'Bearer synthetic-mistral-key',
    }]);
    assert.deepEqual(runtime.enabledPurposes, ['voice_understanding']);
    assert.equal(JSON.stringify(runtime).includes('synthetic-mistral-key'), false);
  });
});


describe('public LLM API guardrails', () => {
  it('exposes model access through the Gateway runtime, not raw provider factories', () => {
    assert.equal(typeof PublicApi.createLlmRuntime, 'function');
    assert.equal('createOpenAICompatibleProvider' in PublicApi, false);
    assert.equal('createConfiguredLlmProviders' in PublicApi, false);
  });
});
