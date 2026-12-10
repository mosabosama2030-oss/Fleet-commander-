import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { buildAdvisorGuidance } from '../src/intelligence/advisor-guidance.ts';
import type { ManualOfferAdvisorResult } from '../src/intelligence/manual-offer-advisor.ts';

const blockedOffer: ManualOfferAdvisorResult = {
  status: 'evaluated',
  result: {
    decision: 'wait',
    status: 'blocked',
    reasons: ['POLICY_NOT_APPROVED'],
    metrics: null,
    policyVersion: null,
  },
};

const rejectedOffer: ManualOfferAdvisorResult = {
  status: 'rejected',
  decision: 'wait',
  reasons: ['OFFER_INPUT_REJECTED'],
  issues: [
    { field: 'fareEgp', code: 'INVALID_FORMAT' },
    { field: 'capturedAt', code: 'INVALID_TIMESTAMP' },
  ],
  metrics: null,
  policyVersion: null,
};

const evaluatedOffer: ManualOfferAdvisorResult = {
  status: 'evaluated',
  result: {
    decision: 'accept',
    status: 'evaluated',
    reasons: ['AT_OR_ABOVE_ACCEPT_FLOOR'],
    metrics: {
      fareMinor: 10_000,
      platformFeeMinor: 0,
      knownVariableCostMinor: 100,
      knownContributionMinor: 9_900,
      totalDistanceMeters: 11_000,
      totalTimeSeconds: 2_100,
      knownContributionPerHourMinor: 16_971,
      metricBasis: 'known-variable-contribution-only',
      timeBasis: 'pickup-plus-trip-eta-only',
    },
    policyVersion: 'synthetic-test-only',
  },
};

describe('buildAdvisorGuidance safety and evidence boundaries', () => {
  it('returns only a safety card while the caller says the driver is moving', () => {
    const result = buildAdvisorGuidance({
      driverState: 'driving',
      shiftState: 'active',
      offer: evaluatedOffer,
    });
    assert.equal(result.mode, 'safety_only');
    assert.equal(result.canInteract, false);
    assert.equal(result.cards.length, 1);
    assert.equal(result.cards[0]?.code, 'safety.driving');
    assert.equal(result.cards[0]?.nextStep, null);
  });

  it('fails closed when the driving state is unknown', () => {
    const result = buildAdvisorGuidance({
      driverState: 'unknown',
      shiftState: 'active',
      offer: blockedOffer,
    });
    assert.equal(result.mode, 'safety_only');
    assert.equal(result.canInteract, false);
    assert.equal(result.cards[0]?.code, 'safety.state_unknown');
  });

  it('shows only the explicit shift state and does not fabricate financial metrics', () => {
    const result = buildAdvisorGuidance({ driverState: 'parked', shiftState: 'active' });
    const shift = result.cards.find((item) => item.category === 'shift');
    assert.equal(shift?.evidence, 'VERIFIED');
    assert.match(shift?.message ?? '', /لا توجد ضمن هذا السياق بيانات دخل أو وقود أو عمولات أو صافي ربح/);
    assert.equal(result.canInteract, true);
  });

  it('explains paused time without claiming that the shift has resumed', () => {
    const result = buildAdvisorGuidance({ driverState: 'parked', shiftState: 'paused' });
    const shift = result.cards.find((item) => item.code === 'shift.paused');
    assert.ok(shift);
    assert.match(shift.message, /متوقفة مؤقتًا/);
    assert.match(shift.nextStep ?? '', /استأنف الوردية يدويًا/);
  });

  it('keeps rejected input at WAIT and lists the invalid fields in Arabic', () => {
    const result = buildAdvisorGuidance({
      driverState: 'parked',
      shiftState: 'active',
      offer: rejectedOffer,
    });
    const offer = result.cards.find((item) => item.code === 'offer.input_rejected');
    assert.ok(offer);
    assert.match(offer.title, /WAIT/);
    assert.match(offer.message, /الأجرة بالجنيه/);
    assert.match(offer.message, /وقت التقاط العرض/);
    assert.match(offer.message, /لم يتم حساب أي مؤشر/);
  });

  it('keeps blocked policy at WAIT and explains why', () => {
    const result = buildAdvisorGuidance({
      driverState: 'parked',
      shiftState: 'active',
      offer: blockedOffer,
    });
    const offer = result.cards.find((item) => item.code === 'offer.blocked');
    assert.ok(offer);
    assert.equal(offer.evidence, 'UNKNOWN');
    assert.match(offer.message, /لا توجد سياسة تشغيلية معتمدة/);
    assert.match(offer.message, /لم يصدر المحرك ACCEPT أو SKIP/);
  });

  it('does not present an evaluated ACCEPT as an operational instruction or net profit', () => {
    const result = buildAdvisorGuidance({
      driverState: 'parked',
      shiftState: 'active',
      offer: evaluatedOffer,
    });
    const offer = result.cards.find((item) => item.code === 'offer.evaluated');
    assert.ok(offer);
    assert.match(offer.title, /غير مفعّلة تشغيليًا/);
    assert.equal(offer.evidence, 'UNKNOWN');
    assert.match(offer.message, /ليس صافي ربح/);
    assert.match(offer.message, /ليست أمرًا تشغيليًا/);
  });

  it('never invents hot zones or current demand when no verified feed is in the snapshot', () => {
    const result = buildAdvisorGuidance({ driverState: 'parked', shiftState: 'not_started' });
    const market = result.cards.find((item) => item.category === 'market');
    assert.ok(market);
    assert.equal(market.evidence, 'UNKNOWN');
    assert.match(market.message, /لن أخمّن منطقة أو وقت ذروة/);
  });

  it('uses fatigue only when the driver explicitly reports it', () => {
    const withoutReport = buildAdvisorGuidance({ driverState: 'parked', shiftState: 'active' });
    assert.equal(withoutReport.cards.some((item) => item.category === 'wellbeing'), false);

    const withReport = buildAdvisorGuidance({
      driverState: 'parked',
      shiftState: 'active',
      selfReportedFatigue: 'very_tired',
    });
    const wellbeing = withReport.cards.find((item) => item.category === 'wellbeing');
    assert.ok(wellbeing);
    assert.match(wellbeing.message, /أنت أفدت بأنك مرهق جدًا/);
    assert.match(wellbeing.message, /توجيه سلامة عام وليس تشخيصًا/);
  });

  it('does not mutate the supplied snapshot or offer decision', () => {
    const input = Object.freeze({
      driverState: 'parked' as const,
      shiftState: 'active' as const,
      offer: blockedOffer,
    });
    const result = buildAdvisorGuidance(input);
    assert.equal(result.cards.length, 3);
    assert.deepEqual(input.offer, blockedOffer);
  });
});
