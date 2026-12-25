# Fossify embed spike (prototype, 2026-12-24)

Prototype question (throwaway branch `openrcs-integration` in the
`fossify-openrcs` clone): can our transport/SDK modules embed into
Fossify Messages at its existing seam, compile-clean, with minimal
patches? Verdict: **yes for SMS; MMS seam identified, not yet wired.**

## Seam and adapter

Fossify's seam is `org.fossify.messages.messaging.SmsSender.sendMessage(
subId, destination, body, serviceCenter, requireDeliveryReport,
messageUri)`: called from a queue thread, its interface includes
the contract "we already inserted the provider row (messageUri);
throw SmsException on failure." Our `AndroidSmsSender` is the deep
module behind the small `SmsClient.Sender` interface (partitioning,
pending-intent plumbing, future completion inside). The adapter is
`OpenRcsBridge`: registers our sender's sent/delivered receivers,
builds a model `Message`, blocks on the future (queue thread),
translates failure back to `SmsException`. Constructor flag
`writeSentToProvider=false` (added to our transport for embedders)
prevents duplicate provider rows; `SmsSender` marks Fossify's row
SENT (type=2) on success. Deletion test: removing the transport
module puts partitioning/intent/provider logic back in every
embedder — it earns its keep.

## What changed in the fork (3 app files + build wiring)

- `settings.gradle.kts`: include `:openrcs-model`, `:openrcs-engine`,
  `:openrcs-sdk-api`, `:openrcs-transport-sms` (projectDirs under
  `openrcs/` — verbatim copies of our modules, paths remapped).
- `app/build.gradle.kts`: `implementation(project(":openrcs-transport-sms"))`.
- New `messaging/OpenRcsBridge.kt`; `SmsSender.kt` delegates after
  its existing destination validation, before its own divide/send.

Build: `JAVA_HOME=<jdk17> ANDROID_HOME=... ANDROID_SDK=... ./gradlew
:app:assembleDebug` → **BUILD SUCCESSFUL** (foss + gplay debug APKs).
Fork APK installed on the S23 and launches (role-picker dialog;
no role change made by us). Pristine clone untouched.

## Known gaps in the spike (by design — prototype)

- `serviceCenter` ignored (our sender always passes null, like
  most apps); delivery-report intents from our sender are
  registered but not propagated to Fossify's row/DB status.
- Fossify's Room status sync reconciles via the type=SENT provider
  update; its own SendStatusReceiver path is bypassed for SMS
  sent through the bridge.
- Packaging debt: our modules are plain `java-library` with a
  `compileOnly` android.jar path hack. Production embed shape is
  proper android-library AAR modules.

## MMS: decided NOT to wire ours into the fork (2026-12-24)

Maintainer correction: Fossify's existing MMS (klinker
`Transaction` in `MessagingUtils.sendMmsMessage`, deprecated
upstream but working) stays. Replacing working SMS/MMS in the
fork with our transport buys nothing — the fork's missing piece
is RCS only. Product-fork plan: Fossify native SMS/MMS untouched;
add RCS routing at `Messaging.sendMessageCompat` (capability
check → RCS transport when available, else existing SMS/MMS
fallbacks) when the RCS transport exists. Our device-verified
SMS/MMS transport lives in the scratch host / Binder shapes,
where no Fossify sits underneath. The SMS bridge on this branch
remains as captured prototype evidence that embedding works,
not as the product fork's send path.
