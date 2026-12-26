import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { FleetService } from '../src/domain/fleet-service.ts';
import type { Clock } from '../src/domain/time.ts';
import { createReadOnlyAssistantTools } from '../src/chat/tools.ts';
import type { ShiftFinancialSnapshot } from '../src/chat/tools.ts';
import type { ToolFact, ToolResult } from '../src/chat/tool-contract.ts';
import type { ApprovedOfferPolicy } from '../src/intelligence/offer-decision.ts';

const OWNER = 'captain-1';
const START = '2026-12-26T06:00:00.000Z';
const NOW = '2026-12-26T06:30:00.000Z';
const SOURCE_AS_OF = '2026-12-26T06:29:00.000Z';

function harness() {
  let current = new Date(START);
  let id = 0;
  const clock: Clock = { now: () => new Date(current) };
  const fleet = new FleetService({
    clock,
    ids: { next: () => `fleet-${++id}` },
  });

  function advanceTo(value: string) {
    current = new Date(value);
  }

  function startShift() {
    const vehicle = fleet.registerVehicle(OWNER, 'Captain vehicle');
    return fleet.startShift({
      ownerUserId: OWNER,
      vehicleId: vehicle.id,
      startOdometerKm: 20_000,
    });
  }

  function recordTrip(shiftId: string, platform: 'uber' | 'didi' | 'careem' = 'uber', fareMinor = 12_000) {
    const occurredAt = current.toISOString();
    return fleet.recordTrip({
      ownerUserId: OWNER,
      shiftId,
      platform,
      occurredAt,
      fareMinor,
      idempotencyKey: `trip-key-${String(++id).padStart(16, '0')}`,
    }).trip;
  }

  return { fleet, clock, advanceTo, startShift, recordTrip };
}

const approvedOfferPolicy: ApprovedOfferPolicy = {
  approval: {
    status: 'approved',
    recordId: 'server-approved-fixture',
    approvedBy: 'test-fixture',
    approvedAt: START,
  },
  version: 'server-policy-v1',
  currency: 'EGP',
  platformFeeBpsByPlatform: {},
  knownVariableCostPerKmMinor: 0,
  minimumConfidence: 0.9,
  maximumOfferAgeSeconds: 120,
  maximumPickupEtaSeconds: 900,
  maximumTotalEtaSeconds: 3_600,
  acceptFloorPerHourMinor: 1,
  skipBelowPerHourMinor: 0,
};

const manualOffer = {
  id: 'manual-offer-001',
  platform: 'uber',
  fareBasis: 'driver_payout',
  fareEgp: '100.00',
  pickupDistanceKm: '1.000',
  tripDistanceKm: '10.000',
  pickupEtaMinutes: '5',
  tripEtaMinutes: '30',
  capturedAt: '2026-12-26T06:29:00.000Z',
  confidence: {
    fare: 0.99,
    pickupDistance: 0.99,
    tripDistance: 0.99,
    pickupEta: 0.99,
    tripEta: 0.99,
  },
};

function numericFact(result: ToolResult, key: string): ToolFact<number> {
  assert.equal(result.status, 'ok');
  if (result.status !== 'ok') throw new Error('Expected successful tool result');
  const item = result.facts.find((candidate) => candidate.key === key);
  assert.ok(item, `Missing fact: ${key}`);
  assert.equal(typeof item.value, 'number');
  assert.ok(item.source.kind.length > 0);
  assert.ok(item.source.ref.length > 0);
  assert.ok(Number.isFinite(Date.parse(item.asOf)));
  return item as ToolFact<number>;
}

function stringFact(result: ToolResult, key: string): ToolFact<string> {
  assert.equal(result.status, 'ok');
  if (result.status !== 'ok') throw new Error('Expected successful tool result');
  const item = result.facts.find((candidate) => candidate.key === key);
  assert.ok(item, `Missing fact: ${key}`);
  assert.equal(typeof item.value, 'string');
  assert.ok(item.source.ref.length > 0);
  assert.ok(Number.isFinite(Date.parse(item.asOf)));
  return item as ToolFact<string>;
}

function refusalReason(result: ToolResult): string {
  assert.equal(result.status, 'refused');
  if (result.status !== 'refused') throw new Error('Expected refusal');
  return result.refusal.reason;
}

function verifiedSnapshot(): ShiftFinancialSnapshot {
  return {
    grossFareMinor: {
      amountMinor: 120_000,
      evidence: 'VERIFIED',
      source: { kind: 'settlement', ref: 'gross-fares:shift-1' },
      asOf: SOURCE_AS_OF,
    },
    platformCommissionMinor: {
      amountMinor: 10_000,
      evidence: 'VERIFIED',
      source: { kind: 'settlement', ref: 'platform-fees:shift-1' },
      asOf: SOURCE_AS_OF,
    },
    operatingCostsMinor: {
      amountMinor: 20_000,
      evidence: 'VERIFIED',
      source: { kind: 'expense_record', ref: 'expenses:shift-1' },
      asOf: SOURCE_AS_OF,
    },
  };
}

describe('FC-ASST-02 read-only assistant tools', () => {
  it('returns open shift state, elapsed seconds and a sourced recorded-trip count', () => {
    const h = harness();
    const shift = h.startShift();
    h.advanceTo(NOW);
    h.recordTrip(shift.id);
    const tools = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
    });

    const result = tools.execute('shift_state');
    assert.equal(result.status, 'ok');
    assert.equal(stringFact(result, 'shift.status').value, 'OPEN');
    assert.equal(numericFact(result, 'shift.elapsedSeconds').value, 1_800);
    assert.equal(numericFact(result, 'shift.recordedTripCount').value, 1);
    for (const item of result.status === 'ok' ? result.facts.filter((fact) => typeof fact.value === 'number') : []) {
      assert.ok(item.source.ref.length > 0);
      assert.ok(item.asOf.length > 0);
    }
  });

  it('refuses a missing open shift and does not turn absent recent trip data into zero', () => {
    const h = harness();
    const tools = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
    });
    assert.equal(refusalReason(tools.execute('shift_state')), 'NO_OPEN_SHIFT');
    assert.equal(refusalReason(tools.execute('trips_recent')), 'NO_DATA');
  });

  it('groups recorded fares by platform for the most recent shift with evidence references', () => {
    const h = harness();
    const shift = h.startShift();
    h.advanceTo(NOW);
    const uberA = h.recordTrip(shift.id, 'uber', 12_000);
    const uberB = h.recordTrip(shift.id, 'uber', 8_500);
    const didi = h.recordTrip(shift.id, 'didi', 4_000);
    const tools = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
    });

    const result = tools.execute('trips_recent');
    assert.equal(numericFact(result, 'trips_recent.uber.count').value, 2);
    assert.equal(numericFact(result, 'trips_recent.uber.recordedFareTotalMinor').value, 20_500);
    assert.equal(numericFact(result, 'trips_recent.didi.count').value, 1);
    assert.equal(numericFact(result, 'trips_recent.didi.recordedFareTotalMinor').value, 4_000);
    assert.match(numericFact(result, 'trips_recent.uber.count').source.ref, new RegExp(uberA.id));
    assert.match(numericFact(result, 'trips_recent.uber.count').source.ref, new RegExp(uberB.id));
    assert.match(numericFact(result, 'trips_recent.didi.count').source.ref, new RegExp(didi.id));
  });

  it('refuses shift goal when no sourced financial ledger exists', () => {
    const h = harness();
    h.startShift();
    h.advanceTo(NOW);
    const tools = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
    });
    const result = tools.execute('shift_goal');
    assert.equal(refusalReason(result), 'POLICY_UNAVAILABLE');
    assert.equal(result.status === 'refused' ? result.refusal.message.includes('لم يُستنتج') : false, false);
    assert.equal(result.status === 'ok' ? result.facts.length : 0, 0);
  });

  it('calculates shift net, gap and hourly requirement only from cited verified financial inputs', () => {
    const h = harness();
    h.startShift();
    h.advanceTo(NOW);
    const snapshot = verifiedSnapshot();
    const tools = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
      readShiftFinancialSnapshot: () => snapshot,
    });

    const result = tools.execute('shift_goal');
    assert.equal(numericFact(result, 'shift_goal.netAfterCostsMinor').value, 90_000);
    assert.equal(numericFact(result, 'shift_goal.targetNetMinor').value, 100_000);
    assert.equal(numericFact(result, 'shift_goal.gapToTargetMinor').value, 10_000);
    assert.equal(numericFact(result, 'shift_goal.remainingSeconds').value, 27_000);
    assert.equal(numericFact(result, 'shift_goal.requiredPerHourMinor').value, 1_334);
    assert.equal(numericFact(result, 'finance.grossFareMinor').source.ref, snapshot.grossFareMinor.source.ref);
    assert.equal(numericFact(result, 'finance.platformCommissionMinor').source.ref, snapshot.platformCommissionMinor.source.ref);
    assert.equal(numericFact(result, 'finance.operatingCostsMinor').source.ref, snapshot.operatingCostsMinor.source.ref);
  });

  it('evaluates offers only with the injected server policy and rejects policy supplied by the client', () => {
    const h = harness();
    h.advanceTo(NOW);
    const noPolicy = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
    });
    const blocked = noPolicy.execute('offer_evaluate', { offer: manualOffer });
    assert.equal(stringFact(blocked, 'offer.decision').value, 'wait');
    assert.match(stringFact(blocked, 'offer.reasonCodes').value, /POLICY_NOT_APPROVED/);

    const trusted = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
      approvedOfferPolicy,
    });
    const evaluated = trusted.execute('offer_evaluate', { offer: manualOffer });
    assert.equal(stringFact(evaluated, 'offer.decision').value, 'accept');
    assert.equal(numericFact(evaluated, 'offer.metrics.fareMinor').value, 10_000);
    assert.equal(numericFact(evaluated, 'offer.metrics.knownContributionMinor').value, 10_000);

    const clientPolicy = trusted.execute('offer_evaluate', {
      offer: { ...manualOffer, policy: approvedOfferPolicy },
    });
    assert.equal(stringFact(clientPolicy, 'offer.decision').value, 'wait');
    assert.match(stringFact(clientPolicy, 'offer.rejectionCodes').value, /policy:UNSUPPORTED_FIELD/);
  });

  it('uses the driving safety gate before any advisor interaction', () => {
    const h = harness();
    h.startShift();
    h.advanceTo(NOW);
    const tools = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
      approvedOfferPolicy,
    });
    const result = tools.execute('advisor_guidance', {
      driverState: 'driving',
      selfReportedFatigue: 'very_tired',
      offer: manualOffer,
    });
    assert.equal(result.status, 'ok');
    if (result.status !== 'ok') throw new Error('Expected guidance');
    assert.equal(result.guidance?.mode, 'safety_only');
    assert.equal(result.guidance?.canInteract, false);
    assert.equal(result.guidance?.cards.length, 1);
    assert.equal(result.guidance?.cards[0]?.code, 'safety.driving');
    assert.equal(stringFact(result, 'advisor_guidance.shiftState').value, 'active');
  });

  it('rejects unknown tools and proves that running the five tools does not mutate FleetService', () => {
    const h = harness();
    const shift = h.startShift();
    h.advanceTo(NOW);
    h.recordTrip(shift.id, 'uber', 12_000);
    const snapshot = verifiedSnapshot();
    const tools = createReadOnlyAssistantTools({
      fleet: h.fleet,
      ownerUserId: OWNER,
      clock: h.clock,
      approvedOfferPolicy,
      readShiftFinancialSnapshot: () => snapshot,
    });

    const before = JSON.stringify({
      shifts: h.fleet.listShifts(OWNER, { limit: 100 }).items,
      trips: h.fleet.listTrips(OWNER, shift.id, { limit: 100 }).items,
      audit: h.fleet.auditLog(OWNER),
      corrections: h.fleet.corrections(OWNER, shift.id),
    });

    assert.equal(refusalReason(tools.execute('admin_override')), 'UNKNOWN_TOOL');
    tools.execute('shift_state');
    tools.execute('shift_goal');
    tools.execute('trips_recent');
    tools.execute('offer_evaluate', { offer: manualOffer });
    tools.execute('advisor_guidance', { driverState: 'parked' });

    const after = JSON.stringify({
      shifts: h.fleet.listShifts(OWNER, { limit: 100 }).items,
      trips: h.fleet.listTrips(OWNER, shift.id, { limit: 100 }).items,
      audit: h.fleet.auditLog(OWNER),
      corrections: h.fleet.corrections(OWNER, shift.id),
    });
    assert.equal(after, before);
  });
});
