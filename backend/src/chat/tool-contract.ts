import type { AdvisorGuidanceResult } from '../intelligence/advisor-guidance.ts';

export const ASSISTANT_TOOL_NAMES = [
  'shift_state',
  'shift_goal',
  'trips_recent',
  'offer_evaluate',
  'advisor_guidance',
] as const;

export type ToolName = (typeof ASSISTANT_TOOL_NAMES)[number];

export type ToolEvidence = 'VERIFIED' | 'DERIVED' | 'PROPOSED' | 'UNKNOWN';

export type ToolSourceKind =
  | 'fleet_record'
  | 'fleet_query'
  | 'policy'
  | 'derived'
  | 'settlement'
  | 'expense_record'
  | 'offer_observation';

export interface ToolSource {
  readonly kind: ToolSourceKind;
  readonly ref: string;
}

/**
 * Every scalar fact, especially every number, carries provenance and an
 * observation/calculation timestamp. Tool payloads never contain bare metrics.
 */
export interface ToolFact<T extends string | number | boolean | null = string | number | boolean | null> {
  readonly key: string;
  readonly value: T;
  readonly unit?: string;
  readonly evidence: ToolEvidence;
  readonly source: ToolSource;
  readonly asOf: string;
}

export type ToolRefusalReason =
  | 'UNKNOWN_TOOL'
  | 'INVALID_INPUT'
  | 'NO_OPEN_SHIFT'
  | 'NO_DATA'
  | 'POLICY_UNAVAILABLE';

export interface ToolRefusal {
  readonly reason: ToolRefusalReason;
  readonly message: string;
}

export interface ToolSuccess {
  readonly status: 'ok';
  readonly tool: ToolName;
  readonly asOf: string;
  readonly facts: readonly ToolFact[];
  /** Only advisor_guidance uses this presentation payload; it contains no metrics. */
  readonly guidance?: AdvisorGuidanceResult;
}

export interface ToolRefused {
  readonly status: 'refused';
  readonly tool: string;
  readonly asOf: string;
  readonly refusal: ToolRefusal;
}

export type ToolResult = ToolSuccess | ToolRefused;

export function isToolName(value: string): value is ToolName {
  return (ASSISTANT_TOOL_NAMES as readonly string[]).includes(value);
}
