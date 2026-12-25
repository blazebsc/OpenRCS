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

## Binder API v1 (`IOpenRcsHost`, apiVersion 1)

Wire types are primitives/String/byte[]/Bundle only.

| Method | Scope | Notes |
|---|---|---|
| `getApiVersion(): Int` | READ | 1 |
| `getTransports(): String[]` | READ | `["SMS","MMS"]` only when host holds SMS role; else `[]` |
| `getBackendDetail(): String` | READ | Human-readable honest status (incl. RCS reason) |
| `sendText(subId, conversationId, to, body): String` | SEND | Returns message id immediately; outcome via listener |
| `sendMultimedia(subId, conversationId, to, text, bytes, mime, fileName): String` | SEND | bytes may be null (text-only MMS) |
| `registerListener` / `unregisterListener` | SEND | Inbound SMS/MMS + send-status events |
| `listConversations(): List<Bundle>` | READ | Keys: id, address, snippet, date_ms |
| `listMessages(threadId): List<Bundle>` | READ | Keys: id (`sms:`/`mms:` prefix), thread_id, date_ms, body, address, box, transport, sub_id |

Events (`IOpenRcsListener`): `onTextReceived`,
`onMultimediaReceived` (inbound MMS via provider observer),
`onSendStatus(messageId, status, transport, error, detail)`
with enum *names* as strings. Failures are reported, never
converted to fake success (device-proven: Skinny baseline SMS
failure surfaced as `FAILED` over Binder).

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

Kotlin/Flow wrapper is intentionally deferred until a Kotlin
front-end consumes Binder (Fossify fork RCS seam): the Binder
contract above is the stable part; wrapping it in `Flow` before
a consumer exists would be speculative. The intended Kotlin
shape then mirrors the spec sketch (`connect(context)`,
`sendText(recipient, text)`, `messages(id)` flows) over these
same calls.

## Security gates (see SECURITY.md)

1. Signature permissions: `BIND_HOST_SEND` (sends + listener),
   `BIND_HOST_READ` (history + metadata); legacy `BIND_HOST`
   grants both. Checked per method.
2. Consent: same-signed non-system callers need a per-package
   grant (host prefs / grant UI); system apps bypass.
   Fail-closed; denial surfaces as `onFailed` on the client.

## Compatibility policy

`getApiVersion()` gates breaking changes. v1 additions must be
additive (new AIDL methods only appended; Bundle keys additive).
In-process `sdk/api` follows semver per `sdk.md`.
