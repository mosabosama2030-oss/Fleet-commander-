import { CAPTAIN_POLICY_SOURCE } from './captain-policy.ts';

/**
 * FC-ASST-01 — explicit per-platform commission rules.
 *
 * Source: Human Director's in-app chat statement, 14 Dec 2026 at 23:19.
 * No generic percentage and no inferred DiDi time-band selection are allowed.
 * All currency amounts are EGP minor units (piastres).
 */
export const PLATFORM_COMMISSION_POLICY = Object.freeze({
  source: CAPTAIN_POLICY_SOURCE,
  uber: Object.freeze({
    completedRidesPerCharge: 10,
    chargeMinor: 10_000,
    settlementScope: 'UNKNOWN' as const,
    evidence: 'VERIFIED' as const,
    meaning: 'EGP 100 is charged for each block of 10 completed rides; not a per-ride charge. Account-versus-vehicle scope is not confirmed.',
  }),
  didi: Object.freeze({
    percentageBasisPoints: 800,
    fixedFeeRangeMinor: Object.freeze({ minimum: 800, maximum: 1_600 }),
    evidence: 'VERIFIED' as const,
    fixedFeeSelection: 'UNKNOWN' as const,
    note: 'The 8–16 EGP fixed amount must be supplied from the specific offer/settlement evidence; no time band is inferred.',
  }),
});

export type PlatformCommissionResult =
  | {
      readonly status: 'calculated';
      readonly platform: 'uber';
      readonly commissionMinor: number;
      readonly event: 'TENTH_COMPLETED_RIDE' | 'NO_CHARGE_EVENT';
      readonly settlementScope: 'driver_account' | 'vehicle';
      readonly evidence: 'VERIFIED';
    }
  | {
      readonly status: 'calculated';
      readonly platform: 'didi';
      readonly commissionMinor: number;
      readonly percentageMinor: number;
      readonly fixedFeeMinor: number;
      readonly fixedFeeEvidenceRef: string;
      readonly evidence: 'VERIFIED';
      readonly fixedFeeSelection: 'EXPLICIT_INPUT_WITH_EVIDENCE';
    }
  | {
      readonly status: 'needs_input';
      readonly platform: string | null;
      readonly reason:
        | 'INVALID_INPUT'
        | 'INVALID_COMPLETED_RIDE_COUNT'
        | 'UBER_SETTLEMENT_SCOPE_UNKNOWN'
        | 'INVALID_GROSS_FARE'
        | 'DIDI_FIXED_FEE_REQUIRED'
        | 'DIDI_FIXED_FEE_EVIDENCE_REQUIRED'
        | 'DIDI_FIXED_FEE_OUT_OF_RANGE'
        | 'CALCULATION_OVERFLOW'
        | 'PLATFORM_POLICY_UNAVAILABLE';
      readonly evidence: 'UNKNOWN' | 'PROPOSED';
    };

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function isSafePositiveInteger(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value > 0;
}

function needsInput(
  platform: string | null,
  reason: Extract<PlatformCommissionResult, { status: 'needs_input' }>['reason'],
  evidence: 'UNKNOWN' | 'PROPOSED' = 'UNKNOWN',
): PlatformCommissionResult {
  return Object.freeze({ status: 'needs_input', platform, reason, evidence });
}

/** Deterministic nearest-piastre, half-up rounding for a percentage charge. */
function percentageChargeMinor(grossFareMinor: number, basisPoints: number): number | null {
  const rounded = (BigInt(grossFareMinor) * BigInt(basisPoints) + 5_000n) / 10_000n;
  const amount = Number(rounded);
  return Number.isSafeInteger(amount) ? amount : null;
}

/**
 * Computes a commission estimate only from explicit evidence.
 *
 * Uber input: { platform: 'uber', settlementScope, completedRidesInSettlementCycle }.
 * settlementScope must be explicitly established as driver_account or vehicle;
 * this module does not infer the UNKNOWN settlement scope.
 * DiDi input: { platform: 'didi', grossFareMinor, fixedFeeMinor, fixedFeeEvidenceRef }
 * where the fixed fee and its reference come from the specific offer/settlement;
 * the module does not choose between the unconfirmed 8 EGP and 16 EGP conditions.
 */
export function calculatePlatformCommission(input: unknown): PlatformCommissionResult {
  if (!isRecord(input) || typeof input['platform'] !== 'string') {
    return needsInput(null, 'INVALID_INPUT');
  }

  const platform = input['platform'];

  if (platform === 'uber') {
    const scope = input['settlementScope'];
    if (scope !== 'driver_account' && scope !== 'vehicle') {
      return needsInput('uber', 'UBER_SETTLEMENT_SCOPE_UNKNOWN');
    }
    const completedRides = input['completedRidesInSettlementCycle'];
    if (typeof completedRides !== 'number' || !Number.isSafeInteger(completedRides) || completedRides < 0) {
      return needsInput('uber', 'INVALID_COMPLETED_RIDE_COUNT');
    }

    const due = completedRides > 0 &&
      completedRides % PLATFORM_COMMISSION_POLICY.uber.completedRidesPerCharge === 0;
    return Object.freeze({
      status: 'calculated',
      platform: 'uber',
      commissionMinor: due ? PLATFORM_COMMISSION_POLICY.uber.chargeMinor : 0,
      event: due ? 'TENTH_COMPLETED_RIDE' : 'NO_CHARGE_EVENT',
      settlementScope: scope,
      evidence: 'VERIFIED',
    });
  }

  if (platform === 'didi') {
    const grossFareMinor = input['grossFareMinor'];
    if (!isSafePositiveInteger(grossFareMinor)) {
      return needsInput('didi', 'INVALID_GROSS_FARE');
    }

    const fixedFeeMinor = input['fixedFeeMinor'];
    if (fixedFeeMinor === undefined || fixedFeeMinor === null) {
      return needsInput('didi', 'DIDI_FIXED_FEE_REQUIRED');
    }

    const fixedFeeEvidenceRef = input['fixedFeeEvidenceRef'];
    if (typeof fixedFeeEvidenceRef !== 'string' || fixedFeeEvidenceRef.trim() === '' ||
        fixedFeeEvidenceRef.length > 128) {
      return needsInput('didi', 'DIDI_FIXED_FEE_EVIDENCE_REQUIRED');
    }

    const range = PLATFORM_COMMISSION_POLICY.didi.fixedFeeRangeMinor;
    if (!isSafePositiveInteger(fixedFeeMinor) ||
        fixedFeeMinor < range.minimum ||
        fixedFeeMinor > range.maximum) {
      return needsInput('didi', 'DIDI_FIXED_FEE_OUT_OF_RANGE', 'PROPOSED');
    }

    const percentageMinor = percentageChargeMinor(
      grossFareMinor,
      PLATFORM_COMMISSION_POLICY.didi.percentageBasisPoints,
    );
    if (percentageMinor === null || !Number.isSafeInteger(percentageMinor + fixedFeeMinor)) {
      return needsInput('didi', 'CALCULATION_OVERFLOW');
    }

    return Object.freeze({
      status: 'calculated',
      platform: 'didi',
      commissionMinor: percentageMinor + fixedFeeMinor,
      percentageMinor,
      fixedFeeMinor,
      fixedFeeEvidenceRef: fixedFeeEvidenceRef.trim(),
      evidence: 'VERIFIED',
      fixedFeeSelection: 'EXPLICIT_INPUT_WITH_EVIDENCE',
    });
  }

  return needsInput(platform, 'PLATFORM_POLICY_UNAVAILABLE');
}
