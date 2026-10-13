# Static REA findings (lab, no device, no user data)

Targets (public builds, APKPure, Oct 2026):
- Carrier Services `com.google.android.ims` v31153903
  (`carrierservices.android_20250826_00_RC00`), 9.6 MB base APK.
- Google Messages `com.google.android.apps.messaging` current Play build,
  44.6 MB base APK. Decompiled with system jadx (shell-tool evidence;
  the REA MCP provider JAR was unwired in this environment).

## Carrier Services: Jibe IPC is UID-allowlisted shut (approach A NO-GO)
- `RcsService` (exported, no permission, action
  `com.google.android.ims.START_RCS_ENGINE`) routes binds by action to Jibe
  AIDL binders (`IChatSession`, file-transfer, contacts, engine-controller…).
- Every binder call enforces `SecurityUtil.d(context, Binder.getCallingUid())`
  (`defpackage/jee.java`, source path
  `com/google/android/ims/security/SecurityUtil.java`): same-UID passes,
  others must be in a cached UID allowlist or the call throws
  `RemoteException("Operation not allowed: Package not white listed.")`.
- Allowlist = packages from Phenotype
  `carrier_services_security_flags_white_listed_packages` (default
  `com.google.android.apps.messaging`) admitted only if ALL their signing-cert
  SHA-1s match `..._white_listed_signatures` (two Google cert hashes).
  Package-name spoofing fails the signature check.
- `RcsService.onBind` also returns null unless `canCarrierServicesRun`
  (carrier eligibility); engine→client callbacks are explicit broadcasts
  pinned to the Messages package (`RcsEngineImpl`: provisioning receiver,
  `ZERO_SESSION_ID`).
- Flags are server-overridable → Google can rotate trust anchors without an
  app update. No stable third-party surface exists.
- `MessagingService` (action `android.service.carrier.CarrierMessagingService`)
  is the SMS/MMS endpoint, gated by framework `BIND_CARRIER_SERVICES`
  (signature) — SMS-only, no RCS.
- Emulator check: `google_apis` system image (android-37.0) ships
  `PrebuiltBugle` but NO Carrier Services APK — it is Play-delivered, not
  part of the base image.

## Messages: external send API exists but is Samsung-gated (A2 NO-GO)
- `ExternalMessagingApiService` guarded by
  `com.google.android.apps.messaging.EXTERNAL_MESSAGING_API`
  (`dangerous`, SMS group) — "send SMS/MMS/RCS using Android Messages".
  First reported by XDA/Mishaal Rahman, Jul 2021
  (https://www.xda-developers.com/google-messages-rcs-api-third-party-apps);
  still present in this 2025 build.
- Its peer (`defpackage/apfe.java`) enforces a signature allowlist:
  hardcoded Samsung cert, optional debug/Google certs, Phenotype
  `external_api_extra_allowed_signatures`, and kill-flag
  `allow_any_app_to_connect_do_not_use_in_public_builds` (default false).
  Per XDA, admission is package-name + signature checked (Samsung
  `mdecservice`/continuity apps). A third-party signature cannot pass, and
  the flag is not for public builds.
- Even if it worked, it routes through the Messages package — requiring
  Messages installed — so it cannot satisfy the acceptance criterion. It is
  unpublicized and can break without notice. Needs on-device confirmation
  before any reliance (Milestone C probe), but architecturally out of scope.

## Limits of this pass
Static only: no runtime Binder probing (needs device), no split-APK coverage
(base APKs only), no user data touched. Re-run: download same packages,
`jadx -d out <apk>`, inspect manifest + `jee.java`/`apfe.java` equivalents.
