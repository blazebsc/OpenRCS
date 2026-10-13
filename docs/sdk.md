# OpenRCS SDK developer guide (v0.1.0)

Java 8 API, no Kotlin dependency. Semantic versioning applies from 0.1.0;
breaking changes bump the minor version until 1.0.

## Add it (local composite build; Maven publication is Milestone F-follow-up)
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
