import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  LlmGateway,
  SAFE_DEFAULT_CONFIG,
  buildChatConfig,
} from '../src/index.ts';
import type {
  LlmProvider,
  LlmRequest,
  ProviderResult,
  ChatModelCatalogEntry,
} from '../src/index.ts';

const catalog: readonly ChatModelCatalogEntry[] = [
  { providerId: 'groq-gpt-oss-20b', modelId: 'openai/gpt-oss-20b', active: true, chatCompatible: true },
  { providerId: 'gemini-flash-lite', modelId: 'gemini-3.1-flash-lite', active: true, chatCompatible: true },
  { providerId: 'mistral-small-4', modelId: 'mistral-small-4-latest', active: true, chatCompatible: true },
  { providerId: 'nvidia-specialized', modelId: 'nvidia-embed-v1', active: true, chatCompatible: false },
  { providerId: 'groq-inactive', modelId: 'old-groq-model', active: false, chatCompatible: true },
];

function environment(over: Record<string, string> = {}): Readonly<Record<string, string | undefined>> {
  return {
    FC_LLM_ENABLED: 'true',
    FC_CHAT_ENABLED: 'true',
    FC_CHAT_PROVIDERS: 'groq-gpt-oss-20b',
    FC_CHAT_MAX_REQUESTS_PER_DAY: '5',
    FC_CHAT_MAX_OUTPUT_TOKENS: '256',
    FC_CHAT_MAX_INPUT_CHARS: '4000',
    ...over,
  };
}

describe('FC-ASST-03 captain_chat environment configuration', () => {
  it('keeps the new purpose closed in the global safe defaults', () => {
    assert.equal(SAFE_DEFAULT_CONFIG.enabled, false);
    assert.equal(SAFE_DEFAULT_CONFIG.purposes.captain_chat.enabled, false);
    assert.deepEqual(SAFE_DEFAULT_CONFIG.purposes.captain_chat.providers, []);
    assert.equal(SAFE_DEFAULT_CONFIG.budget.maxRequestsPerDay, 0);
    assert.equal(SAFE_DEFAULT_CONFIG.budget.maxTokensPerDay, 0);
    const built = buildChatConfig({});
    assert.equal(built.config.enabled, false);
    assert.equal(built.config.purposes.captain_chat.enabled, false);
    assert.deepEqual(built.config.purposes.captain_chat.providers, []);
  });

  it('requires both FC_LLM_ENABLED and FC_CHAT_ENABLED before enabling captain_chat', () => {
    const gatewayOff = buildChatConfig(environment({ FC_LLM_ENABLED: 'false' }), catalog);
    assert.equal(gatewayOff.config.enabled, false);
    assert.equal(gatewayOff.config.purposes.captain_chat.enabled, false);
    assert.equal(gatewayOff.config.budget.maxRequestsPerDay, 0);

    const chatOff = buildChatConfig(environment({ FC_CHAT_ENABLED: 'false' }), catalog);
    assert.equal(chatOff.config.enabled, true);
    assert.equal(chatOff.config.purposes.captain_chat.enabled, false);
    assert.equal(chatOff.config.budget.maxRequestsPerDay, 0);
  });

  it('preserves configured provider order, ignores invalid and duplicate ids, and caps at three', () => {
    const built = buildChatConfig(environment({
      FC_CHAT_PROVIDERS: 'mistral-small-4,invalid-provider,groq-gpt-oss-20b,mistral-small-4,gemini-flash-lite,nvidia-specialized',
    }), catalog);
    assert.deepEqual(
      built.config.purposes.captain_chat.providers,
      ['mistral-small-4', 'groq-gpt-oss-20b', 'gemini-flash-lite'],
    );
    assert.deepEqual(built.diagnostics.providerIds, ['mistral-small-4', 'groq-gpt-oss-20b', 'gemini-flash-lite']);
  });

  it('accepts FC_CHAT_MODEL only from the installed active chat-compatible catalog', () => {
    const built = buildChatConfig(environment({
      FC_CHAT_PROVIDERS: 'gemini-flash-lite,groq-gpt-oss-20b',
      FC_CHAT_MODEL: 'openai/gpt-oss-20b',
    }), catalog);
    const purpose = built.config.purposes.captain_chat;
    assert.equal(purpose.modelId, 'openai/gpt-oss-20b');
    assert.deepEqual(purpose.providers, ['groq-gpt-oss-20b']);
    assert.equal(built.diagnostics.modelSelected, true);
  });

  it('does not accept a model absent from catalog or marked inactive/specialized', () => {
    for (const modelId of ['unknown-model', 'nvidia-embed-v1', 'old-groq-model', 'https://attacker.invalid/model']) {
      const built = buildChatConfig(environment({
        FC_CHAT_PROVIDERS: 'groq-gpt-oss-20b,nvidia-specialized,groq-inactive',
        FC_CHAT_MODEL: modelId,
      }), catalog);
      assert.equal(built.config.purposes.captain_chat.modelId, undefined, modelId);
      assert.deepEqual(built.config.purposes.captain_chat.providers, ['groq-gpt-oss-20b']);
      assert.equal(built.diagnostics.modelSelected, false);
    }
  });

  it('bounds request, output-token and input-character ceilings to the declared ranges', () => {
    const built = buildChatConfig(environment({
      FC_CHAT_MAX_REQUESTS_PER_DAY: '9999',
      FC_CHAT_MAX_OUTPUT_TOKENS: '1',
      FC_CHAT_MAX_INPUT_CHARS: '999999',
    }), catalog);
    assert.equal(built.config.budget.maxRequestsPerDay, 500);
    assert.equal(built.config.purposes.captain_chat.maxOutputTokens, 64);
    assert.equal(built.config.purposes.captain_chat.maxInputChars, 12_000);
    assert.equal(built.config.budget.maxTokensPerDay, 500 * (12_000 + 64));
  });

  it('fails closed when the provider list or catalog is unavailable', () => {
    const noProviders = buildChatConfig(environment({ FC_CHAT_PROVIDERS: 'groq-gpt-oss-20b' }));
    assert.equal(noProviders.config.purposes.captain_chat.enabled, false);
    assert.deepEqual(noProviders.config.purposes.captain_chat.providers, []);
    assert.equal(noProviders.config.budget.maxRequestsPerDay, 0);

    const noValidId = buildChatConfig(environment({ FC_CHAT_PROVIDERS: 'ghost,unknown' }), catalog);
    assert.equal(noValidId.config.purposes.captain_chat.enabled, false);
    assert.deepEqual(noValidId.config.purposes.captain_chat.providers, []);
  });

  it('does not copy secrets, API endpoints or unrecognized environment values into config or diagnostics', () => {
    const secret = 'synthetic-secret-never-serialize';
    const endpoint = 'https://attacker.example/v1';
    const built = buildChatConfig(environment({
      FC_CHAT_MODEL: 'openai/gpt-oss-20b',
      FC_GROQ_API_KEY: secret,
      FC_GEMINI_API_KEY: 'synthetic-gemini-secret',
      DATABASE_URL: 'postgres://private.example/db',
      FC_CHAT_BASE_URL: endpoint,
      FC_PROVIDER_URL: endpoint,
    }), catalog);
    const serialized = JSON.stringify({ config: built.config, diagnostics: built.diagnostics });
    assert.equal(serialized.includes(secret), false);
    assert.equal(serialized.includes('synthetic-gemini-secret'), false);
    assert.equal(serialized.includes('postgres://'), false);
    assert.equal(serialized.includes(endpoint), false);
    assert.equal('FC_GROQ_API_KEY' in built.config, false);
    assert.equal('baseUrl' in built.diagnostics, false);
  });

  it('passes only the catalog-selected model id from server config to the provider adapter', async () => {
    const built = buildChatConfig(environment({
      FC_CHAT_MODEL: 'openai/gpt-oss-20b',
    }), catalog);
    let receivedModelId: string | undefined;
    const provider: LlmProvider = {
      id: 'groq-gpt-oss-20b',
      capabilities: { json: true, maxContextTokens: 8_000 },
      complete: async (request) => {
        receivedModelId = request.modelId;
        const result: ProviderResult = {
          text: 'answer',
          finishReason: 'stop',
          usage: { inputTokens: 1, outputTokens: 1 },
          model: request.modelId ?? 'provider-default',
        };
        return result;
      },
    };
    const gateway = new LlmGateway({
      config: built.config,
      providers: { [provider.id]: provider },
      clock: { now: () => new Date('2026-12-26T06:30:00.000Z') },
    });
    const request: LlmRequest = {
      requestId: 'captain-chat-1',
      purpose: 'captain_chat',
      messages: [{ role: 'user', content: 'مرحبا' }],
      maxOutputTokens: 128,
      responseFormat: 'text',
      timeoutMs: 1_000,
    };
    const response = await gateway.complete(request);
    assert.equal(response.model, 'openai/gpt-oss-20b');
    assert.equal(receivedModelId, 'openai/gpt-oss-20b');
  });
});
