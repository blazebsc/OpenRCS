# MMS send feasibility spike (2026-12-24)

Question: can a default-SMS-role app send MMS on stock Samsung (S23,
Android 17) from a normal installed APK — no root, no priv-app, no
hand-rolled carrier HTTP?

## Verdict: GO — implemented and device-verified (send 2026-12-24; group MMS 2026-12-26)

## Verified facts

- **Public API exists.** `android.telephony.SmsManager` (checked in
  SDK 37 `android.jar` with javap) exposes
  `sendMultimediaMessage(Context, Uri contentUri, String locationUrl,
  Bundle configOverrides, PendingIntent sentIntent)` plus
  `downloadMultimediaMessage(...)` and `MMS_ERROR_*` result codes.
  This is not hidden API.
- **Production reference:** GrapheneOS Messaging (cloned at
  `d29e167e`) sends MMS via the AndroidX `MmsManager` wrapper
  (vendored AOSP 2015 code, `src/androidx/appcompat/mms/`) which calls
  exactly that `SmsManager` method per-subscription. Their app
  composes a raw PDU (`mmslib` `PduComposer`), writes it to a temp
  file Uri, caps it at `MmsConfig.getMaxMessageSize()`, and tracks
  completion via a sent `PendingIntent`.
- Two `contentUri` forms are used in the wild: a **Telephony.Mms
  provider Uri** (framework `MmsService` builds the PDU from
  Mms/Addr/Part rows) and a **raw-PDU file Uri** (GrapheneOS route).
  AOSP `MmsService`/`PduPersister` accepts both; Samsung's service
  accepting the provider form must be confirmed in the device test.
- **No extra privilege needed by the app.** The privileged work (bind
  MMS APN network, POST to the MMSC from carrier config) happens
  inside the system `MmsService`. The app needs the default SMS role
  (provider write) + `SEND_SMS` — both already held/declared here.
  No `INTERNET`, no `CONNECTIVITY_USE_RESTRICTED_NETWORKS`, no root.
- Provider constants verified in SDK 37 jar:
  `Telephony.Mms` (`CONTENT_URI`, `BaseMmsColumns.MESSAGE_BOX_OUTBOX/
  SENT`, `CONTENT_TYPE`, `MESSAGE_TYPE`, `SUBSCRIPTION_ID`,
  `THREAD_ID`), `Telephony.Mms.Part` (`CONTENT_URI`, `SEQ`,
  `CONTENT_TYPE`, `NAME`, `CHARSET`, `TEXT`, `_DATA`),
  `Telephony.Mms.Addr` (`ADDRESS`, `TYPE`, `CHARSET`; to-address
  TYPE=151 by AOSP convention — verify against a Samsung-written row
  during implementation testing), `Telephony.Threads.getOrCreateThreadId`,
  carrier config `KEY_MMS_MAX_MESSAGE_SIZE_INT`,
  `KEY_MMS_GROUP_MMS_ENABLED_BOOL`.

## Our current state

- SMS send exists with the right shape to mirror:
  `transport/sms/AndroidSmsSender` (per-sub `SmsManager`, pending-send
  map, sent/delivered receivers, provider write).
- MMS receive/display works via the platform (inbound download on
  WAP push; `MmsDeliverReceiver` refresh; provider reads in
  `ConversationStore`). Manifest already declares `SEND_SMS`,
  `RECEIVE_MMS`, `RECEIVE_WAP_PUSH`. No MMS composer or sender yet.

## Implementation plan (route A: provider rows)

1. `MmsComposer` (pure logic, JVM-testable): given recipients, text,
   attachments `(name, contentType, bytes)` → ordered Mms/Addr/Part
   `ContentValues` sets + SMIL part text. Enforce carrier max size
   (`KEY_MMS_MAX_MESSAGE_SIZE_INT`, fallback conservative cap).
2. Thin Android writer: `getOrCreateThreadId` → insert Mms row
   (`MESSAGE_BOX_OUTBOX`, `MESSAGE_TYPE`=128 send-req,
   `CONTENT_TYPE`=`application/vnd.wap.multipart.related`,
   `SUBSCRIPTION_ID`, date in seconds) → Addr rows (to=151,
   charset 106) → Part rows (seq 0 SMIL `application/smil`; text part
   `text/plain` charset 106; attachment parts with `_data` Uri, bytes
   written via `openOutputStream`).
3. `SmsManager.getSmsManagerForSubscriptionId(sub)
   .sendMultimediaMessage(ctx, mmsUri, null, new Bundle(), sentPI)` —
   direct public API, no AndroidX wrapper vendoring.
4. Sent receiver mirrors `AndroidSmsSender`: `RESULT_OK` → update row
   to `MESSAGE_BOX_SENT`; `MMS_ERROR_*` → `MessagingError`
   (retryable vs terminal split for `MMS_ERROR_RETRY` /
   `MMS_ERROR_UNABLE_CONNECT_MMS`).
5. Tests: JVM tests for composer (SMIL assembly, part ordering, size
   cap). Device test (explicit approval, main-phone rules): send a
   test MMS Spark→Skinny (user's own two SIMs), confirm receipt,
   provider status transitions, both-subscription directions.

## Risks / fallbacks

- Samsung `MmsService` rejecting provider-Uri sends → fallback is
  route B (GrapheneOS-style raw PDU file Uri), which needs a WAP PDU
  encoder; only build if route A fails on device.
- Samsung thread-id quirks (see Oct SMS fix in `ConversationStore`):
  reuse the canonical-thread path already proven for SMS.
- Group MMS: implemented 2026-12-25 (see resolution below);
  carrier group-MMS enablement still applies per subscription.

## On-device attempt 2026-12-24 (paused by maintainer)
With the SMS role temporarily switched to OpenRCS, a debug-hook send
(Skinny sub 1 → Spark number, 694-byte image + text) fired correctly —
recipient override and composer worked. Samsung's MmsProvider then
rejected the first part insert: log `insert: invalid request:
content://mms/part`. AOSP's `PduPersister` inserts parts at the
per-message Uri `content://mms/{msgId}/part`; `AndroidMmsSender` now
does the same and deletes the partial MMS row on failure. The partial
row was not visible on re-query. Role was restored to Google Messages
and the live retry paused pending a maintainer decision on base-app
strategy (fork UI vs. current reference app). Route A remains
unproven on Samsung until that retry.

### Attempts 2–3 (same session): still MMS_ERROR_IO_ERROR
Attempt 2 added the From address row (`insert-address-token`, type
137 — present in Samsung-written rows, absent in ours) and attempt 3
added `v=18` (MMS 1.2, the value AOSP's persister always writes;
ours loaded as 0). Both still failed with result code 5
(`MMS_ERROR_IO_ERROR`) in ~110 ms. Static trace of Samsung's
`MmsService.apk` (pulled from device): `sendMessage` →
`persistPendingMmsIfRequired` (default-SMS callers re-persist via
`readPduFromContentUri`) → on failure `sendMessageWithoutUpgrade` →
`SendRequest.prepareForHttpRequest` → `PduPersister.load(providerUri)`
+ `PduComposer.make()`; any null there becomes IO_ERROR before
network. Remaining hypotheses: another row detail Samsung's load
rejects (e.g. SMIL seq must be -1 per AOSP `persistPart`, message
class), or the raw-PDU file Uri route (GrapheneOS/Messages pattern)
is the reliable path on Samsung. Live retries paused; role restored
to Google Messages after each attempt.

### Resolution (attempt with persister-faithful headers): SEND VERIFIED
Adding the remaining fields AOSP `PduPersister` always writes —
`tr_id` (Transaction-ID; the composer aborts without it),
`ct_cls="personal"`, and SMIL seq=-1 — on top of the earlier
per-message part Uri, From token, `v=18`, and named SMIL part, the
same Spark→Skinny send returned `RESULT_OK` (-1) after ~2.4 s (real
MMSC round-trip) and the row landed in the sent box
(`content://mms/sent`, thread created by the sender). The bundled
fields can't be isolated from one test, but Transaction-ID is the
only composer-mandatory one. Inbox delivery to the second SIM on
the same device was not observed within ~3 minutes (WAP push was
received; download is async/carrier-paced) — sent-box confirmation
is the verified milestone. Baseline established the same day:
Google Messages MMS Spark→Skinny works, Google Messages SMS
Skinny→Spark fails (carrier-side, unrelated to this code path).

### Group MMS implemented + device-verified send (2026-12-25)
Multi-recipient support across the stack: `Message.recipients`
(additive model field), `MmsClient.sendMultimedia(..., List<String>
recipients, ...)` (deduped, sender = first recipient),
`AndroidMmsSender` writes one Addr(151) row per recipient and
creates the thread via `getOrCreateThreadId(Set)` for groups,
Binder `sendMultimediaGroup` (append-only AIDL) with Java/Flow
clients. JVM tests: recipient extraction 3/3, client group 3/3.
Device (wireless ADB, root): Spark sub7 → [Skinny, Spark-self]
with test image returned `result=-1` in ~1.8 s; sent row 8796
landed in new group thread 646 with Addr rows 2×151 + 1×137
(provider-verified). Same-device loop delivery not observed
within minutes (consistent with all prior same-device MMS
attempts); send-side is proven, loop delivery is not claimed.

## Explicitly not doing

Hand-rolled MMSC HTTP/APN handling (the system service's job),
vendoring the AndroidX wrapper (direct API call is three lines),
raw-PDU encoding unless route A fails on the S23.
