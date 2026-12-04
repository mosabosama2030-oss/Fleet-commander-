import { PLATFORMS } from '../domain/types.ts';
import type { Platform } from '../domain/types.ts';
import type {
  FareBasis,
  OfferConfidence,
  OfferObservation,
} from './offer-decision.ts';

export interface ManualOfferInput {
  readonly id: string;
  readonly platform: Platform;
  readonly fareBasis: FareBasis;
  /** Egyptian pounds as a decimal string, for example "125.50" or "١٢٥٫٥٠". */
  readonly fareEgp: string;
  /** Kilometres as a decimal string with at most 3 fractional digits. */
  readonly pickupDistanceKm: string;
  readonly tripDistanceKm: string;
  /** Minutes as a decimal string. The value must convert to an exact whole second. */
  readonly pickupEtaMinutes: string;
  readonly tripEtaMinutes: string;
  /** ISO-8601 timestamp with an explicit UTC marker or offset. */
  readonly capturedAt: string;
  /** Supplied explicitly by the capture flow; never inferred by this module. */
  readonly confidence: OfferConfidence;
}

export type ManualOfferIntakeIssueCode =
  | 'MISSING_FIELD'
  | 'UNSUPPORTED_FIELD'
  | 'INVALID_TYPE'
  | 'INVALID_FORMAT'
  | 'PRECISION_LOSS'
  | 'OUT_OF_RANGE'
  | 'UNSUPPORTED_VALUE'
  | 'INVALID_TIMESTAMP'
  | 'INVALID_CONFIDENCE';

export interface ManualOfferIntakeIssue {
  readonly field: string;
  readonly code: ManualOfferIntakeIssueCode;
}

export type ManualOfferIntakeResult =
  | {
      readonly status: 'normalized';
      readonly observation: OfferObservation;
    }
  | {
      readonly status: 'rejected';
      readonly recommendation: 'wait';
      readonly issues: readonly ManualOfferIntakeIssue[];
    };

const INPUT_FIELDS = [
  'id',
  'platform',
  'fareBasis',
  'fareEgp',
  'pickupDistanceKm',
  'tripDistanceKm',
  'pickupEtaMinutes',
  'tripEtaMinutes',
  'capturedAt',
  'confidence',
] as const;

const CONFIDENCE_FIELDS = [
  'fare',
  'pickupDistance',
  'tripDistance',
  'pickupEta',
  'tripEta',
] as const;

const MAX_INPUT_LENGTH = 64;
const MAX_ID_LENGTH = 128;

function isRecord(value: unknown): value is Record<string, unknown> {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) return false;
  const prototype = Object.getPrototypeOf(value);
  return prototype === Object.prototype || prototype === null;
}

function addIssue(
  issues: ManualOfferIntakeIssue[],
  field: string,
  code: ManualOfferIntakeIssueCode,
): void {
  issues.push({ field, code });
}

function checkExactFields(
  value: Record<string, unknown>,
  allowedFields: readonly string[],
  prefix: string,
  issues: ManualOfferIntakeIssue[],
): void {
  for (const field of allowedFields) {
    if (!Object.prototype.hasOwnProperty.call(value, field)) {
      addIssue(issues, prefix + field, 'MISSING_FIELD');
    }
  }

  const allowed = new Set(allowedFields);
  const unexpected = Object.keys(value).filter((field) => !allowed.has(field)).sort();
  for (const field of unexpected) {
    addIssue(issues, prefix + field, 'UNSUPPORTED_FIELD');
  }
}

function normalizeDigits(value: string): string {
  return value
    .replace(/[\u0660-\u0669]/g, (digit) => String(digit.charCodeAt(0) - 0x0660))
    .replace(/[\u06F0-\u06F9]/g, (digit) => String(digit.charCodeAt(0) - 0x06f0))
    .replace(/\u066B/g, '.');
}

function parseScaledDecimal(
  value: unknown,
  field: string,
  scale: number,
  maxFractionDigits: number,
  issues: ManualOfferIntakeIssue[],
): number | null {
  if (typeof value !== 'string') {
    addIssue(issues, field, 'INVALID_TYPE');
    return null;
  }

  const normalized = normalizeDigits(value.trim());
  if (normalized.length === 0 || normalized.length > MAX_INPUT_LENGTH) {
    addIssue(issues, field, normalized.length > MAX_INPUT_LENGTH ? 'OUT_OF_RANGE' : 'INVALID_FORMAT');
    return null;
  }

  if (!/^\d+(?:\.\d+)?$/.test(normalized)) {
    addIssue(issues, field, 'INVALID_FORMAT');
    return null;
  }

  const [wholePart = '', fractionPart = ''] = normalized.split('.');
  if (fractionPart.length > maxFractionDigits) {
    addIssue(issues, field, 'INVALID_FORMAT');
    return null;
  }

  try {
    const denominator = 10n ** BigInt(fractionPart.length);
    const whole = BigInt(wholePart);
    const fraction = fractionPart.length > 0 ? BigInt(fractionPart) : 0n;
    const numerator = (whole * denominator + fraction) * BigInt(scale);

    if (numerator % denominator !== 0n) {
      addIssue(issues, field, 'PRECISION_LOSS');
      return null;
    }

    const scaled = numerator / denominator;
    if (scaled > BigInt(Number.MAX_SAFE_INTEGER)) {
      addIssue(issues, field, 'OUT_OF_RANGE');
      return null;
    }
    return Number(scaled);
  } catch {
    addIssue(issues, field, 'OUT_OF_RANGE');
    return null;
  }
}

function parseText(
  value: unknown,
  field: string,
  issues: ManualOfferIntakeIssue[],
): string | null {
  if (typeof value !== 'string') {
    addIssue(issues, field, 'INVALID_TYPE');
    return null;
  }
  const result = value.trim();
  if (result.length === 0 || result.length > MAX_ID_LENGTH) {
    addIssue(issues, field, result.length > MAX_ID_LENGTH ? 'OUT_OF_RANGE' : 'INVALID_FORMAT');
    return null;
  }
  return result;
}

function parsePlatform(value: unknown, issues: ManualOfferIntakeIssue[]): Platform | null {
  if (typeof value !== 'string') {
    addIssue(issues, 'platform', 'INVALID_TYPE');
    return null;
  }
  if (!(PLATFORMS as readonly string[]).includes(value)) {
    addIssue(issues, 'platform', 'UNSUPPORTED_VALUE');
    return null;
  }
  return value as Platform;
}

function parseFareBasis(value: unknown, issues: ManualOfferIntakeIssue[]): FareBasis | null {
  if (typeof value !== 'string') {
    addIssue(issues, 'fareBasis', 'INVALID_TYPE');
    return null;
  }
  if (value !== 'driver_payout' && value !== 'gross_fare') {
    addIssue(issues, 'fareBasis', 'UNSUPPORTED_VALUE');
    return null;
  }
  return value;
}

function parseTimestamp(value: unknown, issues: ManualOfferIntakeIssue[]): string | null {
  if (typeof value !== 'string') {
    addIssue(issues, 'capturedAt', 'INVALID_TYPE');
    return null;
  }
  const timestamp = value.trim();
  const hasExplicitZone = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?(?:Z|[+-]\d{2}:\d{2})$/.test(timestamp);
  if (!hasExplicitZone || !Number.isFinite(Date.parse(timestamp))) {
    addIssue(issues, 'capturedAt', 'INVALID_TIMESTAMP');
    return null;
  }
  return timestamp;
}

function parseConfidence(value: unknown, issues: ManualOfferIntakeIssue[]): OfferConfidence | null {
  if (!isRecord(value)) {
    addIssue(issues, 'confidence', 'INVALID_TYPE');
    return null;
  }

  checkExactFields(value, CONFIDENCE_FIELDS, 'confidence.', issues);
  const parsed: Partial<Record<(typeof CONFIDENCE_FIELDS)[number], number>> = {};

  for (const field of CONFIDENCE_FIELDS) {
    if (!Object.prototype.hasOwnProperty.call(value, field)) continue;
    const score = value[field];
    if (typeof score !== 'number' || !Number.isFinite(score) || score < 0 || score > 1) {
      addIssue(issues, 'confidence.' + field, 'INVALID_CONFIDENCE');
      continue;
    }
    parsed[field] = score;
  }

  if (CONFIDENCE_FIELDS.some((field) => parsed[field] === undefined)) return null;
  return {
    fare: parsed.fare as number,
    pickupDistance: parsed.pickupDistance as number,
    tripDistance: parsed.tripDistance as number,
    pickupEta: parsed.pickupEta as number,
    tripEta: parsed.tripEta as number,
  };
}

/**
 * Converts an explicit manual entry into the strict observation shape consumed by
 * the offer-decision kernel. This function does not infer missing fields or choose
 * confidence values, and it never evaluates or executes a ride decision.
 *
 * Unit conversions are exact: EGP -> piastres (100), km -> metres (1000),
 * and minutes -> seconds (60). Values that cannot be represented exactly are rejected.
 */
export function normalizeManualOfferInput(input: unknown): ManualOfferIntakeResult {
  if (!isRecord(input)) {
    return {
      status: 'rejected',
      recommendation: 'wait',
      issues: [{ field: 'input', code: 'INVALID_TYPE' }],
    };
  }

  const issues: ManualOfferIntakeIssue[] = [];
  checkExactFields(input, INPUT_FIELDS, '', issues);

  const id = Object.prototype.hasOwnProperty.call(input, 'id')
    ? parseText(input.id, 'id', issues)
    : null;
  const platform = Object.prototype.hasOwnProperty.call(input, 'platform')
    ? parsePlatform(input.platform, issues)
    : null;
  const fareBasis = Object.prototype.hasOwnProperty.call(input, 'fareBasis')
    ? parseFareBasis(input.fareBasis, issues)
    : null;
  const fareMinor = Object.prototype.hasOwnProperty.call(input, 'fareEgp')
    ? parseScaledDecimal(input.fareEgp, 'fareEgp', 100, 2, issues)
    : null;
  const pickupDistanceMeters = Object.prototype.hasOwnProperty.call(input, 'pickupDistanceKm')
    ? parseScaledDecimal(input.pickupDistanceKm, 'pickupDistanceKm', 1_000, 3, issues)
    : null;
  const tripDistanceMeters = Object.prototype.hasOwnProperty.call(input, 'tripDistanceKm')
    ? parseScaledDecimal(input.tripDistanceKm, 'tripDistanceKm', 1_000, 3, issues)
    : null;
  const pickupEtaSeconds = Object.prototype.hasOwnProperty.call(input, 'pickupEtaMinutes')
    ? parseScaledDecimal(input.pickupEtaMinutes, 'pickupEtaMinutes', 60, 2, issues)
    : null;
  const tripEtaSeconds = Object.prototype.hasOwnProperty.call(input, 'tripEtaMinutes')
    ? parseScaledDecimal(input.tripEtaMinutes, 'tripEtaMinutes', 60, 2, issues)
    : null;
  const capturedAt = Object.prototype.hasOwnProperty.call(input, 'capturedAt')
    ? parseTimestamp(input.capturedAt, issues)
    : null;
  const confidence = Object.prototype.hasOwnProperty.call(input, 'confidence')
    ? parseConfidence(input.confidence, issues)
    : null;

  if (fareMinor !== null && fareMinor <= 0) addIssue(issues, 'fareEgp', 'OUT_OF_RANGE');
  if (pickupDistanceMeters !== null && pickupDistanceMeters < 0) addIssue(issues, 'pickupDistanceKm', 'OUT_OF_RANGE');
  if (tripDistanceMeters !== null && tripDistanceMeters <= 0) addIssue(issues, 'tripDistanceKm', 'OUT_OF_RANGE');
  if (pickupEtaSeconds !== null && pickupEtaSeconds < 0) addIssue(issues, 'pickupEtaMinutes', 'OUT_OF_RANGE');
  if (tripEtaSeconds !== null && tripEtaSeconds <= 0) addIssue(issues, 'tripEtaMinutes', 'OUT_OF_RANGE');

  if (
    issues.length > 0 ||
    id === null ||
    platform === null ||
    fareBasis === null ||
    fareMinor === null ||
    pickupDistanceMeters === null ||
    tripDistanceMeters === null ||
    pickupEtaSeconds === null ||
    tripEtaSeconds === null ||
    capturedAt === null ||
    confidence === null
  ) {
    return {
      status: 'rejected',
      recommendation: 'wait',
      issues,
    };
  }

  return {
    status: 'normalized',
    observation: {
      id,
      platform,
      source: 'manual',
      currency: 'EGP',
      fareBasis,
      fareMinor,
      pickupDistanceMeters,
      tripDistanceMeters,
      pickupEtaSeconds,
      tripEtaSeconds,
      capturedAt,
      confidence,
    },
  };
}
