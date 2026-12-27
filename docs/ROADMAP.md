# Roadmap (back to the original goal, 2026-12-24)

Original goal: an open-source messaging platform — privileged Host
(default SMS app + RCS/IMS), reusable SDK for other messengers, and a
reference app — so Fossify/QUIK/de-Googled ROMs get SMS/MMS/RCS
without Google Messages or Play Services as a hard dependency.

## Done / verified on device (SM-S911B, Spark+Skinny)
- SMS send/receive via host + SDK (Oct, re-verified builds since).
- MMS send verified 2026-12-24 (provider rows + public
  `SmsManager.sendMultimediaMessage`; see `research/mms-send.md`).
- MMS receive/display via platform provider; inbound-MMS Binder
  dispatch device-proven 2026-12-25 (fresh rows dispatched to
  bound client; 180 s recency guard).
- Binder host complete-enough v1: scoped permissions, consent
  allowlist + grant UI, history queries — all device-tested.
- Kotlin/Flow client wrapper compile-verified (device exercise
  pending a Kotlin consumer).
- AAR packaging: `transport:sms` + `sdk:binder` android-libraries.
- GPL-3.0-only licence, research docs (feasibility, REA, compat).

## Deployment requirement (clarified by maintainer, 2026-12-24)
End users must **not** need to download a separate "OpenRCS app" for
QUIK/Fossify-class messengers to gain SMS/MMS (and later RCS). On a
custom ROM the Host ships as a preinstalled priv-app system
component; the user only ever sees their messenger. (On stock
non-ROM Android the Host APK must still be installed and hold the
SMS role — document that honestly, don't pretend otherwise.)

Two shapes, one transport/SDK core:
1. **Headless Host** (system app, holds the default-SMS role, no
   chat UI) + third-party messenger UI over the Binder SDK. The
   Host resolves the one-default-SMS-app constraint by being the
   role holder; front-ends are clients.
2. **Embedded module**: QUIK/Fossify (or a fork of them) add our
   transport/SDK as a library module (AAR) and call it in-process
   at their existing send/receive seams; their app holds the SMS
   role itself — single APK, no separate download even on stock
   Android. Preferred embed form over fork-and-carry: upstream
   stays in control, integration is an adapter at their seam
   (QUIK adapter exists; Fossify adapter is the spike). GPL-3.0
   aligns: Fossify Messages and QUIK are GPLv3.

First-party app decision (2026-12-24): **fork Fossify Messages**
(rebranded) rather than growing the scratch demo app. Fossify is
Kotlin, GPLv3, comparatively small with a slow-moving upstream
(easy to track), builds with a stock toolchain, and is
F-Droid/de-Googled friendly. GrapheneOS Messaging rejected as
base (huge, mid-rewrite Java→Compose, minSdk 36); QUIK rejected
(older Groovy/Realm stack, low velocity). The scratch app stays
as diagnostic/SDK sample (the capability probe lives there).
Product fork keeps Fossify's native SMS/MMS untouched and adds
only RCS at its seams (`sendMessageCompat` routing) once the RCS
transport exists; our SMS/MMS transport lives in the scratch
host / Binder shapes. (Embed spike proved third-party embedding
works — `research/fossify-adapter.md` — but swapping working
SMS/MMS in the fork is not the plan.) Keep fork patches minimal
and seam-shaped for upstream syncing.

Sequencing: module packaging first (transport/SDK already exist
as modules; delivers SMS/MMS value on stock today), Binder host
second — wrapping the same core for the ROM/privileged shape,
which RCS via `SipDelegateManager` will require regardless.

The Binder contract is shared by both shapes (direct in-process
calls behind the same interfaces when embedded).

## Binder host v1: DONE (2026-12-25, IPC device-proven)
`:sdk:binder` AIDL + Java client, permissioned `HostService`,
sample rewired as proof. See `research/binder-host.md`,
`SECURITY.md`, `SDK_DESIGN.md`. All hardening items from the
original v1 list are done (consent, denial tests, scopes,
history queries, grant UI); Kotlin/Flow wrapper exists but is
compile-verified only until a Kotlin consumer exercises it.

## RCS bounded spike: DECIDED 2026-12-25 — no-go/blocked, triggers set
See `research/rcs-spike-decision.md`. NZ direct-carrier route
dead (no ACS in Android config or Apple bundle for 53005);
Google route blocked at rcs-rs Sync throttling + ICC-AKA gates;
GrapheneOS code not landed (checked Dec 25). Revisit on triggers
listed there. Below: original spike plan (historical).
Decide the transport route with evidence, timeboxed:
- Google ACS route needs DroidGuard attestation (rcs-rs lab is
  currently throttled at number verification; their ordinary-client
  tools are the test vehicle on this stock device where GMS exists).
- Direct carrier route: Spark NZ carrier config carries no ACS URL
  and NZ carriers expose no RCS core of their own (Oct + Dec
  findings), so this is likely dead for NZ — confirm cheaply, don't
  assume.
- Watch GrapheneOS Messaging repo: their MLS RCS PoC (Nov 2026) had
  not landed in public code as of the Dec 17 HEAD; when it does,
  evaluate reuse before writing protocol code.

## Later / blocked on triggers
- ROM integration doc DONE (`ANDROID_INTEGRATION.md`); actual
  priv-app image + `SipDelegateManager` path (feasibility B)
  needs a system-image build / OEM partnership — not mailable
  from a stock APK.
- Fork decision DONE (Fossify, RCS-only additions later).
  Product fork work starts when the RCS transport exists.
- E2EE/MLS: research only until transport works (RCC.16 federation
  needs GSMA vendor ID + trusted roots; see feasibility.md).
- RCS revisit triggers (see rcs-spike-decision.md): GrapheneOS
  commits RCS code / rcs-rs passes Sync / Spark publishes ACS /
  ROM partner path opens. Re-check GrapheneOS weekly-ish.
- Publication: DONE 2026-12-26 — public at
  https://github.com/blazebsc/OpenRCS (history scrubbed for
  personal numbers pre-push; GPL-3.0 text + headers in place).
- Root lab (lab-only): completed 2026-12-28 — conclusion:
  Samsung's stock `SecImsService` does not implement AOSP
  `createRcsFeature` (returns null), so `SipDelegateManager` is
  unreachable on this phone even with root/priv-app. Route B
  needs an OEM/ROM IMS stack that implements the AOSP RCS
  feature; dead on stock Samsung. Details: `research/rcs-root-lab.md`.

## Explicitly not goals
- Building/maintaining forks of Fossify/QUIK/GrapheneOS for their
  own sake; pretending local tests equal carrier RCS interoperability.
