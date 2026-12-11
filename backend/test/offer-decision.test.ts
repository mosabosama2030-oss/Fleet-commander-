import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { evaluateOffer } from '../src/intelligence/offer-decision.ts';
import type { ApprovedOfferPolicy, OfferObservation } from '../src/intelligence/offer-decision.ts';

const NOW = '2026-12-04T14:00:00.000Z';

const offer: OfferObservation = {
  id: 'offer-001',
  platform: 'uber',
  source: 'notification',
  currency: 'EGP',
  fareBasis: 'gross_fare',
  fareMinor: 20_000,
  pickupDistanceMeters: 2_000,
  tripDistanceMeters: 10_000,
  pickupEtaSeconds: 300,
  tripEtaSeconds: 1_200,
  capturedAt: NOW,
  confidence: { fare: 0.99, pickupDistance: 0.98, tripDistance: 0.98, pickupEta: 0.95, tripEta: 0.95 },
};

const policy: ApprovedOfferPolicy = {
  approval: {
    status: 'approved',
    recordId: 'TEST-ONLY-APPROVAL',
    approvedBy: 'test-fixture',
    approvedAt: NOW,
  },
  version: 'test-policy-v1',
  currency: 'EGP',
  platformFeeBpsByPlatform: { uber: 1_000, didi: 1_000, careem: 1_000, indrive: 1_000, other: 1_000 },
  knownVariableCostPerKmMinor: 500,
  minimumConfidence: 0.9,
  maximumOfferAgeSeconds: 120,
  maximumPickupEtaSeconds: 900,
  maximumTotalEtaSeconds: 3_600,
  acceptFloorPerHourMinor: 25_000,
  skipBelowPerHourMinor: 15_000,
};

describe('offer decision kernel', () => {
  it('fails closed to WAIT when no approved policy is supplied', () => {
    const result = evaluateOffer(offer, null, NOW);
    assert.equal(result.decision, 'wait');
    assert.equal(result.status, 'blocked');
    assert.deepEqual(result.reasons, ['POLICY_NOT_APPROVED']);
    assert.equal(result.metrics, null);
  });

  it('fails closed when the policy is not explicitly approved', () => {
    const draft = { ...policy, approval: { ...policy.approval, status: 'pending' as const } };
    const result = evaluateOffer(offer, draft as unknown as ApprovedOfferPolicy, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['POLICY_NOT_APPROVED']);
  });

  it('returns WAIT for malformed offer data instead of inventing values', () => {
    const result = evaluateOffer({ ...offer, fareMinor: Number.NaN }, policy, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['OFFER_INVALID']);
    assert.equal(result.metrics, null);
  });

  it('rejects timestamps that are not explicit ISO-8601 values', () => {
    const malformed = { ...offer, capturedAt: '12/04/2026 2:00 PM' };
    const result = evaluateOffer(malformed, policy, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['OFFER_INVALID']);
  });

  it('rejects impossible calendar dates and out-of-range time or offset components', () => {
    for (const capturedAt of ['2026-02-30T14:00:00.000Z','2025-02-29T14:00:00.000Z','2026-13-01T14:00:00.000Z','2026-12-04T25:00:00.000Z','2026-12-04T14:00:00+25:00']) {
      const result = evaluateOffer({ ...offer, capturedAt }, policy, NOW);
      assert.equal(result.decision, 'wait');
      assert.deepEqual(result.reasons, ['OFFER_INVALID']);
    }
  });

  it('accepts a real leap-day timestamp', () => {
    const result = evaluateOffer({ ...offer, capturedAt: '2024-02-29T14:00:00.000Z' }, policy, '2024-02-29T14:00:30.000Z');
    assert.equal(result.decision, 'accept');
  });

  it('returns WAIT for stale observations', () => {
    const oldOffer = { ...offer, capturedAt: '2026-12-04T13:00:00.000Z' };
    const result = evaluateOffer(oldOffer, policy, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['OFFER_STALE']);
  });

  it('returns WAIT when any material field lacks sufficient confidence', () => {
    const uncertain = { ...offer, confidence: { ...offer.confidence, pickupEta: 0.4 } };
    const result = evaluateOffer(uncertain, policy, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['LOW_CONFIDENCE']);
  });

  it('returns WAIT when a gross fare has no platform fee policy', () => {
    const noFee = { ...policy, platformFeeBpsByPlatform: { didi: 1_000 } };
    const result = evaluateOffer(offer, noFee, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['PLATFORM_FEE_UNKNOWN']);
  });

  it('calculates known contribution and recommends ACCEPT at the approved floor', () => {
    const result = evaluateOffer(offer, policy, NOW);
    assert.equal(result.decision, 'accept');
    assert.equal(result.status, 'evaluated');
    assert.equal(result.metrics?.platformFeeMinor, 2_000);
    assert.equal(result.metrics?.knownVariableCostMinor, 6_000);
    assert.equal(result.metrics?.knownContributionMinor, 12_000);
    assert.equal(result.metrics?.knownContributionPerHourMinor, 28_800);
    assert.equal(result.metrics?.metricBasis, 'known-variable-contribution-only');
    assert.equal(result.metrics?.timeBasis, 'pickup-plus-trip-eta-only');
  });

  it('recommends SKIP below the configured floor', () => {
    const expensive = { ...policy, knownVariableCostPerKmMinor: 1_500 };
    const result = evaluateOffer(offer, expensive, NOW);
    assert.equal(result.decision, 'skip');
    assert.deepEqual(result.reasons, ['BELOW_SKIP_FLOOR']);
  });

  it('returns WAIT inside the policy grey band', () => {
    const cautious = { ...policy, acceptFloorPerHourMinor: 35_000, skipBelowPerHourMinor: 20_000 };
    const result = evaluateOffer(offer, cautious, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['BETWEEN_DECISION_FLOORS']);
  });

  it('uses pickup time and trip time in the total time calculation', () => {
    const longPickup = { ...offer, pickupEtaSeconds: 901 };
    const result = evaluateOffer(longPickup, policy, NOW);
    assert.equal(result.decision, 'skip');
    assert.deepEqual(result.reasons, ['PICKUP_TIME_LIMIT']);
    assert.equal(result.metrics?.totalTimeSeconds, 2_101);
  });

  it('skips when the combined pickup and trip ETA exceeds the approved maximum', () => {
    const longTrip = { ...offer, tripEtaSeconds: 3_400 };
    const result = evaluateOffer(longTrip, policy, NOW);
    assert.equal(result.decision, 'skip');
    assert.deepEqual(result.reasons, ['TOTAL_TIME_LIMIT']);
  });

  it('does not deduct platform commission when the observation is already driver payout', () => {
    const payout = { ...offer, fareBasis: 'driver_payout' as const };
    const result = evaluateOffer(payout, policy, NOW);
    assert.equal(result.metrics?.platformFeeMinor, 0);
    assert.equal(result.metrics?.knownContributionMinor, 14_000);
  });

  it('fails closed if a derived monetary value exceeds the safe integer range', () => {
    const extremePolicy = { ...policy, knownVariableCostPerKmMinor: Number.MAX_SAFE_INTEGER };
    const result = evaluateOffer(offer, extremePolicy, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['CALCULATION_OVERFLOW']);
    assert.equal(result.metrics, null);
  });

  it('rejects platform fee values outside basis-point bounds', () => {
    const invalidFee = { ...policy, platformFeeBpsByPlatform: { ...policy.platformFeeBpsByPlatform, uber: 10_001 } };
    const result = evaluateOffer(offer, invalidFee, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['POLICY_INVALID']);
  });

  it('rejects a policy whose skip threshold exceeds its accept threshold', () => {
    const invalidPolicy = { ...policy, skipBelowPerHourMinor: 30_000, acceptFloorPerHourMinor: 20_000 };
    const result = evaluateOffer(offer, invalidPolicy, NOW);
    assert.equal(result.decision, 'wait');
    assert.deepEqual(result.reasons, ['POLICY_INVALID']);
  });
});
