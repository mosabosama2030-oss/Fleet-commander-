import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  normalizeManualOfferInput,
  type ManualOfferInput,
} from '../src/intelligence/manual-offer-intake.ts';

const validInput: ManualOfferInput = {
  id: 'manual-offer-001',
  platform: 'uber',
  fareBasis: 'driver_payout',
  fareEgp: '100.25',
  pickupDistanceKm: '1.250',
  tripDistanceKm: '12.5',
  pickupEtaMinutes: '4.5',
  tripEtaMinutes: '35',
  capturedAt: '2026-12-04T14:00:00.000Z',
  confidence: {
    fare: 0.98,
    pickupDistance: 0.95,
    tripDistance: 0.95,
    pickupEta: 0.9,
    tripEta: 0.9,
  },
};

function normalized(input: unknown = validInput) {
  const result = normalizeManualOfferInput(input);
  assert.equal(result.status, 'normalized');
  if (result.status !== 'normalized') throw new Error('Expected normalized result');
  return result.observation;
}

function rejected(input: unknown) {
  const result = normalizeManualOfferInput(input);
  assert.equal(result.status, 'rejected');
  if (result.status !== 'rejected') throw new Error('Expected rejected result');
  assert.equal(result.recommendation, 'wait');
  return result.issues;
}

describe('manual offer intake', () => {
  it('normalizes EGP, kilometres, and minutes into exact minor units', () => {
    const observation = normalized();
    assert.equal(observation.fareMinor, 10_025);
    assert.equal(observation.pickupDistanceMeters, 1_250);
    assert.equal(observation.tripDistanceMeters, 12_500);
    assert.equal(observation.pickupEtaSeconds, 270);
    assert.equal(observation.tripEtaSeconds, 2_100);
    assert.equal(observation.currency, 'EGP');
    assert.equal(observation.source, 'manual');
  });

  it('accepts Arabic-Indic digits and the Arabic decimal separator', () => {
    const observation = normalized({
      ...validInput,
      fareEgp: '١٢٣٫٤٥',
      pickupDistanceKm: '١٫٢٥٠',
      tripDistanceKm: '٢٫٥٠٠',
      pickupEtaMinutes: '٢٫٥',
      tripEtaMinutes: '١٠',
    });
    assert.equal(observation.fareMinor, 12_345);
    assert.equal(observation.pickupDistanceMeters, 1_250);
    assert.equal(observation.tripDistanceMeters, 2_500);
    assert.equal(observation.pickupEtaSeconds, 150);
    assert.equal(observation.tripEtaSeconds, 600);
  });

  it('accepts Persian digits without changing their numeric meaning', () => {
    const observation = normalized({ ...validInput, fareEgp: '۱۲٫۳۴' });
    assert.equal(observation.fareMinor, 1_234);
  });

  it('trims identifiers and timestamps but does not coerce numeric JSON values', () => {
    const observation = normalized({
      ...validInput,
      id: '  manual-2  ',
      capturedAt: '  2026-12-04T14:00:00.000Z  ',
    });
    assert.equal(observation.id, 'manual-2');
    assert.equal(observation.capturedAt, '2026-12-04T14:00:00.000Z');
    assert.ok(rejected({ ...validInput, fareEgp: 100.25 }).some((issue) => issue.field === 'fareEgp' && issue.code === 'INVALID_TYPE'));
  });

  it('rejects a value that would require rounding to whole seconds', () => {
    assert.ok(rejected({ ...validInput, pickupEtaMinutes: '1.01' }).some((issue) => issue.code === 'PRECISION_LOSS'));
  });

  it('rejects excess decimal precision instead of rounding currency or distance', () => {
    assert.ok(rejected({ ...validInput, fareEgp: '10.001' }).some((issue) => issue.field === 'fareEgp'));
    assert.ok(rejected({ ...validInput, tripDistanceKm: '1.0001' }).some((issue) => issue.field === 'tripDistanceKm'));
  });

  it('rejects commas, grouping separators, signs, exponents, and mixed number formats', () => {
    for (const value of ['1,25', '١٬٢٥', '-1', '+1', '1e2', '1.2.3']) {
      assert.ok(rejected({ ...validInput, fareEgp: value }).some((issue) => issue.field === 'fareEgp'));
    }
  });

  it('rejects missing fields without filling defaults', () => {
    const { fareEgp: _fareEgp, ...incomplete } = validInput;
    const issues = rejected(incomplete);
    assert.ok(issues.some((issue) => issue.field === 'fareEgp' && issue.code === 'MISSING_FIELD'));
  });

  it('rejects unknown fields, including attempts to override source or currency', () => {
    const issues = rejected({ ...validInput, source: 'notification', currency: 'USD' });
    assert.ok(issues.some((issue) => issue.field === 'source' && issue.code === 'UNSUPPORTED_FIELD'));
    assert.ok(issues.some((issue) => issue.field === 'currency' && issue.code === 'UNSUPPORTED_FIELD'));
  });

  it('rejects null, arrays, and objects with custom prototypes', () => {
    assert.equal(normalizeManualOfferInput(null).status, 'rejected');
    assert.equal(normalizeManualOfferInput([]).status, 'rejected');
    const custom = Object.assign(Object.create({ inherited: true }), validInput);
    assert.equal(normalizeManualOfferInput(custom).status, 'rejected');
  });

  it('rejects unsupported platforms and fare bases', () => {
    assert.ok(rejected({ ...validInput, platform: 'unknown' }).some((issue) => issue.field === 'platform'));
    assert.ok(rejected({ ...validInput, fareBasis: 'estimated' }).some((issue) => issue.field === 'fareBasis'));
  });

  it('rejects zero fares, zero trip distance, and zero trip ETA', () => {
    assert.ok(rejected({ ...validInput, fareEgp: '0' }).some((issue) => issue.field === 'fareEgp'));
    assert.ok(rejected({ ...validInput, tripDistanceKm: '0' }).some((issue) => issue.field === 'tripDistanceKm'));
    assert.ok(rejected({ ...validInput, tripEtaMinutes: '0' }).some((issue) => issue.field === 'tripEtaMinutes'));
  });

  it('requires an explicit timezone on the capture timestamp', () => {
    assert.ok(rejected({ ...validInput, capturedAt: '2026-12-04T14:00:00' }).some((issue) => issue.code === 'INVALID_TIMESTAMP'));
  });

  it('rejects malformed calendar timestamps', () => {
    assert.ok(rejected({ ...validInput, capturedAt: 'not-a-date' }).some((issue) => issue.field === 'capturedAt'));
  });

  it('rejects impossible calendar dates and out-of-range timestamp components', () => {
    for (const capturedAt of ['2026-02-30T14:00:00.000Z','2025-02-29T14:00:00.000Z','2026-13-01T14:00:00.000Z','2026-12-04T25:00:00.000Z','2026-12-04T14:00:00+25:00']) {
      assert.ok(rejected({ ...validInput, capturedAt }).some((issue) => issue.field === 'capturedAt' && issue.code === 'INVALID_TIMESTAMP'));
    }
  });

  it('accepts a valid Gregorian leap-day timestamp', () => {
    assert.equal(normalized({ ...validInput, capturedAt: '2024-02-29T14:00:00.000Z' }).capturedAt, '2024-02-29T14:00:00.000Z');
  });

  it('requires every confidence score and never invents a score', () => {
    const { tripEta: _tripEta, ...partialConfidence } = validInput.confidence;
    const issues = rejected({ ...validInput, confidence: partialConfidence });
    assert.ok(issues.some((issue) => issue.field === 'confidence.tripEta' && issue.code === 'MISSING_FIELD'));
  });

  it('rejects confidence values outside the closed interval 0..1', () => {
    assert.ok(rejected({
      ...validInput,
      confidence: { ...validInput.confidence, fare: 1.01 },
    }).some((issue) => issue.field === 'confidence.fare' && issue.code === 'INVALID_CONFIDENCE'));
  });

  it('rejects extra confidence properties rather than silently ignoring them', () => {
    assert.ok(rejected({
      ...validInput,
      confidence: { ...validInput.confidence, modelScore: 0.99 },
    }).some((issue) => issue.field === 'confidence.modelScore' && issue.code === 'UNSUPPORTED_FIELD'));
  });

  it('rejects values larger than JavaScript safe integer bounds', () => {
    assert.ok(rejected({
      ...validInput,
      fareEgp: '99999999999999999',
    }).some((issue) => issue.code === 'OUT_OF_RANGE'));
  });

  it('accepts zero pickup distance and zero pickup ETA as explicit values', () => {
    const observation = normalized({
      ...validInput,
      pickupDistanceKm: '0',
      pickupEtaMinutes: '0',
    });
    assert.equal(observation.pickupDistanceMeters, 0);
    assert.equal(observation.pickupEtaSeconds, 0);
  });

  it('does not make an accept/skip decision or contact an external service', () => {
    const result = normalizeManualOfferInput(validInput);
    assert.deepEqual(Object.keys(result).sort(), ['observation', 'status']);
  });
});
