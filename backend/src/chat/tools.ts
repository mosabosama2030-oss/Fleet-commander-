import type { Clock } from '../domain/time.ts';
import type { ListOptions, Page, Shift, Trip } from '../domain/types.ts';
import { CAPTAIN_POLICY, CAPTAIN_POLICY_SOURCE, policyIssues } from '../economics/captain-policy.ts';
import { evaluateManualOffer } from '../intelligence/manual-offer-advisor.ts';
import type { ApprovedOfferPolicy } from '../intelligence/offer-decision.ts';
import { buildAdvisorGuidance } from '../intelligence/advisor-guidance.ts';
import type {
  AdvisorDriverState,
  AdvisorSelfReportedFatigue,
  AdvisorShiftState,
} from '../intelligence/advisor-guidance.ts';
import {
  isToolName,
} from './tool-contract.ts';
import type {
  ToolFact,
  ToolRefusalReason,
  ToolResult,
  ToolSource,
  ToolSourceKind,
  ToolSuccess,
  ToolName,
} from './tool-contract.ts';

export interface FleetReadPort {
  listShifts(ownerUserId: string, options?: ListOptions): Page<Shift>;
  listTrips(ownerUserId: string, shiftId: string, options?: ListOptions): Page<Trip>;
}

export interface SourcedFinancialAmount {
  readonly amountMinor: number;
  readonly evidence: 'VERIFIED';
  readonly source: ToolSource;
  readonly asOf: string;
}

export interface ShiftFinancialSnapshot {
  /** Total gross fares before platform commission for this shift. */
  readonly grossFareMinor: SourcedFinancialAmount;
  /** Actual platform commissions supported by settlement records. */
  readonly platformCommissionMinor: SourcedFinancialAmount;
  /** Actual operating costs supported by expense records. */
  readonly operatingCostsMinor: SourcedFinancialAmount;
}

export interface ReadOnlyAssistantToolsDeps {
  /** Deliberately expose only read methods, not the FleetService mutation API. */
  readonly fleet: FleetReadPort;
  readonly ownerUserId: string;
  readonly clock: Clock;
  /** Trusted server configuration only; never read from a tool request. */
  readonly approvedOfferPolicy?: ApprovedOfferPolicy | null;
  /** Optional server-side evidence reader. Without it shift_goal refuses rather than estimating. */
  readonly readShiftFinancialSnapshot?: (
    ownerUserId: string,
    shiftId: string,
  ) => ShiftFinancialSnapshot | null;
}

export interface ReadOnlyAssistantTools {
  execute(name: string, input?: unknown): ToolResult;
}

const PAGE_SIZE = 100; // FleetService's documented maximum page size.

function isRecord(value: unknown): value is Record<string, unknown> {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) return false;
  try {
    const prototype = Object.getPrototypeOf(value);
    return prototype === Object.prototype || prototype === null;
  } catch {
    return false;
  }
}

function hasOnlyKeys(value: Record<string, unknown>, keys: readonly string[]): boolean {
  const allowed = new Set(keys);
  return Object.keys(value).every((key) => allowed.has(key));
}

function validIso(value: unknown): value is string {
  if (typeof value !== 'string' || value.trim() === '') return false;
  const millis = Date.parse(value);
  return Number.isFinite(millis) && new Date(millis).toISOString() === new Date(value).toISOString();
}

function resultNow(clock: Clock): { date: Date; asOf: string } {
  const date = clock.now();
  if (!(date instanceof Date) || !Number.isFinite(date.getTime())) {
    throw new Error('assistant tool clock returned an invalid date');
  }
  return { date, asOf: date.toISOString() };
}

function source(kind: ToolSourceKind, ref: string): ToolSource {
  return Object.freeze({ kind, ref });
}

function fact<T extends string | number | boolean | null>(
  key: string,
  value: T,
  evidence: 'VERIFIED' | 'DERIVED' | 'PROPOSED' | 'UNKNOWN',
  origin: ToolSource,
  asOf: string,
  unit?: string,
): ToolFact<T> {
  return Object.freeze({
    key,
    value,
    evidence,
    source: origin,
    asOf,
    ...(unit === undefined ? {} : { unit }),
  });
}

function success(
  tool: ToolName,
  asOf: string,
  facts: readonly ToolFact[],
  guidance?: ReturnType<typeof buildAdvisorGuidance>,
): ToolSuccess {
  return Object.freeze({
    status: 'ok',
    tool,
    asOf,
    facts: Object.freeze([...facts]),
    ...(guidance === undefined ? {} : { guidance }),
  });
}

function refusal(
  tool: string,
  asOf: string,
  reason: ToolRefusalReason,
  message: string,
): ToolResult {
  return Object.freeze({
    status: 'refused',
    tool,
    asOf,
    refusal: Object.freeze({ reason, message }),
  });
}

function collectPages<T>(
  load: (options?: ListOptions) => Page<T>,
): readonly T[] {
  const output: T[] = [];
  const cursors = new Set<string>();
  let cursor: string | undefined;
  while (true) {
    const page = load(cursor === undefined ? { limit: PAGE_SIZE } : { limit: PAGE_SIZE, cursor });
    output.push(...page.items);
    if (page.nextCursor === null) return Object.freeze(output);
    if (page.nextCursor === '' || cursors.has(page.nextCursor)) {
      throw new Error('read-only tool pagination cursor repeated');
    }
    cursors.add(page.nextCursor);
    cursor = page.nextCursor;
  }
}

function readShifts(deps: ReadOnlyAssistantToolsDeps): readonly Shift[] {
  return collectPages((options) => deps.fleet.listShifts(deps.ownerUserId, options));
}

function readTrips(
  deps: ReadOnlyAssistantToolsDeps,
  shiftId: string,
): readonly Trip[] {
  return collectPages((options) => deps.fleet.listTrips(deps.ownerUserId, shiftId, options));
}

type OpenShiftResult =
  | { readonly status: 'found'; readonly shift: Shift }
  | { readonly status: 'none' }
  | { readonly status: 'ambiguous' };

function openShift(shifts: readonly Shift[]): OpenShiftResult {
  const open = shifts.filter((shift) => shift.status === 'OPEN');
  if (open.length > 1) return { status: 'ambiguous' };
  const shift = open[0];
  return shift ? { status: 'found', shift } : { status: 'none' };
}

function latestShift(shifts: readonly Shift[]): Shift | null {
  const sorted = [...shifts].sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt));
  return sorted[0] ?? null;
}

function elapsedSeconds(shift: Shift, now: Date): number | null {
  const started = Date.parse(shift.startedAt);
  if (!Number.isFinite(started) || started > now.getTime()) return null;
  const seconds = Math.floor((now.getTime() - started) / 1_000);
  return Number.isSafeInteger(seconds) && seconds >= 0 ? seconds : null;
}

function validSourcedAmount(
  value: unknown,
  nowMillis: number,
): value is SourcedFinancialAmount {
  if (!isRecord(value)) return false;
  if (typeof value['amountMinor'] !== 'number' ||
      !Number.isSafeInteger(value['amountMinor']) ||
      value['amountMinor'] < 0 ||
      value['evidence'] !== 'VERIFIED' ||
      !validIso(value['asOf']) ||
      Date.parse(value['asOf']) > nowMillis) {
    return false;
  }
  const origin = value['source'];
  if (!isRecord(origin) ||
      !['fleet_record', 'fleet_query', 'settlement', 'expense_record'].includes(String(origin['kind'])) ||
      typeof origin['ref'] !== 'string' ||
      origin['ref'].trim() === '') {
    return false;
  }
  return true;
}

function emptyInput(input: unknown): boolean {
  return input === undefined ||
    (isRecord(input) && Object.keys(input).length === 0);
}

function shiftStateTool(
  deps: ReadOnlyAssistantToolsDeps,
  asOf: string,
  now: Date,
): ToolResult {
  if (!emptyInput(undefined)) return refusal('shift_state', asOf, 'INVALID_INPUT', 'لا تقبل أداة حالة الوردية مدخلات من العميل.');
  const state = openShift(readShifts(deps));
  if (state.status === 'none') {
    return refusal('shift_state', asOf, 'NO_OPEN_SHIFT', 'لا توجد وردية مفتوحة مسجلة لهذا الكابتن.');
  }
  if (state.status === 'ambiguous') {
    return refusal('shift_state', asOf, 'NO_DATA', 'سجل النواة يحتوي على أكثر من وردية مفتوحة؛ أوقفت القراءة بدل اختيار وردية بالتخمين.');
  }

  const shift = state.shift;
  const elapsed = elapsedSeconds(shift, now);
  if (elapsed === null) {
    return refusal('shift_state', asOf, 'NO_DATA', 'وقت بداية الوردية غير صالح أو يقع في المستقبل؛ لا يمكن حساب الزمن المنقضي.');
  }
  const trips = readTrips(deps, shift.id);
  const recorded = trips.filter((trip) => trip.status === 'RECORDED');
  const shiftSource = source('fleet_record', `shift:${shift.id}`);
  const tripsSource = source(
    'fleet_query',
    `shift:${shift.id}:recorded-trips:${recorded.map((trip) => trip.id).join(',') || 'empty-result'}`,
  );

  return success('shift_state', asOf, [
    fact('shift.id', shift.id, 'VERIFIED', shiftSource, asOf),
    fact('shift.status', shift.status, 'VERIFIED', shiftSource, asOf),
    fact('shift.startedAt', shift.startedAt, 'VERIFIED', shiftSource, asOf),
    fact('shift.elapsedSeconds', elapsed, 'DERIVED', source('derived', `elapsed-from:${shift.id}`), asOf, 'seconds'),
    fact('shift.recordedTripCount', recorded.length, 'VERIFIED', tripsSource, asOf, 'trips'),
  ]);
}

function shiftGoalTool(
  deps: ReadOnlyAssistantToolsDeps,
  asOf: string,
  now: Date,
): ToolResult {
  const state = openShift(readShifts(deps));
  if (state.status === 'none') {
    return refusal('shift_goal', asOf, 'NO_OPEN_SHIFT', 'لا توجد وردية مفتوحة يمكن ربط هدف الصافي بها.');
  }
  if (state.status === 'ambiguous') {
    return refusal('shift_goal', asOf, 'NO_DATA', 'توجد أكثر من وردية مفتوحة؛ لا يمكن إسناد دفتر مالي إلى وردية واحدة بأمان.');
  }
  if (policyIssues().length > 0) {
    return refusal('shift_goal', asOf, 'POLICY_UNAVAILABLE', 'سياسة هدف الكابتن لا تجتاز فحص سلامة المصدر؛ لم يُحسب أي رقم.');
  }
  if (!deps.readShiftFinancialSnapshot) {
    return refusal('shift_goal', asOf, 'POLICY_UNAVAILABLE', 'لا يوجد دفتر موثّق يجمع الأجرة الإجمالية والعمولات والمصروفات الفعلية؛ لا يمكن استنتاج الصافي من سجل الأجرة وحده.');
  }

  let snapshot: ShiftFinancialSnapshot | null;
  try {
    snapshot = deps.readShiftFinancialSnapshot(deps.ownerUserId, state.shift.id);
  } catch {
    return refusal('shift_goal', asOf, 'NO_DATA', 'تعذر قراءة دفتر الإيرادات والعمولات والمصروفات؛ لم يُعامل الفشل كصفر.');
  }
  if (!isRecord(snapshot) ||
      !validSourcedAmount(snapshot.grossFareMinor, now.getTime()) ||
      !validSourcedAmount(snapshot.platformCommissionMinor, now.getTime()) ||
      !validSourcedAmount(snapshot.operatingCostsMinor, now.getTime())) {
    return refusal('shift_goal', asOf, 'NO_DATA', 'الدفتر المالي ناقص أو بلا مصدر وتوقيت صالح لكل عنصر؛ لم يُستبدل أي عنصر مفقود بصفر.');
  }

  const gross = snapshot.grossFareMinor;
  const fees = snapshot.platformCommissionMinor;
  const costs = snapshot.operatingCostsMinor;
  const netBig = BigInt(gross.amountMinor) - BigInt(fees.amountMinor) - BigInt(costs.amountMinor);
  const gapBig = BigInt(CAPTAIN_POLICY.confirmed.netShiftTarget.amountMinor) > netBig
    ? BigInt(CAPTAIN_POLICY.confirmed.netShiftTarget.amountMinor) - netBig
    : 0n;
  const netMinor = Number(netBig);
  const gapMinor = Number(gapBig);
  if (!Number.isSafeInteger(netMinor) || !Number.isSafeInteger(gapMinor)) {
    return refusal('shift_goal', asOf, 'NO_DATA', 'نتيجة دفتر الصافي تتجاوز حدود الدقة الرقمية؛ لم يُعرض رقم تقريبي.');
  }

  const elapsed = elapsedSeconds(state.shift, now);
  if (elapsed === null) {
    return refusal('shift_goal', asOf, 'NO_DATA', 'وقت بداية الوردية غير صالح؛ تعذر حساب الوقت المتبقي.');
  }
  const totalSeconds = CAPTAIN_POLICY.confirmed.shiftDuration.value * 60;
  const remainingSeconds = Math.max(0, totalSeconds - elapsed);
  if (remainingSeconds === 0) {
    return refusal('shift_goal', asOf, 'NO_DATA', 'انتهت تغطية الوردية القياسية أو لم يبق وقت موثّق؛ لا يمكن حساب المطلوب في الساعة المتبقية.');
  }

  const requiredPerHourBig = (gapBig * 3_600n + BigInt(remainingSeconds) - 1n) / BigInt(remainingSeconds);
  const requiredPerHourMinor = Number(requiredPerHourBig);
  if (!Number.isSafeInteger(requiredPerHourMinor)) {
    return refusal('shift_goal', asOf, 'NO_DATA', 'المطلوب في الساعة يتجاوز حدود الدقة الرقمية؛ لم يُعرض رقم تقريبي.');
  }

  const policySource = source('policy', CAPTAIN_POLICY_SOURCE.recordedAt);
  const inputRefs = [gross.source.ref, fees.source.ref, costs.source.ref].join('|');
  const derivedSource = source('derived', `shift-net:${state.shift.id}:${inputRefs}`);

  return success('shift_goal', asOf, [
    fact('finance.grossFareMinor', gross.amountMinor, gross.evidence, gross.source, gross.asOf, 'EGP_MINOR'),
    fact('finance.platformCommissionMinor', fees.amountMinor, fees.evidence, fees.source, fees.asOf, 'EGP_MINOR'),
    fact('finance.operatingCostsMinor', costs.amountMinor, costs.evidence, costs.source, costs.asOf, 'EGP_MINOR'),
    fact('shift_goal.targetNetMinor', CAPTAIN_POLICY.confirmed.netShiftTarget.amountMinor, 'VERIFIED', policySource, asOf, 'EGP_MINOR'),
    fact('shift_goal.netAfterCostsMinor', netMinor, 'DERIVED', derivedSource, asOf, 'EGP_MINOR'),
    fact('shift_goal.gapToTargetMinor', gapMinor, 'DERIVED', derivedSource, asOf, 'EGP_MINOR'),
    fact('shift_goal.remainingSeconds', remainingSeconds, 'DERIVED', source('derived', `shift-time:${state.shift.id}:captain-policy`), asOf, 'seconds'),
    fact('shift_goal.requiredPerHourMinor', requiredPerHourMinor, 'DERIVED', derivedSource, asOf, 'EGP_MINOR_PER_HOUR'),
  ]);
}

function tripsRecentTool(
  deps: ReadOnlyAssistantToolsDeps,
  asOf: string,
): ToolResult {
  const shifts = readShifts(deps);
  const recentShift = latestShift(shifts);
  if (!recentShift) {
    return refusal('trips_recent', asOf, 'NO_DATA', 'لا توجد وردية مسجلة يمكن استخدامها لتحديد أحدث مجموعة رحلات.');
  }
  const trips = readTrips(deps, recentShift.id).filter((trip) => trip.status === 'RECORDED');
  if (trips.length === 0) {
    return refusal('trips_recent', asOf, 'NO_DATA', 'لا توجد رحلات مسجلة في أحدث وردية؛ لم يُعرض إجمالي أجرة يساوي صفرًا.');
  }

  const groups = new Map<string, Trip[]>();
  for (const trip of trips) {
    const group = groups.get(trip.platform) ?? [];
    group.push(trip);
    groups.set(trip.platform, group);
  }

  const facts: ToolFact[] = [
    fact('trips_recent.shiftId', recentShift.id, 'VERIFIED', source('fleet_record', `shift:${recentShift.id}`), asOf),
  ];
  for (const platform of [...groups.keys()].sort()) {
    const items = groups.get(platform) ?? [];
    const total = items.reduce((sum, trip) => sum + BigInt(trip.fare.amountMinor), 0n);
    const totalMinor = Number(total);
    if (!Number.isSafeInteger(totalMinor)) {
      return refusal('trips_recent', asOf, 'NO_DATA', 'إجمالي الأجرة المسجلة يتجاوز حدود الدقة الرقمية؛ لم يُعرض رقم تقريبي.');
    }
    const ids = items.map((trip) => trip.id).sort().join(',');
    const origin = source('fleet_query', `shift:${recentShift.id}:platform:${platform}:trips:${ids}`);
    facts.push(
      fact(`trips_recent.${platform}.count`, items.length, 'VERIFIED', origin, asOf, 'trips'),
      fact(`trips_recent.${platform}.recordedFareTotalMinor`, totalMinor, 'VERIFIED', origin, asOf, 'EGP_MINOR'),
    );
  }
  return success('trips_recent', asOf, facts);
}

function offerEvaluateTool(
  deps: ReadOnlyAssistantToolsDeps,
  asOf: string,
  input: unknown,
): ToolResult {
  if (!isRecord(input) || !hasOnlyKeys(input, ['offer']) || !Object.prototype.hasOwnProperty.call(input, 'offer')) {
    return refusal('offer_evaluate', asOf, 'INVALID_INPUT', 'أرسل العرض داخل الحقل offer فقط؛ لا تقبل الأداة سياسة مالية من العميل.');
  }
  const offerInput = input['offer'];
  const offerId = isRecord(offerInput) && typeof offerInput['id'] === 'string'
    ? offerInput['id'].trim()
    : 'unidentified-offer';
  const evaluation = evaluateManualOffer(offerInput, deps.approvedOfferPolicy ?? null, asOf);
  const origin = source('offer_observation', offerId.slice(0, 128));
  if (evaluation.status === 'rejected') {
    return success('offer_evaluate', asOf, [
      fact('offer.decision', 'wait', 'DERIVED', origin, asOf),
      fact('offer.evaluationStatus', 'rejected', 'DERIVED', origin, asOf),
      fact('offer.rejectionCodes', evaluation.issues.map((issue) => `${issue.field}:${issue.code}`).join(','), 'VERIFIED', origin, asOf),
    ]);
  }

  const result = evaluation.result;
  const facts: ToolFact[] = [
    fact('offer.decision', result.decision, result.status === 'blocked' ? 'UNKNOWN' : 'DERIVED', origin, asOf),
    fact('offer.evaluationStatus', result.status, result.status === 'blocked' ? 'UNKNOWN' : 'DERIVED', origin, asOf),
    fact('offer.reasonCodes', result.reasons.join(','), result.status === 'blocked' ? 'UNKNOWN' : 'DERIVED', origin, asOf),
  ];
  if (result.policyVersion !== null) {
    facts.push(fact('offer.policyVersion', result.policyVersion, 'VERIFIED', source('policy', result.policyVersion), asOf));
  }
  if (result.metrics !== null) {
    const metricSource = source('derived', `offer:${offerId}:policy:${result.policyVersion}`);
    const metrics = result.metrics;
    facts.push(
      fact('offer.metrics.fareMinor', metrics.fareMinor, 'DERIVED', origin, asOf, 'EGP_MINOR'),
      fact('offer.metrics.platformFeeMinor', metrics.platformFeeMinor, 'DERIVED', metricSource, asOf, 'EGP_MINOR'),
      fact('offer.metrics.knownVariableCostMinor', metrics.knownVariableCostMinor, 'DERIVED', metricSource, asOf, 'EGP_MINOR'),
      fact('offer.metrics.knownContributionMinor', metrics.knownContributionMinor, 'DERIVED', metricSource, asOf, 'EGP_MINOR'),
      fact('offer.metrics.totalDistanceMeters', metrics.totalDistanceMeters, 'DERIVED', origin, asOf, 'meters'),
      fact('offer.metrics.totalTimeSeconds', metrics.totalTimeSeconds, 'DERIVED', origin, asOf, 'seconds'),
      fact('offer.metrics.knownContributionPerHourMinor', metrics.knownContributionPerHourMinor, 'DERIVED', metricSource, asOf, 'EGP_MINOR_PER_HOUR'),
    );
  }
  return success('offer_evaluate', asOf, facts);
}

function advisorGuidanceTool(
  deps: ReadOnlyAssistantToolsDeps,
  asOf: string,
  input: unknown,
): ToolResult {
  if (!isRecord(input) || !hasOnlyKeys(input, ['driverState', 'selfReportedFatigue', 'offer'])) {
    return refusal('advisor_guidance', asOf, 'INVALID_INPUT', 'مدخلات الإرشاد غير صالحة أو تحتوي حقولًا غير مسموح بها.');
  }
  const driverState = input['driverState'];
  if (driverState !== 'driving' && driverState !== 'parked' && driverState !== 'unknown') {
    return refusal('advisor_guidance', asOf, 'INVALID_INPUT', 'حالة القيادة يجب أن تكون driving أو parked أو unknown؛ لا تُستنتج من النموذج.');
  }
  const fatigue = input['selfReportedFatigue'];
  if (fatigue !== undefined && fatigue !== null &&
      fatigue !== 'okay' && fatigue !== 'tired' && fatigue !== 'very_tired') {
    return refusal('advisor_guidance', asOf, 'INVALID_INPUT', 'مستوى الإرهاق يجب أن يكون تصريحًا ذاتيًا صالحًا أو يُترك دون قيمة.');
  }

  const shifts = readShifts(deps);
  const open = openShift(shifts);
  if (open.status === 'ambiguous') {
    return refusal('advisor_guidance', asOf, 'NO_DATA', 'حالة النواة غير متسقة: أكثر من وردية مفتوحة.');
  }
  let shiftState: AdvisorShiftState = 'not_started';
  if (open.status === 'found') {
    shiftState = 'active';
  } else if (latestShift(shifts)) {
    shiftState = 'ended';
  }

  let offer: ReturnType<typeof evaluateManualOffer> | null = null;
  if (Object.prototype.hasOwnProperty.call(input, 'offer')) {
    offer = evaluateManualOffer(input['offer'], deps.approvedOfferPolicy ?? null, asOf);
  }
  const guidance = buildAdvisorGuidance({
    driverState: driverState as AdvisorDriverState,
    shiftState,
    ...(offer === null ? {} : { offer }),
    ...(fatigue === undefined || fatigue === null ? {} : { selfReportedFatigue: fatigue as AdvisorSelfReportedFatigue }),
  });
  const driverSource = source('derived', 'caller-supplied-driver-state');
  const shiftSource = open.status === 'found'
    ? source('fleet_record', `shift:${open.shift.id}`)
    : source('fleet_query', 'latest-shift-state');
  return success('advisor_guidance', asOf, [
    fact('advisor_guidance.mode', guidance.mode, 'DERIVED', driverSource, asOf),
    fact('advisor_guidance.canInteract', guidance.canInteract, driverState === 'parked' ? 'UNKNOWN' : 'UNKNOWN', driverSource, asOf),
    fact('advisor_guidance.shiftState', shiftState, 'VERIFIED', shiftSource, asOf),
  ], guidance);
}

/**
 * Creates five read-only assistant tools. No mutation method is exposed on the
 * Fleet port; missing evidence returns an explicit refusal instead of zero.
 */
export function createReadOnlyAssistantTools(
  deps: ReadOnlyAssistantToolsDeps,
): ReadOnlyAssistantTools {
  return Object.freeze({
    execute(name: string, input?: unknown): ToolResult {
      const { date: now, asOf } = resultNow(deps.clock);
      if (!isToolName(name)) {
        return refusal(name, asOf, 'UNKNOWN_TOOL', 'اسم الأداة غير موجود في القائمة المغلقة.');
      }
      try {
        switch (name) {
          case 'shift_state':
            return emptyInput(input)
              ? shiftStateTool(deps, asOf, now)
              : refusal(name, asOf, 'INVALID_INPUT', 'أداة حالة الوردية لا تقبل مدخلات.');
          case 'shift_goal':
            return emptyInput(input)
              ? shiftGoalTool(deps, asOf, now)
              : refusal(name, asOf, 'INVALID_INPUT', 'أداة هدف الوردية لا تقبل مدخلات من العميل.');
          case 'trips_recent':
            return emptyInput(input)
              ? tripsRecentTool(deps, asOf)
              : refusal(name, asOf, 'INVALID_INPUT', 'أداة الرحلات الأخيرة لا تقبل مدخلات.');
          case 'offer_evaluate':
            return offerEvaluateTool(deps, asOf, input);
          case 'advisor_guidance':
            return advisorGuidanceTool(deps, asOf, input);
        }
      } catch {
        return refusal(name, asOf, 'NO_DATA', 'تعذرت قراءة بيانات النواة؛ لم تُنفذ أي كتابة ولم تُستبدل البيانات المفقودة بصفر.');
      }
    },
  });
}
