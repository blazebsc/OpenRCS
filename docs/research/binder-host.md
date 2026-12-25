# Binder host v1 (2026-12-25)

Question: can a separate app (sample) drive the host's SMS/MMS
transport over Binder, with correlated status callbacks, without
the default-SMS role being switched for the test?

## Verdict: GO — IPC proven on device; transport failure reported honestly

Modules:
- `:sdk:binder` (android-library): `IOpenRcsHost` /
  `IOpenRcsListener` AIDL (primitives + String + byte[] only;
  no model types on the wire), `HostMessagingClient` (Java
  client: bind, register listener, sendText/sendMultimedia,
  transports/backend detail).
- Host app: `HostService` (permission
  `org.openrcs.messenger.BIND_HOST`, `signature`; manifest gate +
  per-call `enforceCallingPermission` via a same-uid bypass for
  own-process callers). Delegates to the existing in-process
  `SmsClient`/`MmsClient` (`send(subId, callerBuiltMessage)`
  added so the host can return the message id synchronously);
  inbound SMS rebroadcast via a registered `SmsListener`
  forwarder; send status dispatched by the clients themselves.
- Sample app rewired to the Binder client; debug builds accept
  `--es debug_to/--es debug_body/--ei debug_sub` to send once.

## Device evidence (SM-S911B, host NOT default SMS)
- sample connect: `api=1 transports=[]`, detail "Default SMS
  role not held." — honest gating, chrome-free.
- debug send to the user's Spark SIM (sub 1 selected): host
  returned id `f416d85f-…`; logcat shows `AndroidSmsSender`
  dispatch (sub=1, well-formed), sent PendingIntent result=0,
  binder status callback `FAILED/TRANSPORT_FAILURE
  detail="sent result=0"` with the same id. This matches the
  known baseline (Skinny→Spark SMS also fails from Google
  Messages; carrier-side, see compatibility.md). IPC is proven;
  delivery is not claimed.

## Security status (v1, honest)
- Gate: signature permission — only same-certificate callers
  (debug builds share the debug key; ROM priv-apps would be
  platform-signed). Denial path **device-tested 2026-12-25**:
  sample re-signed with a throwaway key (scratch dir, deleted)
  → ActivityManager `Permission Denial … requires
  org.openrcs.messenger.BIND_HOST`; client now catches the
  bind `SecurityException` and reports `onFailed("bind
  denied: …")` instead of crashing (verified, 0 crashes);
  debug-signed sample reconnects fine.
- Consent allowlist **device-tested 2026-12-25**: gate 2 in
  `HostService.checkCaller()` — signature permission AND
  (system app OR per-package grant in `binder-consent`
  prefs). Default-deny verified (sample rejected with its
  package named); seeded grant verified (`connected`).
  Client maps denial to `onFailed("host denied access: …")`.
- History queries **device-tested 2026-12-25**:
  `listConversations()` (via Samsung-hardened
  `ConversationStore`) and `listMessages(threadId)`
  (direct SMS+MMS provider queries, ids prefixed
  `sms:`/`mms:`, transport tagged, MMS text from first
  `text/plain` part, bounded 4096 chars). Sample logged
  `conversations=22 thread=624 messages=16` with the host
  NOT holding the SMS role (retained READ_SMS grant);
  bodies never logged. Failures degrade to empty lists.
- Inbound MMS surfacing **implemented, live dispatch pending**:
  `HostService` registers a provider `ContentObserver`, seeds
  `lastInboxMmsId` at create (device log: `lastInboxMms=8741`),
  and on change dispatches new inbox rows (box=1 only, sender
  from Addr type 137, text part bounded) via new
  `onMultimediaReceived`. Synthetic root-shell inserts are
  silently ignored by Samsung's provider (verified). Live
  attempt 2026-12-25: sample bound (seed 8779), temporary
  role switch, host MMS Spark→Skinny sent OK (`result=-1`,
  2.2 s, WAP push received), but **no inbox row appeared
  within ~5 min** on the same device — carrier-paced
  delivery (or same-device loop suppression) not observed,
  so dispatch could not trigger. Role restored after.
  Also noted: temp root had reverted (shell uid 2000), so
  the non-exported ThreadActivity needed a temporary
  exported=true manifest flip for the debug launch
  (reverted immediately after). Do not claim dispatch yet.
- Scoped permissions **device-tested 2026-12-25**:
  `BIND_HOST_SEND` (sends + listener) vs `BIND_HOST_READ`
  (history + metadata), legacy `BIND_HOST` grants both.
  Send-only sample: connected, READ denied. Read-only
  sample: registration denied → `onFailed`. Full-scope
  sample: all green. Service manifest permission removed;
  per-method enforcement is the gate.
- Grant UI in host `MainActivity`: lists consented packages,
  grant/revoke by name typing (same prefs). Tap flow verified
  2026-12-25 on unlocked device: Revoke → `consented=[]` +
  list `(none)`; Grant → `consented=[org.openrcs.sample]`,
  sample reconnects.
- NOT yet: live event streams for history changes (clients
  poll or use provider observers).
- No message bodies/numbers logged by the new code beyond the
  pre-existing transport logs (address length only).

## Next hardening (in order)
1. Prove inbound-MMS dispatch on an unlocked device (send a
   real MMS to the bound client).
2. Kotlin/Flow client wrapper if/when a Kotlin consumer needs it
   (Fossify fork is that consumer; see fossify-adapter.md).
