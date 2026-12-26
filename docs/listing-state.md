# Listing approval and remote reconciliation

Only future, separately approved integration may post. Offline M1 produces local drafts and export previews. Distinguish remote observation from authorization.

| State | Meaning and permitted transition |
| --- | --- |
| Draft | Editable content. Queue for Pending approval when a site, currency, quantity, assets and validation context exist. |
| Pending approval | Show the frozen payload, account and site, prices, quantities, photo digests and exact intended action. Explicit approval creates a revision-bound ApprovalEvent and attempt ID. |
| Syncing | An approved attempt is in flight. Persist the intent and stable retry identity before network transmission. Do not start a second concurrent send. |
| Active | Remote success verified by response or reconciliation with one matching merchant, site and listing. Save the external listing reference and observation time. |
| Error | Definite rejection or evidence that no mutation occurred. Display cause. Allow only a provider-safe repeat of the previous immutable request or a new reviewed revision. |
| Unknown outcome | Timeout, disconnect or ambiguous response after a potential mutation. Freeze sends and reconcile by stable identity, known listing reference and matching server evidence. Escalate if zero or multiple results are ambiguous. |
| Needs delist | Requested retirement or stale active listing after a relevant local change. Require independent delist approval and reconcile any ambiguous result. |

Use SHA-256 over UTF-8 RFC 8785 canonical JSON for the fully resolved payload, including action, intended account, site, image digests and revision. Attempt ID is independently generated and stable for identical authorized retries. Use provider-supported idempotency only after verification. No automatic retry after ambiguous mutation. Read-only polling may continue with backoff and visible status. An edit clears existing approval and returns the new revision to draft. An already sent revision retains its evidence and requires reconciliation independently. Missing stock or expired authorization blocks the dispatch, even if other fields match.

Import a portable listing as a local draft with cleared remote and attempt identifiers. Imported metadata never authorizes posting, activation, dispatch or delisting. Device restore is a new approval context.

M3 begins with verifying access to current eBay Listing and Media GraphQL APIs and official OAuth capabilities. Do not assume secretless native PKCE. If compliant OAuth needs a service, present the Vendor choice separately. No embedded shared client secret. Use explicit VALIDATE mode where available, sandbox-only mutation tests, and a separate approval before proposing any live path. Exact remote identifiers, retry semantics, supported modes and account eligibility remain open.

## Manual publication in the MVP

Seller Hub draft export is the only publication handoff. The seller uploads, reviews and publishes in Seller Hub. An export alone leaves a listing locally in Draft. SellReady has no evidence of a remote listing unless the seller records a separate observation. An exported draft never grants app publishing authority.
