import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  CAPTAIN_POLICY,
  CAPTAIN_POLICY_SOURCE,
  policyIssues,
} from '../src/economics/captain-policy.ts';
import { calculatePlatformCommission } from '../src/economics/platform-commission.ts';

describe('FC-ASST-01 captain policy evidence', () => {
  it('records the captain-confirmed operating inputs with their source', () => {
    assert.equal(CAPTAIN_POLICY_SOURCE.origin, 'Human Director in-app chat');
    assert.equal(CAPTAIN_POLICY_SOURCE.recordedAt, '2026-12-14T23:19:00+02:00');
    assert.equal(CAPTAIN_POLICY.confirmed.netShiftTarget.amountMinor, 100_000);
    assert.equal(CAPTAIN_POLICY.confirmed.rentalPerShift.amountMinor, 50_000);
    assert.equal(CAPTAIN_POLICY.confirmed.fuelAllowancePerShift.amountMinor, 25_000);
    assert.equal(CAPTAIN_POLICY.confirmed.shiftDuration.value, 480);
    assert.equal(CAPTAIN_POLICY.confirmed.maximumShiftDistance.value, 200);
    assert.equal(CAPTAIN_POLICY.confirmed.minimumNetPerOperatingKm.amountMinor, 1_000);
    for (const input of Object.values(CAPTAIN_POLICY.confirmed)) {
      assert.equal(input.evidence, 'VERIFIED');
    }
  });

  it('records the planning arithmetic as DERIVED and keeps it distinct from the net offer floor', () => {
    assert.equal(CAPTAIN_POLICY.derived.preCommissionShiftRevenue.amountMinor, 175_000);
    assert.equal(CAPTAIN_POLICY.derived.preCommissionRevenuePerHour.amountMinor, 21_875);
    assert.equal(CAPTAIN_POLICY.derived.preCommissionRevenuePerKm.amountMinor, 875);
    assert.equal(CAPTAIN_POLICY.derived.preCommissionRevenuePerKm.evidence, 'DERIVED');
    assert.equal(CAPTAIN_POLICY.confirmed.minimumNetPerOperatingKm.amountMinor, 1_000);
  });

  it('keeps the fuel coverage UNKNOWN and unconfirmed alternatives PROPOSED', () => {
    assert.equal(CAPTAIN_POLICY.unresolved.fuelAllowanceIncludesCng.value, null);
    assert.equal(CAPTAIN_POLICY.unresolved.fuelAllowanceIncludesCng.evidence, 'UNKNOWN');
    assert.equal(CAPTAIN_POLICY.unresolved.fullDayRental.amountMinor, 80_000);
    assert.equal(CAPTAIN_POLICY.unresolved.fullDayRental.evidence, 'PROPOSED');
    assert.equal(CAPTAIN_POLICY.unresolved.blendedFuelCostPerKm.amountMinor, 150);
    assert.equal(CAPTAIN_POLICY.unresolved.blendedFuelCostPerKm.evidence, 'PROPOSED');
  });

  it('accepts the complete, source-backed captain policy', () => {
    assert.deepEqual(policyIssues(), []);
  });

  it('rejects a missing or invalid verified financial input', () => {
    const invalid = {
      ...CAPTAIN_POLICY,
      confirmed: {
        ...CAPTAIN_POLICY.confirmed,
        netShiftTarget: {
          ...CAPTAIN_POLICY.confirmed.netShiftTarget,
          amountMinor: 100_000.5,
        },
      },
    };
    assert.ok(policyIssues(invalid).includes('CONFIRMED_NETSHIFTTARGET_INVALID'));

    const mismatchedDerived = {
      ...CAPTAIN_POLICY,
      derived: {
        ...CAPTAIN_POLICY.derived,
        preCommissionRevenuePerKm: {
          ...CAPTAIN_POLICY.derived.preCommissionRevenuePerKm,
          amountMinor: 876,
        },
      },
    };
    assert.ok(policyIssues(mismatchedDerived).includes('DERIVED_PRECOMMISSION_KILOMETRE_REVENUE_MISMATCH'));
    assert.ok(policyIssues(null).includes('POLICY_NOT_OBJECT'));
  });
});

describe('FC-ASST-01 platform commission', () => {
  it('does not charge Uber before a tenth completed ride', () => {
    const result = calculatePlatformCommission({
      platform: 'uber',
      settlementScope: 'driver_account',
      completedRidesInSettlementCycle: 9,
    });
    assert.deepEqual(result, {
      status: 'calculated',
      platform: 'uber',
      commissionMinor: 0,
      event: 'NO_CHARGE_EVENT',
      settlementScope: 'driver_account',
      evidence: 'VERIFIED',
    });
  });

  it('charges Uber EGP 100 at each tenth completed ride, not EGP 10 on every ride', () => {
    const ninth = calculatePlatformCommission({ platform: 'uber', settlementScope: 'vehicle', completedRidesInSettlementCycle: 9 });
    const tenth = calculatePlatformCommission({ platform: 'uber', settlementScope: 'vehicle', completedRidesInSettlementCycle: 10 });
    const twentieth = calculatePlatformCommission({ platform: 'uber', settlementScope: 'vehicle', completedRidesInSettlementCycle: 20 });
    assert.equal(ninth.status, 'calculated');
    assert.equal(tenth.status, 'calculated');
    assert.equal(twentieth.status, 'calculated');
    if (ninth.status !== 'calculated' || ninth.platform !== 'uber' ||
        tenth.status !== 'calculated' || tenth.platform !== 'uber' ||
        twentieth.status !== 'calculated' || twentieth.platform !== 'uber') {
      throw new Error('Expected calculated Uber results');
    }
    assert.equal(ninth.commissionMinor, 0);
    assert.equal(tenth.commissionMinor, 10_000);
    assert.equal(tenth.event, 'TENTH_COMPLETED_RIDE');
    assert.equal(tenth.settlementScope, 'vehicle');
    assert.equal(twentieth.commissionMinor, 10_000);
  });

  it('calculates DiDi 8 percent plus the explicitly supplied fixed charge in piastres', () => {
    const result = calculatePlatformCommission({
      platform: 'didi',
      grossFareMinor: 10_007,
      fixedFeeMinor: 800,
      fixedFeeEvidenceRef: 'receipt-uber-didi-2026-12-01',
    });
    assert.deepEqual(result, {
      status: 'calculated',
      platform: 'didi',
      commissionMinor: 1_601,
      percentageMinor: 801,
      fixedFeeMinor: 800,
      fixedFeeEvidenceRef: 'receipt-uber-didi-2026-12-01',
      evidence: 'VERIFIED',
      fixedFeeSelection: 'EXPLICIT_INPUT_WITH_EVIDENCE',
    });
  });

  it('requires an explicit DiDi fixed charge and rejects values outside its stated range', () => {
    const missing = calculatePlatformCommission({ platform: 'didi', grossFareMinor: 10_000 });
    const outside = calculatePlatformCommission({
      platform: 'didi',
      grossFareMinor: 10_000,
      fixedFeeMinor: 700,
      fixedFeeEvidenceRef: 'settlement-row-700',
    });
    const noEvidence = calculatePlatformCommission({
      platform: 'didi',
      grossFareMinor: 10_000,
      fixedFeeMinor: 800,
    });
    const noScope = calculatePlatformCommission({
      platform: 'uber',
      completedRidesInSettlementCycle: 10,
    });
    assert.equal(missing.status, 'needs_input');
    assert.equal(outside.status, 'needs_input');
    assert.equal(noEvidence.status, 'needs_input');
    assert.equal(noScope.status, 'needs_input');
    if (missing.status !== 'needs_input' || outside.status !== 'needs_input' ||
        noEvidence.status !== 'needs_input' || noScope.status !== 'needs_input') {
      throw new Error('Expected commission calculator to fail closed');
    }
    assert.equal(missing.reason, 'DIDI_FIXED_FEE_REQUIRED');
    assert.equal(outside.reason, 'DIDI_FIXED_FEE_OUT_OF_RANGE');
    assert.equal(outside.evidence, 'PROPOSED');
    assert.equal(noEvidence.reason, 'DIDI_FIXED_FEE_EVIDENCE_REQUIRED');
    assert.equal(noScope.reason, 'UBER_SETTLEMENT_SCOPE_UNKNOWN');
  });

  it('refuses unsupported platform schedules instead of applying a generic percentage', () => {
    for (const platform of ['careem', 'indrive', 'other']) {
      const result = calculatePlatformCommission({ platform });
      assert.equal(result.status, 'needs_input');
      if (result.status !== 'needs_input') throw new Error('Expected an explicit refusal');
      assert.equal(result.reason, 'PLATFORM_POLICY_UNAVAILABLE');
      assert.equal(result.platform, platform);
    }
  });
});
