import { normalizeManualOfferInput } from './manual-offer-intake.ts';
import { evaluateOffer } from './offer-decision.ts';
import type { ApprovedOfferPolicy, OfferDecisionResult } from './offer-decision.ts';

export type ManualOfferAdvisorResult =
  | {
      readonly status: 'rejected';
      readonly decision: 'wait';
      readonly reasons: readonly ['OFFER_INPUT_REJECTED'];
      readonly issues: Extract<ReturnType<typeof normalizeManualOfferInput>, { status: 'rejected' }>['issues'];
      readonly metrics: null;
      readonly policyVersion: null;
    }
  | { readonly status: 'evaluated'; readonly result: OfferDecisionResult };

/**
 * Pure composition boundary. trustedPolicy must be loaded server-side; never pass
 * a policy from a browser, mobile client, or offer payload. This function cannot
 * authenticate approval metadata. evaluatedAt is injected; no clock or I/O is used.
 */
export function evaluateManualOffer(
  input: unknown,
  trustedPolicy: ApprovedOfferPolicy | null | undefined,
  evaluatedAt: string,
): ManualOfferAdvisorResult {
  const intake = normalizeManualOfferInput(input);
  if (intake.status === 'rejected') {
    return {
      status: 'rejected',
      decision: 'wait',
      reasons: ['OFFER_INPUT_REJECTED'],
      issues: intake.issues,
      metrics: null,
      policyVersion: null,
    };
  }
  return {
    status: 'evaluated',
    result: evaluateOffer(intake.observation, trustedPolicy, evaluatedAt),
  };
}