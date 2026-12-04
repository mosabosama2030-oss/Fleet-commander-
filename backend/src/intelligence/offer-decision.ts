import { PLATFORMS } from '../domain/types.ts';
import type { Platform } from '../domain/types.ts';

export type OfferDecision = 'accept' | 'skip' | 'wait';
export type OfferSource = 'manual' | 'notification' | 'screen';
export type FareBasis = 'driver_payout' | 'gross_fare';

export interface OfferConfidence {
  readonly fare: number;
  readonly pickupDistance: number;
  readonly tripDistance: number;
  readonly pickupEta: number;
  readonly tripEta: number;
}

/** Normalized observation only. This type does not read notifications, screenshots, or platform APIs. */
export interface OfferObservation {
  readonly id: string;
  readonly platform: Platform;
  readonly source: OfferSource;
  readonly currency: 'EGP';
  readonly fareBasis: FareBasis;
  /** All monetary values use the currency's minor unit (piastres for EGP). */
  readonly fareMinor: number;
  readonly pickupDistanceMeters: number;
  readonly tripDistanceMeters: number;
  readonly pickupEtaSeconds: number;
  readonly tripEtaSeconds: number;
  readonly capturedAt: string;
  readonly confidence: OfferConfidence;
}

/**
 * A policy is usable only when supplied by trusted server-side configuration.
 * The approval fields are audit metadata, not a cryptographic attestation; this
 * pure kernel cannot authenticate the approver. Never accept policy from a client request.
 */
export interface ApprovedOfferPolicy {
  readonly approval: {
    readonly status: 'approved';
    readonly recordId: string;
    readonly approvedBy: string;
    readonly approvedAt: string;
  };
  readonly version: string;
  readonly currency: 'EGP';
  /** Required for gross_fare offers; basis points in the range 0..10000. */
  readonly platformFeeBpsByPlatform: Readonly<Partial<Record<Platform, number>>>;
  /** Approved aggregate variable operating cost; not a complete net-profit model. */
  readonly knownVariableCostPerKmMinor: number;
  readonly minimumConfidence: number;
  readonly maximumOfferAgeSeconds: number;
  readonly maximumPickupEtaSeconds: number;
  readonly maximumTotalEtaSeconds: number;
  /** Accept at or above this known contribution-per-hour floor. */
  readonly acceptFloorPerHourMinor: number;
  /** Skip strictly below this floor; the band between floors returns wait. */
  readonly skipBelowPerHourMinor: number;
}

export type OfferDecisionReason =
  | 'POLICY_NOT_APPROVED'
  | 'POLICY_INVALID'
  | 'OFFER_INVALID'
  | 'CALCULATION_OVERFLOW'
  | 'OFFER_STALE'
  | 'LOW_CONFIDENCE'
  | 'CURRENCY_MISMATCH'
  | 'PLATFORM_FEE_UNKNOWN'
  | 'PICKUP_TIME_LIMIT'
  | 'TOTAL_TIME_LIMIT'
  | 'BELOW_SKIP_FLOOR'
  | 'BETWEEN_DECISION_FLOORS'
  | 'AT_OR_ABOVE_ACCEPT_FLOOR';

export interface OfferDecisionMetrics {
  readonly fareMinor: number;
  readonly platformFeeMinor: number;
  readonly knownVariableCostMinor: number;
  readonly knownContributionMinor: number;
  readonly totalDistanceMeters: number;
  readonly totalTimeSeconds: number;
  readonly knownContributionPerHourMinor: number;
  readonly metricBasis: 'known-variable-contribution-only';
  readonly timeBasis: 'pickup-plus-trip-eta-only';
}

export type OfferDecisionResult =
  | {
      readonly decision: 'wait';
      readonly status: 'blocked';
      readonly reasons: readonly OfferDecisionReason[];
      readonly metrics: null;
      readonly policyVersion: null;
    }
  | {
      readonly decision: OfferDecision;
      readonly status: 'evaluated';
      readonly reasons: readonly OfferDecisionReason[];
      readonly metrics: OfferDecisionMetrics;
      readonly policyVersion: string;
    };

const FIELD_NAMES: readonly (keyof OfferConfidence)[] = [
  'fare',
  'pickupDistance',
  'tripDistance',
  'pickupEta',
  'tripEta',
];

function blocked(...reasons: OfferDecisionReason[]): OfferDecisionResult {
  return {
    decision: 'wait',
    status: 'blocked',
    reasons,
    metrics: null,
    policyVersion: null,
  };
}

function isNonNegativeSafeInteger(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0;
}

function isValidIsoDate(value: unknown): value is string {
  return (
    typeof value === 'string' &&
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?(?:Z|[+-]\d{2}:\d{2})$/.test(value) &&
    Number.isFinite(Date.parse(value))
  );
}

function isConfidence(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value) && value >= 0 && value <= 1;
}

function validOffer(offer: OfferObservation): boolean {
  if (!offer || typeof offer !== 'object') return false;
  if (typeof offer.id !== 'string' || offer.id.trim() === '') return false;
  if (!(PLATFORMS as readonly string[]).includes(offer.platform)) return false;
  if (!(['manual', 'notification', 'screen'] as const).includes(offer.source)) return false;
  if (offer.currency !== 'EGP') return false;
  if (offer.fareBasis !== 'driver_payout' && offer.fareBasis !== 'gross_fare') return false;
  if (!isNonNegativeSafeInteger(offer.fareMinor) || offer.fareMinor === 0) return false;
  if (!isNonNegativeSafeInteger(offer.pickupDistanceMeters)) return false;
  if (!isNonNegativeSafeInteger(offer.tripDistanceMeters) || offer.tripDistanceMeters === 0) return false;
  if (!isNonNegativeSafeInteger(offer.pickupEtaSeconds)) return false;
  if (!isNonNegativeSafeInteger(offer.tripEtaSeconds) || offer.tripEtaSeconds === 0) return false;
  if (!isValidIsoDate(offer.capturedAt)) return false;
  if (!offer.confidence || typeof offer.confidence !== 'object') return false;
  return FIELD_NAMES.every((field) => isConfidence(offer.confidence[field]));
}

function validPolicy(policy: ApprovedOfferPolicy): boolean {
  if (!policy || typeof policy !== 'object') return false;
  if (policy.approval?.status !== 'approved') return false;
  if (typeof policy.approval.recordId !== 'string' || policy.approval.recordId.trim() === '') return false;
  if (typeof policy.approval.approvedBy !== 'string' || policy.approval.approvedBy.trim() === '') return false;
  if (!isValidIsoDate(policy.approval.approvedAt)) return false;
  if (typeof policy.version !== 'string' || policy.version.trim() === '') return false;
  if (policy.currency !== 'EGP') return false;
  if (!isNonNegativeSafeInteger(policy.knownVariableCostPerKmMinor)) return false;
  if (!isConfidence(policy.minimumConfidence)) return false;
  if (!isNonNegativeSafeInteger(policy.maximumOfferAgeSeconds) || policy.maximumOfferAgeSeconds === 0) return false;
  if (!isNonNegativeSafeInteger(policy.maximumPickupEtaSeconds) || policy.maximumPickupEtaSeconds === 0) return false;
  if (!isNonNegativeSafeInteger(policy.maximumTotalEtaSeconds) || policy.maximumTotalEtaSeconds === 0) return false;
  if (!isNonNegativeSafeInteger(policy.acceptFloorPerHourMinor)) return false;
  if (!isNonNegativeSafeInteger(policy.skipBelowPerHourMinor)) return false;
  if (policy.skipBelowPerHourMinor > policy.acceptFloorPerHourMinor) return false;
  if (!policy.platformFeeBpsByPlatform || typeof policy.platformFeeBpsByPlatform !== 'object') return false;
  for (const feeBps of Object.values(policy.platformFeeBpsByPlatform)) {
    if (feeBps !== undefined && (!isNonNegativeSafeInteger(feeBps) || feeBps > 10_000)) return false;
  }
  return true;
}

/** Round a rational number to the nearest integer, ties away from zero. */
function divideRounded(numerator: bigint, denominator: bigint): number {
  if (denominator <= 0n) throw new RangeError('denominator must be positive');
  const sign = numerator < 0n ? -1n : 1n;
  const absolute = numerator < 0n ? -numerator : numerator;
  const rounded = sign * ((absolute + denominator / 2n) / denominator);
  const result = Number(rounded);
  if (!Number.isSafeInteger(result)) throw new RangeError('calculated amount exceeds the safe integer range');
  return result;
}

function isFresh(capturedAt: string, evaluatedAt: string, maxAgeSeconds: number): boolean {
  if (!isValidIsoDate(evaluatedAt)) return false;
  const ageMs = Date.parse(evaluatedAt) - Date.parse(capturedAt);
  return ageMs >= 0 && Math.floor(ageMs / 1000) <= maxAgeSeconds;
}

/**
 * Pure recommendation kernel. Missing or unapproved policy always fails closed to WAIT.
 * It never performs an accept/skip action and never calls a platform, network, or LLM.
 */
export function evaluateOffer(
  offer: OfferObservation,
  policy: ApprovedOfferPolicy | null | undefined,
  evaluatedAt: string,
): OfferDecisionResult {
  if (!policy || policy.approval?.status !== 'approved') {
    return blocked('POLICY_NOT_APPROVED');
  }
  if (!validPolicy(policy)) return blocked('POLICY_INVALID');
  if (!validOffer(offer)) return blocked('OFFER_INVALID');
  if (offer.currency !== policy.currency) return blocked('CURRENCY_MISMATCH');
  if (!isFresh(offer.capturedAt, evaluatedAt, policy.maximumOfferAgeSeconds)) {
    return blocked('OFFER_STALE');
  }

  const minimumConfidence = Math.min(...FIELD_NAMES.map((field) => offer.confidence[field]));
  if (minimumConfidence < policy.minimumConfidence) return blocked('LOW_CONFIDENCE');

  let platformFeeMinor = 0;
  if (offer.fareBasis === 'gross_fare') {
    const feeBps = policy.platformFeeBpsByPlatform[offer.platform as Platform];
    if (!isNonNegativeSafeInteger(feeBps) || feeBps > 10_000) {
      return blocked('PLATFORM_FEE_UNKNOWN');
    }
    try {
      platformFeeMinor = divideRounded(BigInt(offer.fareMinor) * BigInt(feeBps), 10_000n);
    } catch {
      return blocked('CALCULATION_OVERFLOW');
    }
  }

  const totalDistanceMeters = offer.pickupDistanceMeters + offer.tripDistanceMeters;
  const totalTimeSeconds = offer.pickupEtaSeconds + offer.tripEtaSeconds;
  if (!Number.isSafeInteger(totalDistanceMeters) || !Number.isSafeInteger(totalTimeSeconds) || totalTimeSeconds <= 0) {
    return blocked('OFFER_INVALID');
  }

  let knownVariableCostMinor: number;
  let knownContributionMinor: number;
  let knownContributionPerHourMinor: number;
  try {
    knownVariableCostMinor = divideRounded(
      BigInt(policy.knownVariableCostPerKmMinor) * BigInt(totalDistanceMeters),
      1_000n,
    );
    knownContributionMinor = offer.fareMinor - platformFeeMinor - knownVariableCostMinor;
    if (!Number.isSafeInteger(knownContributionMinor)) {
      return blocked('CALCULATION_OVERFLOW');
    }
    knownContributionPerHourMinor = divideRounded(
      BigInt(knownContributionMinor) * 3_600n,
      BigInt(totalTimeSeconds),
    );
  } catch {
    return blocked('CALCULATION_OVERFLOW');
  }

  const metrics: OfferDecisionMetrics = {
    fareMinor: offer.fareMinor,
    platformFeeMinor,
    knownVariableCostMinor,
    knownContributionMinor,
    totalDistanceMeters,
    totalTimeSeconds,
    knownContributionPerHourMinor,
    metricBasis: 'known-variable-contribution-only',
    timeBasis: 'pickup-plus-trip-eta-only',
  };

  if (offer.pickupEtaSeconds > policy.maximumPickupEtaSeconds) {
    return { decision: 'skip', status: 'evaluated', reasons: ['PICKUP_TIME_LIMIT'], metrics, policyVersion: policy.version };
  }
  if (totalTimeSeconds > policy.maximumTotalEtaSeconds) {
    return { decision: 'skip', status: 'evaluated', reasons: ['TOTAL_TIME_LIMIT'], metrics, policyVersion: policy.version };
  }
  if (knownContributionPerHourMinor < policy.skipBelowPerHourMinor) {
    return { decision: 'skip', status: 'evaluated', reasons: ['BELOW_SKIP_FLOOR'], metrics, policyVersion: policy.version };
  }
  if (knownContributionPerHourMinor >= policy.acceptFloorPerHourMinor) {
    return { decision: 'accept', status: 'evaluated', reasons: ['AT_OR_ABOVE_ACCEPT_FLOOR'], metrics, policyVersion: policy.version };
  }

  return { decision: 'wait', status: 'evaluated', reasons: ['BETWEEN_DECISION_FLOORS'], metrics, policyVersion: policy.version };
}
