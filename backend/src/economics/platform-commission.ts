/**
 * FC-ASST-01 — explicit per-platform commission rules.
 *
 * Source: Human Director's in-app chat statement, 14 Dec 2026 at 23:19.
 * No generic percentage and no inferred DiDi time-band selection are allowed.
 * All currency amounts are EGP minor units (piastres).
 */
export const PLATFORM_COMMISSION_POLICY = Object.freeze({
  source: Object.freeze({
    origin: 'Human Director in-app chat',
    recordedAt: '2026-12-14T23:19:00+02:00',
    timezone: 'Africa/Cairo',
  }),
  uber: Object.freeze({
    completedRidesPerCharge: 10,
    chargeMinor: 10_000,
    evidence: 'VERIFIED' as const,
    meaning: 'EGP 100 is charged for each block of 10 completed rides; not a per-ride charge.',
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
      readonly evidence: 'VERIFIED';
    }
  | {
      readonly status: 'calculated';
      readonly platform: 'didi';
      readonly commissionMinor: number;
      readonly percentageMinor: number;
      readonly fixedFeeMinor: number;
      readonly evidence: 'VERIFIED';
      readonly fixedFeeSelection: 'EXPLICIT_INPUT';
    }
  | {
      readonly status: 'needs_input';
      readonly platform: string | null;
      readonly reason:
        | 'INVALID_INPUT'
        | 'INVALID_COMPLETED_RIDE_COUNT'
        | 'INVALID_GROSS_FARE'
        | 'DIDI_FIXED_FEE_REQUIRED'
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
 * Uber input: { platform: 'uber', completedRidesInSettlementCycle }.
 * DiDi input: { platform: 'didi', grossFareMinor, fixedFeeMinor } where the
 * fixed fee is observed on the specific offer/settlement; the model does not
 * choose between the unconfirmed 8 EGP and 16 EGP conditions.
 */
export function calculatePlatformCommission(input: unknown): PlatformCommissionResult {
  if (!isRecord(input) || typeof input['platform'] !== 'string') {
    return needsInput(null, 'INVALID_INPUT');
  }

  const platform = input['platform'];

  if (platform === 'uber') {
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
      evidence: 'VERIFIED',
      fixedFeeSelection: 'EXPLICIT_INPUT',
    });
  }

  return needsInput(platform, 'PLATFORM_POLICY_UNAVAILABLE');
}
