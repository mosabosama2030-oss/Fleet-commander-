import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { evaluateManualOffer } from '../src/intelligence/manual-offer-advisor.ts';
import type { ApprovedOfferPolicy } from '../src/intelligence/offer-decision.ts';

const NOW = '2026-12-04T18:00:00.000Z';
const validInput = {
  id: 'manual-advisor-001', platform: 'uber', fareBasis: 'driver_payout',
  fareEgp: '100.00', pickupDistanceKm: '1.000', tripDistanceKm: '10.000',
  pickupEtaMinutes: '5', tripEtaMinutes: '30', capturedAt: NOW,
  confidence: { fare: 0.99, pickupDistance: 0.99, tripDistance: 0.99, pickupEta: 0.99, tripEta: 0.99 },
};
const approvedTestPolicy: ApprovedOfferPolicy = {
  approval: { status: 'approved', recordId: 'TEST-FIXTURE-ONLY', approvedBy: 'automated-test', approvedAt: NOW },
  version: 'test-only-v1', currency: 'EGP', platformFeeBpsByPlatform: {},
  knownVariableCostPerKmMinor: 0, minimumConfidence: 0.9, maximumOfferAgeSeconds: 120,
  maximumPickupEtaSeconds: 900, maximumTotalEtaSeconds: 3600,
  acceptFloorPerHourMinor: 1, skipBelowPerHourMinor: 0,
};

describe('manual offer advisor composition', () => {
  it('rejects malformed input as WAIT without metrics', () => {
    const result = evaluateManualOffer({ ...validInput, fareEgp: 'bad' }, approvedTestPolicy, NOW);
    assert.equal(result.status, 'rejected');
    if (result.status !== 'rejected') throw new Error('Expected rejected result');
    assert.equal(result.decision, 'wait'); assert.equal(result.metrics, null);
    assert.ok(result.issues.some((issue) => issue.field === 'fareEgp'));
  });
  it('fails closed when trusted policy is absent', () => {
    const result = evaluateManualOffer(validInput, null, NOW);
    assert.equal(result.status, 'evaluated');
    if (result.status !== 'evaluated') throw new Error('Expected evaluated result');
    assert.equal(result.result.decision, 'wait');
    assert.deepEqual(result.result.reasons, ['POLICY_NOT_APPROVED']);
  });
  it('does not treat pending policy metadata as approved', () => {
    const pending = { ...approvedTestPolicy, approval: { ...approvedTestPolicy.approval, status: 'pending' as const } };
    const result = evaluateManualOffer(validInput, pending as unknown as ApprovedOfferPolicy, NOW);
    assert.equal(result.status, 'evaluated');
    if (result.status !== 'evaluated') throw new Error('Expected evaluated result');
    assert.equal(result.result.decision, 'wait');
    assert.deepEqual(result.result.reasons, ['POLICY_NOT_APPROVED']);
  });
  it('passes normalized data to deterministic kernel and preserves metric caveats', () => {
    const result = evaluateManualOffer(validInput, approvedTestPolicy, NOW);
    assert.equal(result.status, 'evaluated');
    if (result.status !== 'evaluated') throw new Error('Expected evaluated result');
    assert.equal(result.result.decision, 'accept');
    assert.equal(result.result.metrics?.metricBasis, 'known-variable-contribution-only');
    assert.equal(result.result.metrics?.timeBasis, 'pickup-plus-trip-eta-only');
  });
  it('returns WAIT for a stale offer', () => {
    const result = evaluateManualOffer(validInput, approvedTestPolicy, '2026-12-04T18:10:00.000Z');
    assert.equal(result.status, 'evaluated');
    if (result.status !== 'evaluated') throw new Error('Expected evaluated result');
    assert.equal(result.result.decision, 'wait');
    assert.deepEqual(result.result.reasons, ['OFFER_STALE']);
  });
  it('rejects policy embedded in offer payload', () => {
    const result = evaluateManualOffer({ ...validInput, policy: approvedTestPolicy }, approvedTestPolicy, NOW);
    assert.equal(result.status, 'rejected');
    if (result.status !== 'rejected') throw new Error('Expected rejected result');
    assert.ok(result.issues.some((issue) => issue.field === 'policy' && issue.code === 'UNSUPPORTED_FIELD'));
  });
});