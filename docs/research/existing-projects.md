# Existing open-source RCS projects (Milestone A audit)

## rust-rcs-client 0.5.4 (Apache-2.0) — incomplete, closest to reusable
- Does: autoconfig (HTTP/S+OTP+GBA/Digest, `src/provisioning/`), SIP
  register/subscribe (`src/rcs_engine.rs`, `src/connectivity/`), CPM
  standalone + sessions (`src/messaging/cpm/`), IMDN, HTTP file up/download
  (`src/messaging/ft_http/`), chatbot search/info, conference-v1 create
  (join is a stub).
- Does NOT do: capability exchange (no presence/OPTIONS module — only `Allow:`
  headers), MSRP file transfer, CPM group hardening.
- Auth: IMS AKAv1-MD5 via SIM channel (`platform_perform_aka`, needs Android
  `android` feature + system privilege) or direct ISIM APDU off-Android;
  GBA-Digest for HTTPS/chatbot/FT. Needs subId+MCC/MNC+IMSI+IMEI+MSISDN.
- Carrier assumptions: config FQDN from MCC/MNC, hardcoded
  `UP_2.4 / provisioning 5.0`, OTP-by-SMS with 64 s wait, IPv6 skipped,
  tuned for Chinese MNOs (README). NZ compatibility UNVERIFIED.
- FFI: header covers runtime/client/config/messaging/FT/chatbots but has no
  versioning, no `destroy_rcs_runtime`, no cancel; panics on null contexts and
  interior-NUL strings; callbacks on Tokio workers (caller must attach JNI).
- Verdict: reuse SIP/HTTP/GBA core + protocol reference; do not bind the SDK
  to the current C ABI long-term.

## rust-rcs-core 0.3.1 (Apache-2.0) — reusable with caution
- Generic SIP stack, MSRP mux/transport/parser, CPIM parse/build, IMDN types,
  GBA/AKA/Digest, custom TLS-HTTP (for GBA cipher suites), DNS.
- Gaps: SIP sessions + MSRP untested; half-finished sync→async migration.
- Verdict: soundest part of the stack; add tests before trusting MSRP/sessions.

## rust-strict-sdp 0.1.0 (Apache-2.0) — reusable
- Strict zero-copy RFC 4566 SDP reader only (no generation, drops some
  semantics, fails closed on misordered fields). Fine as an SDP reader.

## RustyRcs demo (Apache-2.0) — research reference only
- Thin JNI over the above (`app/src/main/cpp/native-lib.cpp`); INIT→CONFIGED→
  CONNECTED lifecycle works with hand-injected SIM XML + prebuilt `.so`.
- Requires system/priv-app for AKA (README). Demo-grade: JNI leaks
  (`GetStringUTFChars` in `inputOtp`), null-unsafe `NewStringUTF`, single
  global runtime (no multi-account). Copy the JNI pattern, not the code.

## rcsjta (android-rcs, Apache-2.0 core) — reference only
- Full pre-UP RCS-e/joyn stack, dead since 2017, Ant-era, no Universal Profile
  2.x. Useful for protocol archaeology, not for building on.

## Other candidates (all weaker)
- `linphone-android` (GPL-3.0, active): best-kept SIP/SIMPLE chat reference,
  no carrier RCS UP. `phhusson/ims` (GPL-2.0, 2025): GSI IMS shim, not RCS
  protocol. `imsdroid`/`pjrcs`/`sipml5`: archived/dead. `FHoSS`: server-side
  IMS test rig, not a client. `"Universal Profile"`/`joyn` searches return
  essentially only rcsjta.

## QUIK (quik-sms/quik, GPL-3.0, maintained low-velocity, HEAD 0254204)
- Modules: `presentation` (app/UI), `android-smsmms` (transport lib),
  `domain` (models + `MessageRepository` contract + `Send*` interactors),
  `data` (`MessageRepositoryImpl`, `QkTransaction` over SmsManager + PDU
  layer), `common`. Groovy Gradle, minSdk 23, compileSdk 34.
- Sending funnel: `SendNewMessage` → `MessageRepository.sendNewMessages` →
  `MessageRepositoryImpl` → `QkTransaction.sendMessage`. Best seam: branch on
  RCS capability inside `MessageRepositoryImpl.sendNewMessages/sendMessage`.
- No-fork Gradle-dependency integration is NOT plausible (Dagger singleton,
  Realm sms/mms-only models, Telephony-URI sync assumptions). Plan: separate
  `:rcs` module + small QUIK patch at that seam. Never push to QUIK upstream
  without approval. Licence note (2026-12-24): project relicensed
  GPL-3.0-only throughout, matching QUIK.
