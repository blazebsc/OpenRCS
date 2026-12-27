# OpenRCS SDK developer guide (v0.2.0)

In-process core is a Java 8 API (no Kotlin dependency); the Binder client
adds an optional Kotlin/Flow facade. Semantic versioning applies;
breaking changes bump the minor version until 1.0.

Two ways in: **embed** `:sdk:api` + a transport in your app (below), or
**bind the host** with `:sdk:binder` (separate process, no SMS role in
your app — see the Binder section at the end and `SDK_DESIGN.md`).

## Add it (local composite build; Maven publication still to come)
```groovy
// settings.gradle
includeBuild('../OpenRCS') {
    dependencySubstitution {
        substitute(module('org.openrcs:sdk-api')).using(project(':sdk:api'))
    }
}
// module build.gradle
implementation 'org.openrcs:sdk-api'
```

## SMS in 20 lines
```java
SmsClient client = new SmsClient(new AndroidSmsSender(context)); // transport:sms
client.addListener(new SmsListener() {
    public void onTextReceived(ReceivedText t) { show(t.sender(), t.body()); }
    public void onSendStatus(String id, MessageStatus s, MessagingResult<Message> r) {
        if (r instanceof MessagingResult.Failure) { showError(((MessagingResult.Failure<Message>) r).detail()); }
    }
});
// from your SMS_DELIVER receiver:
ReceivedText text = AndroidSmsSender.onInboundIntent(intent);
if (text != null) client.dispatchReceived(text);
// send (needs default-SMS role + SEND_SMS):
client.sendText(SubscriptionManager.getDefaultSmsSubscriptionId(), threadId, address, body);
```

## MMS and groups (in-process)
```java
MmsClient mms = new MmsClient(new AndroidMmsSender(context)); // transport:sms AAR
mms.sendMultimedia(subId, conversationId, to, text, attachment);      // single recipient
mms.sendMultimedia(subId, conversationId, List.of(a, b), text, attach); // group thread
client.sendTextGroup(subId, conversationId, List.of(a, b), body);      // SMS fan-out
```
Group MMS is one shared-thread provider message (Addr row per recipient);
group SMS has no group primitive so it fans out one SMS per recipient with
distinct ids and per-recipient status events.

## Binder client (host process)
Where the host holds the SMS role and your app is a front-end, use
`:sdk:binder` (AAR). Same model types, typed results, coroutines/Flow:

```kotlin
val messaging = HostMessagingFlowClient(context)
messaging.connect()                       // throws SecurityException on denial
messaging.events.collect { event -> /* TextReceived, MultimediaReceived, SendStatus */ }
val id = messaging.sendText(subId, "", "+64210000000", "Hello!")
val convs = messaging.listConversations() // ConversationSummary
```

The host gates calls with signature permissions (`BIND_HOST_SEND` /
`BIND_HOST_READ`, legacy `BIND_HOST`) plus a per-package consent grant.
API reference (API v3), scopes and compatibility rules: `docs/SDK_DESIGN.md`.

## RCS
```java
RcsClient rcs = new DirectRcsClient(akaAvailable, driver, 3); // transport:rcs-direct
rcs.addListener(...); rcs.connect(); // IDLE -> PROVISIONING -> REGISTERING -> REGISTERED
rcs.capabilities(address); // unknown() until the backend confirms — never assumed
rcs.send(message);         // NOT_REGISTERED / UNSUPPORTED failures are honest, not exceptions
```
Every `MessagingResult.Success` names its `Transport`. Switch on
`MessagingError`, not on message strings.

## ProGuard/R8 (host app)
The SDK uses no reflection. Keep the public surface:
```proguard
-keep public class org.openrcs.sdk.** { public *; }
-keep public class org.openrcs.model.** { public *; }
-keep public class org.openrcs.engine.** { public *; }
```

## Migration notes
0.1.0 is the first cut; expect `RcsClient` additions (group chat, file
transfer) as minor bumps. `Message`/`ContactCapabilities` field additions
will be additive-only before 1.0.
