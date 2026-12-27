# SDK design

Two consumption shapes share one core (`sdk/api` models +
listeners, transports behind them):

1. **Embedded module** — app links `:sdk:api` (+ a transport)
   in-process. The app holds the SMS role itself. Best for
   front-ends that *are* the default SMS app (Fossify fork).
2. **Binder client** — app links `:sdk:binder` and talks to the
   host process (`HostService`). Best for ROM shape and for
   front-ends that must not hold the SMS role. This doc covers
   the Binder surface; see `sdk.md` for the in-process guide.

## Binder API v3 (`IOpenRcsHost`, apiVersion 3)

History: v1 (text/MMS/listeners/history) → v2 appended
`sendMultimediaGroup` → v3 appended `sendTextGroup`.

Wire types are primitives/String/byte[]/Bundle only.

| Method | Scope | Notes |
|---|---|---|
| `getApiVersion(): Int` | READ | 3 (host returns 2 or 3; clients should treat <3 as no group SMS) |
| `getTransports(): String[]` | READ | `["SMS","MMS"]` only when host holds SMS role; else `[]` |
| `getBackendDetail(): String` | READ | Human-readable honest status (incl. RCS reason) |
| `sendText(subId, conversationId, to, body): String` | SEND | Returns message id immediately; outcome via listener |
| `sendTextGroup(subId, conversationId, recipients[], body): List<String>` | SEND | API v3. SMS fan-out: one send per recipient, distinct ids, per-recipient status events (device-proven 2026-12-26). Shared-thread group conversations belong on MMS group (below) |
| `sendMultimedia(subId, conversationId, to, text, bytes, mime, fileName): String` | SEND | bytes may be null (text-only MMS) |
| `sendMultimediaGroup(subId, conversationId, recipients[], ...): String` | SEND | API v2. One group-thread MMS (Addr row per recipient) |
| `registerListener` / `unregisterListener` | SEND | Inbound SMS/MMS + send-status events |
| `listConversations(): List<Bundle>` | READ | Keys: id, address, snippet, date_ms |
| `listMessages(threadId): List<Bundle>` | READ | Keys: id (`sms:`/`mms:` prefix), thread_id, date_ms, body, address, box, transport, sub_id |

Events (`IOpenRcsListener`): `onTextReceived`,
`onMultimediaReceived` (inbound MMS via provider observer),
`onSendStatus(messageId, status, transport, error, detail)`
with enum *names* as strings. Failures are reported, never
converted to fake success (device-proven: Skinny baseline SMS
failure surfaced as `FAILED` over Binder). SMS delivery
receipts dispatch a follow-up `DELIVERED` status when the
carrier returns a report (wired transport→client→Binder and
unit-tested; not observed within 60 s on a same-device
Spark→Skinny test — carrier-dependent, not claimed there).

## Client usage (Java today)

```java
HostMessagingClient client = new HostMessagingClient(context, listener);
client.connect(new HostMessagingClient.ConnectCallback() {
    public void onConnected(HostMessagingClient c) {
        String[] transports = c.getTransports();
        List<Bundle> conversations = c.listConversations();
        String id = c.sendText(-1, "", "+64210000000", "Hello!");
        // outcome arrives in listener.onSendStatus(id, ...)
    }
    public void onFailed(String reason) { /* denied / host missing */ }
});
```

Kotlin/Flow wrapper (`HostMessagingFlowClient`, coroutines):
thin facade over the Java client — `suspend fun connect()`
(throws `SecurityException` on denial), `val events: Flow<HostEvent>`
(inbound + send-status), suspend `sendText`/`sendTextGroup`/
`sendMultimedia`/`sendMultimediaGroup`/`listConversations`/
`listMessages`/`transports` returning typed
`ConversationSummary`/`MessageSummary` instead of Bundles.
Device-exercised 2026-12-25 via the sample's
`FlowSampleActivity`: connect + `listConversations` (23) +
`listMessages` (16) over the Flow client, and the events
flow delivered both a send-status event (`status=SENT`)
and an inbound-SMS event (`event text from=+6427…`) from a
real same-device Spark→Skinny SMS. History queries are
snapshots (suspend calls), not live flows; live updates
arrive via `events`. The Java client remains equally
proven (Java sample, device-verified).

## Security gates (see SECURITY.md)

1. Signature permissions: `BIND_HOST_SEND` (sends + listener),
   `BIND_HOST_READ` (history + metadata); legacy `BIND_HOST`
   grants both. Checked per method.
2. Consent: same-signed non-system callers need a per-package
   grant (host prefs / grant UI); system apps bypass.
   Fail-closed; denial surfaces as `onFailed` on the client.

## Compatibility policy

`getApiVersion()` gates feature additions: v2 appended
`sendMultimediaGroup`, v3 appended `sendTextGroup`. New AIDL
methods MUST be appended at the end of the interface —
transaction codes follow declaration order; inserting
mid-interface shifts codes and breaks older clients (caught on
device 2026-12-25 for v2, fixed by appending + version bump).
Bundle keys additive only. In-process `sdk/api` follows semver
per `sdk.md`.
