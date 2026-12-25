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
- Inbound MMS surfacing **device-proven 2026-12-25**:
  `HostService` registers a provider `ContentObserver`, seeds
  `lastInboxMmsId` at create, and on change dispatches new
  inbox rows (box=1 only, sender from Addr type 137, text
  part bounded) via `onMultimediaReceived`. Evidence: rows
  8790/8791/8792 arrived while the sample was bound and were
  dispatched host→binder→sample (`inbound mms id=mms:8790…`
  in both processes' logcat). Two caveats found live:
  (1) visibility expansion (host gaining SMS role) replays
  unseen backlog — fixed with a 180 s recency guard (stale
  rows 8776-era suppressed, cursor still advances);
  (2) our own same-device test MMS (Spark→Skinny, send OK
  `result=-1` three times) never produced an inbox row
  within ~10 min — carrier same-device loop delivery not
  observed, so fresh-arrival proof came from the user's own
  Messages MMS arrivals instead. Synthetic root-shell
  inserts are silently ignored by Samsung's provider.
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
- Inbound SMS dispatch **device-proven 2026-12-25**: host
  (temporary default) sent Spark→Skinny SMS (`result=-1`);
  delivery persisted by `SmsDeliverReceiver` and the bound
  sample received `onTextReceived` over Binder (UI:
  `inbound sms from=+6427XXXXXXX body=OpenRCS SMS test`).
  Same-device SMS loop works, unlike MMS loop above.
- NOT yet: live event streams for history changes (clients
  poll or use provider observers).
- No message bodies/numbers logged by the new code beyond the
  pre-existing transport logs (address length only).

## Next hardening (in order)
1. Kotlin/Flow wrapper: DONE + device-exercised (sample
   `FlowSampleActivity`, 2026-12-25).
