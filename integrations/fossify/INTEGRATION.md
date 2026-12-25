# Fossify integration guide (fork-first-party plan)

Status: decided 2026-12-24, not yet built as product. The
first-party OpenRCS app will be a **fork of Fossify Messages**
(Kotlin, GPL-3.0 — same licence as this project) keeping
Fossify's native SMS/MMS untouched and adding RCS only.

## Why Fossify (vs scratch / GrapheneOS / QUIK)
- Scratch app stays diagnostic/SDK sample (probe lives there).
- GrapheneOS Messaging: huge, mid-rewrite (Java→Compose),
  minSdk 36, heavy build (JDK17 toolchain + submodules just to
  build vanilla — verified 2026-12-24).
- QUIK: older Groovy/Realm stack, low velocity (adapter exists
  separately, see `../quik/INTEGRATION.md`).
- Fossify: Kotlin, comparatively small, slow upstream (cheap
  patch tracking), stock toolchain, F-Droid/de-Googled friendly.

## Seam (inspected in fossifymessages @4748b160 clone)
`org.fossify.messages.messaging.Messaging.kt`:
`Context.sendMessageCompat(text, addresses, subId, attachments,
messageId)` — single funnel deciding MMS vs SMS:
- `isMms = attachments.isNotEmpty() || isLongMmsMessage(...) ||
  (addresses.size > 1 && settings.group)` → `MessagingUtils.sendMmsMessage`
  (klinker `Transaction`, marked `@Deprecated("TODO: Move/rewrite
  MMS code into the app")` upstream).
- else → `messagingUtils.sendSmsMessage(...)` →
  `messaging/SmsSender.kt` (SmsManager, queue thread, provider
  row inserted by caller pipeline first).

## Planned RCS addition (when a transport exists)
Branch inside `sendMessageCompat` before the SMS/MMS decision:
capability-check (SDK) → if RCS confirmed and conditions fit
(single recipient or group-RCS supported, attachment policy),
route to RCS transport; else fall through to existing paths
unchanged. Keep patches seam-shaped and minimal for upstream
syncing. Do NOT replace Fossify's SMS/MMS senders with ours —
an embed spike proved that works mechanically
(`research/fossify-adapter.md`, throwaway branch in the
`fossify-openrcs` clone) but swapping working code buys nothing
for the fork; our transport ships in the scratch-host/Binder
shapes instead.

## Consuming our SDK from the fork later
- Embedded (in-process): `:sdk:api` + transports as AARs, or
  Binder client (`:sdk:binder`, Kotlin Flow wrapper) if the
  fork should not hold the SMS role itself (ROM headless-host
  shape). See `docs/SDK_DESIGN.md`, `docs/SECURITY.md`.

## Do not
Push fork changes upstream or publish a fork without the
maintainer's explicit approval (same rule as QUIK).
