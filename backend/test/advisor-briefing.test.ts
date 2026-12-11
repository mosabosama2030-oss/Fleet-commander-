import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { buildAdvisorBriefing } from '../src/intelligence/advisor-briefing.ts';

const acceptedOffer = {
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
} as const;

const blockedOffer = {
  status: 'evaluated',
  result: {
    decision: 'wait',
    status: 'blocked',
    reasons: ['POLICY_NOT_APPROVED'],
    metrics: null,
    policyVersion: null,
  },
} as const;

const rejectedOffer = {
  status: 'rejected',
  decision: 'wait',
  reasons: ['OFFER_INPUT_REJECTED'],
  issues: [{ field: 'fareEgp', code: 'INVALID_FORMAT' }],
  metrics: null,
  policyVersion: null,
} as const;

describe('buildAdvisorBriefing runtime guard', () => {
  it('fails closed for null input', () => {
    const result = buildAdvisorBriefing(null);
    assert.equal(result.status, 'context_rejected');
    assert.equal(result.mode, 'safety_only');
    assert.equal(result.canInteract, false);
    assert.equal(result.cards.length, 1);
    assert.equal(result.nextAction, null);
    assert.equal(result.cards[0]?.category, 'safety');
  });

  it('uses a single safety card for an unknown driver state', () => {
    const result = buildAdvisorBriefing({ driverState: 'maybe_driving', shiftState: 'active' });
    assert.equal(result.status, 'safety_only');
    assert.equal(result.mode, 'safety_only');
    assert.equal(result.canInteract, false);
    assert.equal(result.cards.length, 1);
    assert.equal(result.cards[0]?.code, 'safety.state_unknown');
    assert.equal(result.nextAction, null);
  });

  it('never exposes offer or shift guidance when the driver is driving', () => {
    const result = buildAdvisorBriefing({
      driverState: 'driving',
      shiftState: 'active',
      offer: acceptedOffer,
      selfReportedFatigue: 'very_tired',
    });
    assert.equal(result.status, 'safety_only');
    assert.equal(result.cards.length, 1);
    assert.equal(result.cards[0]?.code, 'safety.driving');
    assert.equal(result.cards[0]?.nextStep, null);
    assert.equal(result.nextAction, null);
  });

  it('rejects an invalid shift state when the driver is parked', () => {
    const result = buildAdvisorBriefing({ driverState: 'parked', shiftState: 'working' });
    assert.equal(result.status, 'context_rejected');
    assert.equal(result.mode, 'safety_only');
    assert.equal(result.canInteract, false);
    assert.equal(result.cards.length, 1);
  });

  it('rejects unsupported top-level fields instead of silently ignoring them', () => {
    const result = buildAdvisorBriefing({
      driverState: 'parked',
      shiftState: 'active',
      marketDemand: 'high',
    });
    assert.equal(result.status, 'context_rejected');
    assert.equal(result.nextAction, null);
  });

  it('rejects accessor properties without invoking the getter', () => {
    let getterCalls = 0;
    const input = { shiftState: 'active' };
    Object.defineProperty(input, 'driverState', {
      enumerable: true,
      get() {
        getterCalls += 1;
        return 'parked';
      },
    });

    const result = buildAdvisorBriefing(input);
    assert.equal(getterCalls, 0);
    assert.equal(result.status, 'context_rejected');
    assert.equal(result.canInteract, false);
    assert.equal(result.nextAction, null);
  });

  it('rejects a malformed offer result before producing normal guidance', () => {
    const malformed = {
      status: 'evaluated',
      result: {
        decision: 'accept',
        status: 'evaluated',
        reasons: ['POLICY_NOT_APPROVED'],
        metrics: null,
        policyVersion: 'bad-fixture',
      },
    };
    const result = buildAdvisorBriefing({
      driverState: 'parked',
      shiftState: 'active',
      offer: malformed,
    });
    assert.equal(result.status, 'context_rejected');
    assert.equal(result.mode, 'safety_only');
    assert.equal(result.cards.length, 1);
  });

  it('rejects metric objects with missing, extra, or unsafe fields', () => {
    const malformed = {
      ...acceptedOffer,
      result: {
        ...acceptedOffer.result,
        metrics: {
          ...acceptedOffer.result.metrics,
          totalTimeSeconds: Number.MAX_SAFE_INTEGER + 1,
          untrustedExtra: true,
        },
      },
    };
    const result = buildAdvisorBriefing({
      driverState: 'parked',
      shiftState: 'active',
      offer: malformed,
    });
    assert.equal(result.status, 'context_rejected');
    assert.equal(result.nextAction, null);
  });

  it('preserves blocked offer status and never upgrades WAIT', () => {
    const result = buildAdvisorBriefing({
      driverState: 'parked',
      shiftState: 'active',
      offer: blockedOffer,
    });
    const offerCard = result.cards.find((card) => card.code === 'offer.blocked');
    assert.ok(offerCard);
    assert.match(offerCard.title, /انتظر/);
    assert.equal(offerCard.evidence, 'UNKNOWN');
  });

  it('preserves rejected offer status and explains the invalid field', () => {
    const result = buildAdvisorBriefing({
      driverState: 'parked',
      shiftState: 'active',
      offer: rejectedOffer,
    });
    const offerCard = result.cards.find((card) => card.code === 'offer.input_rejected');
    assert.ok(offerCard);
    assert.match(offerCard.message, /الأجرة بالجنيه/);
    assert.match(offerCard.title, /انتظر/);
  });

  it('keeps ACCEPT as an explanatory, non-operational rule result', () => {
    const result = buildAdvisorBriefing({
      driverState: 'parked',
      shiftState: 'active',
      offer: acceptedOffer,
    });
    const offerCard = result.cards.find((card) => card.code === 'offer.evaluated');
    assert.ok(offerCard);
    assert.match(offerCard.title, /ACCEPT/);
    assert.match(offerCard.title, /غير مفعّلة تشغيليًا/);
    assert.match(offerCard.message, /ليست أمرًا تشغيليًا/);
    assert.equal(result.canInteract, true);
  });

  it('promotes explicit fatigue guidance above normal and informational cards', () => {
    const result = buildAdvisorBriefing({
      driverState: 'parked',
      shiftState: 'active',
      selfReportedFatigue: 'very_tired',
    });
    assert.equal(result.status, 'action_required');
    assert.equal(result.priority, 'high');
    assert.equal(result.headline, 'السلامة قبل مواصلة الوردية');
    assert.match(result.summary, /مرهق جدًا/);
    assert.match(result.nextAction ?? '', /لا تستخدم الهاتف أثناء الحركة/);
    assert.deepEqual(result.cards.map((card) => card.category), ['shift', 'wellbeing', 'offer', 'market']);
  });

  it('returns a deterministic briefing for a valid parked context', () => {
    const input = Object.freeze({ driverState: 'parked' as const, shiftState: 'active' as const });
    const first = buildAdvisorBriefing(input);
    const second = buildAdvisorBriefing(input);
    assert.deepEqual(first, second);
    assert.equal(first.status, 'informational');
    assert.equal(first.mode, 'normal');
    assert.equal(first.canInteract, true);
    assert.equal(first.headline, 'الوردية مسجلة كنشطة');
    assert.equal(first.cards.length, 3);
  });

  it('does not mutate the supplied context or offer result', () => {
    const offer = Object.freeze(acceptedOffer);
    const input = Object.freeze({
      driverState: 'parked' as const,
      shiftState: 'active' as const,
      offer,
    });
    const before = JSON.stringify(input);
    buildAdvisorBriefing(input);
    assert.equal(JSON.stringify(input), before);
  });
});
