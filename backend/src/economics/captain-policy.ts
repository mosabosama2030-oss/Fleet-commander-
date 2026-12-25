/**
 * FC-ASST-01 — single source of captain-confirmed operating inputs.
 *
 * Source: Human Director's in-app chat statement, 14 Dec 2026 at 23:19
 * (Africa/Cairo). Amounts are stored in EGP minor units (piastres).
 * This module records evidence; it does not infer missing values.
 */

export type PolicyEvidence = 'VERIFIED' | 'DERIVED' | 'PROPOSED' | 'UNKNOWN';

export interface SourcedAmount {
  readonly amountMinor: number;
  readonly evidence: PolicyEvidence;
  readonly unit: 'EGP_MINOR';
}

export interface SourcedCount {
  readonly value: number;
  readonly evidence: PolicyEvidence;
  readonly unit: 'MINUTES' | 'KM';
}

export const CAPTAIN_POLICY_SOURCE = Object.freeze({
  origin: 'Human Director in-app chat',
  recordedAt: '2026-12-14T23:19:00+02:00',
  timezone: 'Africa/Cairo',
});

export const CAPTAIN_POLICY = Object.freeze({
  source: CAPTAIN_POLICY_SOURCE,
  confirmed: Object.freeze({
    netShiftTarget: Object.freeze({
      amountMinor: 100_000,
      evidence: 'VERIFIED' as const,
      unit: 'EGP_MINOR' as const,
    }),
    rentalPerShift: Object.freeze({
      amountMinor: 50_000,
      evidence: 'VERIFIED' as const,
      unit: 'EGP_MINOR' as const,
    }),
    fuelAllowancePerShift: Object.freeze({
      amountMinor: 25_000,
      evidence: 'VERIFIED' as const,
      unit: 'EGP_MINOR' as const,
    }),
    shiftDuration: Object.freeze({
      value: 480,
      evidence: 'VERIFIED' as const,
      unit: 'MINUTES' as const,
    }),
    maximumShiftDistance: Object.freeze({
      value: 200,
      evidence: 'VERIFIED' as const,
      unit: 'KM' as const,
    }),
    minimumNetPerOperatingKm: Object.freeze({
      amountMinor: 1_000,
      evidence: 'VERIFIED' as const,
      unit: 'EGP_MINOR' as const,
    }),
  }),
  derived: Object.freeze({
    preCommissionShiftRevenue: Object.freeze({
      amountMinor: 175_000,
      evidence: 'DERIVED' as const,
      unit: 'EGP_MINOR' as const,
      derivation: '100000 + 50000 + 25000 piastres',
    }),
    preCommissionRevenuePerHour: Object.freeze({
      amountMinor: 21_875,
      evidence: 'DERIVED' as const,
      unit: 'EGP_MINOR' as const,
      derivation: '175000 piastres / 8 hours',
    }),
    preCommissionRevenuePerKm: Object.freeze({
      amountMinor: 875,
      evidence: 'DERIVED' as const,
      unit: 'EGP_MINOR' as const,
      derivation: '175000 piastres / 200 km',
    }),
  }),
  unresolved: Object.freeze({
    fuelAllowanceIncludesCng: Object.freeze({
      value: null,
      evidence: 'UNKNOWN' as const,
    }),
    fullDayRental: Object.freeze({
      amountMinor: 80_000,
      evidence: 'PROPOSED' as const,
      unit: 'EGP_MINOR' as const,
    }),
    blendedFuelCostPerKm: Object.freeze({
      amountMinor: 150,
      evidence: 'PROPOSED' as const,
      unit: 'EGP_MINOR' as const,
    }),
  }),
});

/**
 * Rejects an incomplete or altered policy record. This checks data integrity,
 * not the truth of an external assertion or a human approval signature.
 */
export function policyIssues(candidate: unknown = CAPTAIN_POLICY): readonly string[] {
  if (candidate === null || typeof candidate !== 'object' || Array.isArray(candidate)) {
    return Object.freeze(['POLICY_NOT_OBJECT']);
  }

  const policy = candidate as Record<string, unknown>;
  const confirmed = policy['confirmed'];
  const source = policy['source'];
  const unresolved = policy['unresolved'];
  const issues: string[] = [];

  if (source === null || typeof source !== 'object') {
    issues.push('POLICY_SOURCE_MISSING');
  } else {
    const sourceRecord = source as Record<string, unknown>;
    if (typeof sourceRecord['origin'] !== 'string' || sourceRecord['origin'].trim() === '') {
      issues.push('POLICY_SOURCE_ORIGIN_MISSING');
    }
    if (typeof sourceRecord['recordedAt'] !== 'string' || !Number.isFinite(Date.parse(sourceRecord['recordedAt']))) {
      issues.push('POLICY_SOURCE_TIMESTAMP_INVALID');
    }
    if (sourceRecord['timezone'] !== 'Africa/Cairo') {
      issues.push('POLICY_SOURCE_TIMEZONE_INVALID');
    }
  }

  if (confirmed === null || typeof confirmed !== 'object') {
    issues.push('POLICY_CONFIRMED_INPUTS_MISSING');
  } else {
    const values = confirmed as Record<string, unknown>;
    const amountFields = ['netShiftTarget', 'rentalPerShift', 'fuelAllowancePerShift', 'minimumNetPerOperatingKm'];
    for (const field of amountFields) {
      const value = values[field];
      if (value === null || typeof value !== 'object') {
        issues.push(`CONFIRMED_${field.toUpperCase()}_MISSING`);
        continue;
      }
      const record = value as Record<string, unknown>;
      if (typeof record['amountMinor'] !== 'number' || !Number.isSafeInteger(record['amountMinor']) || record['amountMinor'] <= 0) {
        issues.push(`CONFIRMED_${field.toUpperCase()}_INVALID`);
      }
      if (record['evidence'] !== 'VERIFIED' || record['unit'] !== 'EGP_MINOR') {
        issues.push(`CONFIRMED_${field.toUpperCase()}_EVIDENCE_INVALID`);
      }
    }

    for (const [field, unit] of [['shiftDuration', 'MINUTES'], ['maximumShiftDistance', 'KM']] as const) {
      const value = values[field];
      if (value === null || typeof value !== 'object') {
        issues.push(`CONFIRMED_${field.toUpperCase()}_MISSING`);
        continue;
      }
      const record = value as Record<string, unknown>;
      if (typeof record['value'] !== 'number' || !Number.isSafeInteger(record['value']) || record['value'] <= 0) {
        issues.push(`CONFIRMED_${field.toUpperCase()}_INVALID`);
      }
      if (record['evidence'] !== 'VERIFIED' || record['unit'] !== unit) {
        issues.push(`CONFIRMED_${field.toUpperCase()}_EVIDENCE_INVALID`);
      }
    }
  }

  if (unresolved === null || typeof unresolved !== 'object') {
    issues.push('POLICY_UNRESOLVED_INPUTS_MISSING');
  } else {
    const values = unresolved as Record<string, unknown>;
    const cng = values['fuelAllowanceIncludesCng'];
    if (cng === null || typeof cng !== 'object' ||
        (cng as Record<string, unknown>)['value'] !== null ||
        (cng as Record<string, unknown>)['evidence'] !== 'UNKNOWN') {
      issues.push('FUEL_ALLOWANCE_CNG_COVERAGE_MUST_REMAIN_UNKNOWN');
    }
    for (const field of ['fullDayRental', 'blendedFuelCostPerKm']) {
      const value = values[field];
      if (value === null || typeof value !== 'object') {
        issues.push(`UNRESOLVED_${field.toUpperCase()}_MISSING`);
        continue;
      }
      const record = value as Record<string, unknown>;
      if (typeof record['amountMinor'] !== 'number' || !Number.isSafeInteger(record['amountMinor']) || record['amountMinor'] <= 0 ||
          record['evidence'] !== 'PROPOSED' || record['unit'] !== 'EGP_MINOR') {
        issues.push(`UNRESOLVED_${field.toUpperCase()}_MUST_REMAIN_PROPOSED`);
      }
    }
  }

  const derived = policy['derived'];
  if (derived === null || typeof derived !== 'object') {
    issues.push('POLICY_DERIVED_INPUTS_MISSING');
  } else {
    const values = derived as Record<string, unknown>;
    const derivedFields = [
      'preCommissionShiftRevenue',
      'preCommissionRevenuePerHour',
      'preCommissionRevenuePerKm',
    ] as const;
    for (const field of derivedFields) {
      const value = values[field];
      if (value === null || typeof value !== 'object') {
        issues.push(`DERIVED_${field.toUpperCase()}_MISSING`);
        continue;
      }
      const record = value as Record<string, unknown>;
      if (typeof record['amountMinor'] !== 'number' || !Number.isSafeInteger(record['amountMinor']) ||
          record['amountMinor'] <= 0 || record['evidence'] !== 'DERIVED' ||
          record['unit'] !== 'EGP_MINOR' ||
          typeof record['derivation'] !== 'string' || record['derivation'].trim() === '') {
        issues.push(`DERIVED_${field.toUpperCase()}_INVALID`);
      }
    }

    // Verify stored derived figures against the verified source inputs; never trust a copied ratio.
    const confirmedValues = confirmed !== null && typeof confirmed === 'object'
      ? confirmed as Record<string, unknown>
      : null;
    const amount = (field: string): number | null => {
      const item = confirmedValues?.[field];
      if (item === null || typeof item !== 'object') return null;
      const value = (item as Record<string, unknown>)['amountMinor'];
      return typeof value === 'number' && Number.isSafeInteger(value) && value > 0 ? value : null;
    };
    const count = (field: string): number | null => {
      const item = confirmedValues?.[field];
      if (item === null || typeof item !== 'object') return null;
      const value = (item as Record<string, unknown>)['value'];
      return typeof value === 'number' && Number.isSafeInteger(value) && value > 0 ? value : null;
    };
    const stored = (field: string): number | null => {
      const item = values[field];
      if (item === null || typeof item !== 'object') return null;
      const value = (item as Record<string, unknown>)['amountMinor'];
      return typeof value === 'number' && Number.isSafeInteger(value) && value > 0 ? value : null;
    };

    const target = amount('netShiftTarget');
    const rent = amount('rentalPerShift');
    const fuel = amount('fuelAllowancePerShift');
    const minutes = count('shiftDuration');
    const distance = count('maximumShiftDistance');
    const shiftRevenue = stored('preCommissionShiftRevenue');
    const hourlyRevenue = stored('preCommissionRevenuePerHour');
    const kilometreRevenue = stored('preCommissionRevenuePerKm');

    if (target !== null && rent !== null && fuel !== null && shiftRevenue !== null &&
        BigInt(shiftRevenue) !== BigInt(target) + BigInt(rent) + BigInt(fuel)) {
      issues.push('DERIVED_PRECOMMISSION_SHIFT_REVENUE_MISMATCH');
    }
    if (shiftRevenue !== null && minutes !== null && hourlyRevenue !== null) {
      const numerator = BigInt(shiftRevenue) * 60n;
      if (numerator % BigInt(minutes) !== 0n ||
          numerator / BigInt(minutes) !== BigInt(hourlyRevenue)) {
        issues.push('DERIVED_PRECOMMISSION_HOURLY_REVENUE_MISMATCH');
      }
    }
    if (shiftRevenue !== null && distance !== null && kilometreRevenue !== null) {
      const numerator = BigInt(shiftRevenue);
      if (numerator % BigInt(distance) !== 0n ||
          numerator / BigInt(distance) !== BigInt(kilometreRevenue)) {
        issues.push('DERIVED_PRECOMMISSION_KILOMETRE_REVENUE_MISMATCH');
      }
    }
  }

  return Object.freeze(issues);
}
