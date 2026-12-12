# Trip Outcome Linkage

## Purpose

Connect a manually recorded ride outcome to the notification offer that originally produced the live recommendation. This creates a traceable path for later calibration without treating an offer notification as proof that a ride was accepted or completed.

## Current behavior

- The live decision panel displays the notification event's stable local ID.
- The driver can manually copy that ID into the optional source-offer field in the ride journal after the trip.
- The journal persists the ID alongside the manually entered outcome in the existing encrypted Driver Operations file.
- Older records remain valid: format v1 records decode with a null source offer ID; new writes use format v2.
- Linkage is optional. Existing workflows and records without IDs remain supported.

## Safety and evidence boundaries

- A matching ID is a user-entered association, not independent proof of acceptance, completion, route, or payout.
- No offer data or ride outcomes are sent to a server, LLM, Groq, or Gemini.
- No background matching, automatic ride action, or automatic calibration correction is introduced.
- Never infer zone, pickup coordinates, route geometry, or demand from the offer ID.
- The driver remains responsible for confirming the actual result and costs.

## Follow-on work

A later phase can use linked records to compare the exact recommendation snapshot with the confirmed outcome. That requires persisting the decision snapshot (not just its offer ID) and adding explicit duplicate-link handling. Zone intelligence remains blocked until reliable, consented location/zone observations exist.
