export { FleetService } from './domain/fleet-service.ts';
export type { FleetDeps, RecordTripInput, CorrectionInput } from './domain/fleet-service.ts';
export { DomainError } from './domain/errors.ts';
export type { ErrorCode } from './domain/errors.ts';
export { money, CURRENCY } from './domain/money.ts';
export type { Money } from './domain/money.ts';
export { operatingDate, systemClock } from './domain/time.ts';
export type { Clock, IdGenerator } from './domain/time.ts';
export * from './domain/types.ts'; // يشمل Page وListOptions
export * from './http/wire.ts';
export { VoiceSession, resultReply, formatPounds } from './voice/session.ts';
export type { VoiceAction, VoiceContext, Reply, TurnResult } from './voice/session.ts';
export { parseUtterance } from './voice/intents.ts';
export type { Intent, Parsed, ReplyLocale, VoicePlatform } from './voice/intents.ts';
export { normalize, tokens, extractNumbers } from './voice/numbers.ts';
export { LlmGateway } from './ai/gateway.ts';
export type { GatewayDeps } from './ai/gateway.ts';
export { redact } from './ai/redact.ts';
export { LlmError, MemoryBudgetStore, PURPOSES, SAFE_DEFAULT_CONFIG, FALLBACK_CODES, LLM_ERROR_CODES } from './ai/contracts.ts';
export type {
  LlmProvider,
  LlmProviderRequest,
  LlmRequest,
  LlmResponse,
  ProviderResult,
  GatewayConfig,
  Purpose,
  LlmErrorCode,
  AuditSink,
  BudgetStore,
  BudgetState,
} from './ai/contracts.ts';
export { llmIntent, validateLlmIntent, LLM_INTENT_KINDS } from './voice/llm-intent.ts';
export { handleAssisted } from './voice/assisted.ts';
export { FileBudgetStore } from './ai/file-budget-store.ts';

export { evaluateManualOffer } from './intelligence/manual-offer-advisor.ts';
export type { ManualOfferAdvisorResult } from './intelligence/manual-offer-advisor.ts';
export { normalizeManualOfferInput } from './intelligence/manual-offer-intake.ts';
export type { ManualOfferInput, ManualOfferIntakeIssue, ManualOfferIntakeIssueCode, ManualOfferIntakeResult } from './intelligence/manual-offer-intake.ts';
export { evaluateOffer } from './intelligence/offer-decision.ts';
export type { ApprovedOfferPolicy, FareBasis, OfferConfidence, OfferDecision, OfferDecisionMetrics, OfferDecisionReason, OfferDecisionResult, OfferObservation, OfferSource } from './intelligence/offer-decision.ts';
export { buildAdvisorGuidance } from './intelligence/advisor-guidance.ts';
export type { AdvisorGuidanceInput, AdvisorGuidanceResult, AdvisorGuidanceCard, AdvisorEvidence, AdvisorShiftState, AdvisorDriverState, AdvisorSelfReportedFatigue } from './intelligence/advisor-guidance.ts';

export { buildAdvisorBriefing } from './intelligence/advisor-briefing.ts';
export type { AdvisorBriefingResult, AdvisorBriefingStatus } from './intelligence/advisor-briefing.ts';

export {
  ASSISTANT_TOOL_NAMES,
  isToolName,
} from './chat/tool-contract.ts';
export type {
  ToolName,
  ToolEvidence,
  ToolSource,
  ToolSourceKind,
  ToolFact,
  ToolRefusal,
  ToolRefusalReason,
  ToolResult,
  ToolSuccess,
  ToolRefused,
} from './chat/tool-contract.ts';
export {
  createReadOnlyAssistantTools,
} from './chat/tools.ts';
export type {
  FleetReadPort,
  ReadOnlyAssistantToolsDeps,
  ReadOnlyAssistantTools,
  SourcedFinancialAmount,
  ShiftFinancialSnapshot,
} from './chat/tools.ts';

export {
  buildChatConfig,
} from './chat/chat-config.ts';
export type {
  ChatModelCatalogEntry,
  ChatEnvironment,
  ChatConfigDiagnostics,
  ChatConfigBuildResult,
} from './chat/chat-config.ts';

export {
  orchestrateCaptainChat,
  selectCaptainChatTool,
} from './chat/orchestrator.ts';
export type {
  CaptainChatGuard,
  CaptainChatStatus,
  CaptainChatSource,
  CaptainChatResult,
  CaptainChatOrchestratorDeps,
  CaptainChatInput,
} from './chat/orchestrator.ts';

export {
  createChatServer,
} from './http/chat-server.ts';
export type {
  ChatHttpOrchestrator,
  ChatHttpServerOptions,
} from './http/chat-server.ts';
