import { SAFE_DEFAULT_CONFIG } from '../ai/contracts.ts';
import type { GatewayConfig } from '../ai/contracts.ts';

/**
 * Trusted, server-installed catalog metadata. Deliberately has no URL, API key,
 * endpoint, header, or arbitrary provider configuration fields.
 */
export interface ChatModelCatalogEntry {
  readonly providerId: string;
  readonly modelId: string;
  readonly active: boolean;
  readonly chatCompatible: boolean;
}

export type ChatEnvironment = Readonly<Record<string, string | undefined>>;

export interface ChatConfigDiagnostics {
  readonly gatewayEnabled: boolean;
  readonly chatEnabled: boolean;
  readonly providerIds: readonly string[];
  readonly modelSelected: boolean;
  readonly maxRequestsPerDay: number;
  readonly maxOutputTokens: number;
  readonly maxInputChars: number;
}

export interface ChatConfigBuildResult {
  readonly config: GatewayConfig;
  /** Sanitized metadata only. Environment values and secret-like keys are never copied. */
  readonly diagnostics: ChatConfigDiagnostics;
}

const PROVIDER_ID = /^[a-z0-9][a-z0-9._-]{0,63}$/;
const MODEL_ID = /^[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}$/;

function enabled(value: string | undefined): boolean {
  return value?.trim().toLowerCase() === 'true';
}

function boundedInteger(
  value: string | undefined,
  minimum: number,
  maximum: number,
  fallback: number,
): number {
  if (value === undefined || value.trim() === '') return fallback;
  if (!/^\d+$/.test(value.trim())) return fallback;
  const parsed = Number(value.trim());
  if (!Number.isSafeInteger(parsed)) return fallback;
  return Math.min(maximum, Math.max(minimum, parsed));
}

function installedCatalog(
  catalog: readonly ChatModelCatalogEntry[] | undefined,
): readonly ChatModelCatalogEntry[] {
  if (!Array.isArray(catalog)) return Object.freeze([]);
  const seen = new Set<string>();
  const valid: ChatModelCatalogEntry[] = [];
  for (const entry of catalog) {
    if (!entry || entry.active !== true || entry.chatCompatible !== true) continue;
    if (typeof entry.providerId !== 'string' || !PROVIDER_ID.test(entry.providerId)) continue;
    if (typeof entry.modelId !== 'string' || !MODEL_ID.test(entry.modelId)) continue;
    const key = `${entry.providerId}\u0000${entry.modelId}`;
    if (seen.has(key)) continue;
    seen.add(key);
    valid.push(Object.freeze({
      providerId: entry.providerId,
      modelId: entry.modelId,
      active: true,
      chatCompatible: true,
    }));
  }
  return Object.freeze(valid);
}

function configuredProviders(
  raw: string | undefined,
  catalog: readonly ChatModelCatalogEntry[],
): readonly string[] {
  if (typeof raw !== 'string' || raw.trim() === '') return Object.freeze([]);
  const installed = new Set(catalog.map((entry) => entry.providerId));
  const selected: string[] = [];
  for (const part of raw.split(',')) {
    const providerId = part.trim();
    if (!PROVIDER_ID.test(providerId) || !installed.has(providerId) || selected.includes(providerId)) continue;
    selected.push(providerId);
    if (selected.length === 3) break;
  }
  return Object.freeze(selected);
}

/**
 * Builds the captain_chat portion of GatewayConfig from an allow-listed set of
 * environment variables and server-installed catalog metadata.
 *
 * FC_CHAT_MODEL never introduces a model: it is accepted only when an active,
 * chat-compatible catalog row exists and its provider is explicitly included in
 * FC_CHAT_PROVIDERS. Selecting one model pins this purpose to that model's provider.
 *
 * Endpoint URLs, API keys, headers and provider transport settings are not read
 * from the environment and cannot be returned in config or diagnostics.
 */
export function buildChatConfig(
  env: ChatEnvironment,
  catalog?: readonly ChatModelCatalogEntry[],
): ChatConfigBuildResult {
  const gatewayEnabled = enabled(env['FC_LLM_ENABLED']);
  const chatEnabled = enabled(env['FC_CHAT_ENABLED']);
  const installed = installedCatalog(catalog);
  const requestedProviders = configuredProviders(env['FC_CHAT_PROVIDERS'], installed);
  const requestedModel = env['FC_CHAT_MODEL']?.trim();
  const matchedModel = requestedModel
    ? installed.find((entry) => entry.modelId === requestedModel && requestedProviders.includes(entry.providerId))
    : undefined;

  const providerIds = Object.freeze(
    matchedModel ? [matchedModel.providerId] : [...requestedProviders],
  );

  const maxRequests = boundedInteger(
    env['FC_CHAT_MAX_REQUESTS_PER_DAY'],
    0,
    500,
    0,
  );
  const maxOutputTokens = boundedInteger(
    env['FC_CHAT_MAX_OUTPUT_TOKENS'],
    64,
    1_024,
    256,
  );
  const maxInputChars = boundedInteger(
    env['FC_CHAT_MAX_INPUT_CHARS'],
    500,
    12_000,
    4_000,
  );

  const active = gatewayEnabled && chatEnabled && providerIds.length > 0 && maxRequests > 0;
  const maxTokensPerDay = active
    ? maxRequests * (maxInputChars + maxOutputTokens)
    : 0;

  const captainChatPurpose = Object.freeze({
    enabled: active,
    providers: providerIds,
    maxOutputTokens,
    maxInputChars,
    ...(matchedModel ? { modelId: matchedModel.modelId } : {}),
  });

  const config: GatewayConfig = Object.freeze({
    ...SAFE_DEFAULT_CONFIG,
    enabled: gatewayEnabled,
    purposes: Object.freeze({
      ...SAFE_DEFAULT_CONFIG.purposes,
      captain_chat: captainChatPurpose,
    }),
    budget: Object.freeze({
      maxRequestsPerDay: active ? maxRequests : 0,
      maxTokensPerDay,
    }),
  });

  const diagnostics: ChatConfigDiagnostics = Object.freeze({
    gatewayEnabled,
    chatEnabled: active,
    providerIds,
    modelSelected: matchedModel !== undefined,
    maxRequestsPerDay: config.budget.maxRequestsPerDay,
    maxOutputTokens,
    maxInputChars,
  });

  return Object.freeze({ config, diagnostics });
}
