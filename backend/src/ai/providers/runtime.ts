import type { Clock } from '../../domain/time.ts';
import { LlmGateway } from '../gateway.ts';
import {
  PURPOSES,
  SAFE_DEFAULT_CONFIG,
} from '../contracts.ts';
import type {
  AuditSink,
  BudgetStore,
  GatewayConfig,
  Purpose,
} from '../contracts.ts';
import {
  createConfiguredLlmProviders,
  PROVIDER_CATALOG,
} from './registry.ts';
import type {
  ProviderEnvironment,
} from './registry.ts';
import type { ProviderFetch } from './openai-compatible.ts';

export interface LlmRuntimeOptions {
  /** Server-side environment only. Never pass browser-provided values here. */
  readonly environment: ProviderEnvironment;
  readonly clock: Clock;
  /** Server-owned policy. Omitted means SAFE_DEFAULT_CONFIG (fully disabled). */
  readonly config?: GatewayConfig;
  readonly budgetStore?: BudgetStore;
  readonly audit?: AuditSink;
  /** Test seam. Production should use the platform fetch implementation. */
  readonly fetcher?: ProviderFetch;
}

export interface LlmRuntimeProviderStatus {
  readonly id: string;
  readonly json: boolean;
  readonly maxContextTokens: number;
}

export interface LlmRuntime {
  readonly gateway: LlmGateway;
  /** Safe metadata only; never includes API keys or raw environment values. */
  readonly providers: readonly LlmRuntimeProviderStatus[];
  readonly enabledPurposes: readonly Purpose[];
}

const CATALOG_IDS = new Set(PROVIDER_CATALOG.map((provider) => provider.id));
const JSON_PURPOSES = new Set<Purpose>(['voice_understanding', 'expense_classification']);

/**
 * Composition root for model providers -> LlmGateway.
 *
 * This function does not enable anything by itself. With no explicit config it uses
 * SAFE_DEFAULT_CONFIG: zero budget, all purposes disabled, and no provider calls.
 * An active configuration must be supplied by trusted server code together with
 * an explicit BudgetStore and at least one configured provider per enabled purpose.
 */
export function createLlmRuntime(options: LlmRuntimeOptions): LlmRuntime {
  const config = snapshotGatewayConfig(options.config ?? SAFE_DEFAULT_CONFIG);
  const providers = createConfiguredLlmProviders(options.environment, options.fetcher);
  const enabledPurposes = config.enabled
    ? PURPOSES.filter((purpose) => config.purposes[purpose].enabled)
    : [];

  if (enabledPurposes.length > 0) {
    validateActiveRuntime(config, enabledPurposes, providers, options.budgetStore);
  }

  const gateway = new LlmGateway({
    config,
    providers,
    clock: options.clock,
    ...(options.audit ? { audit: options.audit } : {}),
    ...(options.budgetStore ? { budgetStore: options.budgetStore } : {}),
  });

  const status = Object.values(providers).map((provider) => Object.freeze({
    id: provider.id,
    json: provider.capabilities.json,
    maxContextTokens: provider.capabilities.maxContextTokens,
  }));

  return Object.freeze({
    gateway,
    providers: Object.freeze(status),
    enabledPurposes: Object.freeze([...enabledPurposes]),
  });
}

/**
 * Snapshot and freeze server-owned policy before validation and Gateway construction.
 * TypeScript readonly declarations are compile-time only; callers may still mutate
 * an object passed at runtime after createLlmRuntime() returns.
 */
function snapshotGatewayConfig(config: GatewayConfig): GatewayConfig {
  const purposes = Object.fromEntries(
    PURPOSES.map((purpose) => {
      const policy = config.purposes[purpose];
      return [
        purpose,
        Object.freeze({
          ...policy,
          providers: Object.freeze([...policy.providers]),
        }),
      ] as const;
    }),
  ) as GatewayConfig["purposes"];

  return Object.freeze({
    enabled: config.enabled,
    purposes: Object.freeze(purposes),
    budget: Object.freeze({ ...config.budget }),
    breaker: Object.freeze({ ...config.breaker }),
  });
}

function validateActiveRuntime(
  config: GatewayConfig,
  purposes: readonly Purpose[],
  providers: Readonly<Record<string, { readonly id: string; readonly capabilities: { readonly json: boolean } }>>,
  budgetStore: BudgetStore | undefined,
): void {
  if (!budgetStore) {
    throw new TypeError('An explicit BudgetStore is required before enabling an LLM purpose');
  }
  if (
    !Number.isSafeInteger(config.budget.maxRequestsPerDay) ||
    config.budget.maxRequestsPerDay < 1 ||
    !Number.isSafeInteger(config.budget.maxTokensPerDay) ||
    config.budget.maxTokensPerDay < 1
  ) {
    throw new TypeError('Enabled LLM purposes require positive daily request and token budgets');
  }
  if (
    !Number.isSafeInteger(config.breaker.failures) ||
    config.breaker.failures < 1 ||
    !Number.isSafeInteger(config.breaker.cooldownMs) ||
    config.breaker.cooldownMs < 1
  ) {
    throw new TypeError('LLM circuit-breaker limits must be positive integers');
  }

  for (const purpose of purposes) {
    const policy = config.purposes[purpose];
    if (
      !Number.isSafeInteger(policy.maxInputChars) ||
      policy.maxInputChars < 1 ||
      !Number.isSafeInteger(policy.maxOutputTokens) ||
      policy.maxOutputTokens < 1
    ) {
      throw new TypeError(`Invalid input/output limits for enabled purpose: ${purpose}`);
    }
    if (policy.providers.length === 0) {
      throw new TypeError(`Enabled purpose has no provider order: ${purpose}`);
    }

    const seen = new Set<string>();
    for (const id of policy.providers) {
      if (!CATALOG_IDS.has(id)) {
        throw new TypeError(`Unknown provider id in ${purpose} policy: ${id}`);
      }
      if (seen.has(id)) {
        throw new TypeError(`Duplicate provider id in ${purpose} policy: ${id}`);
      }
      seen.add(id);
    }

    const configured = policy.providers
      .map((id) => providers[id])
      .filter((provider) => provider !== undefined);

    if (configured.length === 0) {
      throw new TypeError(`No configured API key matches the enabled purpose: ${purpose}`);
    }
    if (JSON_PURPOSES.has(purpose) && !configured.some((provider) => provider.capabilities.json)) {
      throw new TypeError(`Enabled purpose requires a JSON-capable provider: ${purpose}`);
    }
  }
}
