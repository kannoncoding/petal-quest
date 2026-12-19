# Parent check-in push worker — prepared, not deployed

Development-only server function for generic parent check-in messages. It never receives or sends notes, symptoms, pain scores, period dates or encryption keys. Firebase delivery is a notification transport; the authorized Parent app is the source for current family information.

Uses the official Google authentication library, pinned to verified npm version 10.3.0, to obtain short-lived FCM OAuth access tokens. The development Supabase and Firebase project IDs are pinned. A production deployment requires a separately reviewed configuration.

## Server configuration required

1. Deploy the reviewed health/alert migrations to development. Owner has applied the today-only policy and expiry repair. Approved text: High pain levels today - please check in. The initial default was disabled.
2. Deploy this function as `parent-checkin-push`. Disable Supabase's legacy JWT gateway verification **for this function only**; the function independently requires the `x-petal-worker-key` secret on every invocation. Never put that secret in an Android app.
3. Add Edge Function secrets `PETAL_CHECKIN_WORKER_SECRET` (a random secret of at least 32 characters) and `PETAL_FCM_SERVICE_ACCOUNT_JSON` (the service-account JSON for Firebase **petal-quest-dev**, with permission to send FCM messages). Enter them only in the server secret manager; do not paste keys into chat or source control. `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` are supplied by Supabase's server environment.
4. Use an authenticated server scheduler to POST to the deployed endpoint, sending `x-petal-worker-key` from a protected secret store. No request payload is needed. Scheduling, secret provisioning and actual delivery are owner console steps, currently unperformed. Do not schedule paid services or change the project's plan.
5. The Parent app must register its own FCM token through the existing authorized device-registration RPC and have notification permission. A pending alert with no registered destination is not proof of delivery.

Ordinary clients cannot invoke the queue claim/complete RPCs: their grants are service-role only. The database rechecks current family/installation/parent membership at lease time. The v7 forward repair also rechecks every precise device binding immediately before its send, and the Parent receiver requests a fresh own-recipient display permission before showing the explicit check-in text.

Messages are data-only. The v7 Parent app requires the intended recipient, family, teen, installation and binding metadata, refreshes its token when needed, checks current active parent membership and calls the own-recipient display authorization RPC before showing the fixed text. Logged-out, revoked, switched-family, rotated-generation and old metadata-free messages fail closed. A network failure suppresses display. Token registration and notification permission require Parent-app setup.

Retries may send the same message again after uncertain transport outcomes. The stable FCM tag/collapse key replaces matching outstanding notifications where supported; exactly-once phone display is not promised. Queue completion means destinations were accepted by FCM, permanently unregistered, or the delivery expired before sending. Claimed local_date determines the next Costa Rica midnight; both FCM TTL and the receiver enforce expiry. A batch containing only unregistered destinations produced no accepted send. Completion does not prove phone display or human receipt. Exported files and cloud/provider backup retention are outside remote deletion of current records.

No deployment, scheduler run or live FCM acceptance is claimed for this source. See [FCM HTTP v1](https://firebase.google.com/docs/cloud-messaging/send/v1-api) and [Supabase server secrets](https://supabase.com/docs/guides/functions/secrets).

Full owner instructions: docs/phase7/Push-Setup.md. Prepared schedule: supabase/phase7-schedule-parent-checkins.sql. Worker deployment, secrets, schedule and live receipt remain pending.

## v7 authorization repair: existing development installation

1. Review and apply only `supabase/phase12-health-notification-authorization-fix.sql` in the existing Dev SQL Editor. All four receipt booleans must be true. It adds two authorization RPCs and a revoked private helper; existing claim/complete contracts and RLS remain unchanged. Do not rerun an initial setup, reset, policy or scheduler script.
2. Install the matching v7 Parent APK in place. Until the next step, older worker envelopes lack binding metadata and are intentionally suppressed.
3. In the existing **parent-checkin-push** Edge Function editor, replace its code with this folder's `index.ts`, then deploy that existing function. Keep the existing Dev secrets, scheduler and gateway settings. No new secret values are needed. This is separate from **swift-worker**, which transports ordinary family notices.
4. Confirm registration for the current family, then use an authorized fresh today-only high-pain event to check delivery. The repair does not manufacture an event or bypass daily deduplication. Revocation/family-change/old-envelope behavior has synthetic coverage; real device and deployment verification remains a separate owner check.

The service-only `authorize_high_pain_push` returns binding handles first and a fresh token only for a precise current destination/lease immediately before send. FCM contains no token, journal text or score: only the fixed approved check-in text, date, expiry and routing/binding UUIDs. The authenticated `authorize_parent_checkin_display` returns a boolean for the caller's own delivery and current binding, including after successful lease completion.
