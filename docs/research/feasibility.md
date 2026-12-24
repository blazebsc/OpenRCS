# OpenRCS feasibility report (Milestone A)

Date: 2026-10-13. Device access: none at research time (no adb device in lab);
all device-dependent claims are marked UNVERIFIED and queued for Milestone C
on the Galaxy S23. Source-code and documentation claims are VERIFIED with links.

## Verified architecture facts

- Stock Android 12+ uses single IMS registration: one vendor `ImsService`
  (system priv-app) serves MMTEL+RCS; the user-selected RCS app gets a raw SIP
  pipe via `SipDelegateManager`, provisioning via `ProvisioningManager`,
  capabilities via `ImsRcsManager`/`RcsUceAdapter`.
  (https://source.android.com/docs/core/connect/ims-single-registration)
- The `ImsService` must be a system app; Android forbids third-party
  downloadable `ImsService` implementations.
  (https://source.android.com/docs/core/connect/ims)
- There is **no system "sendRcsMessage()" API**. AOSP's own reference app
  (TestRcsApp) implements the full messaging protocol itself on top of a raw
  SIP delegate (`ChatManager` + bundled simpleclient MSRP/SIP stack).
  (https://android.googlesource.com/platform/packages/services/Telephony/ — testapps/TestRcsApp)
- `RcsUceAdapter` = capability exchange only; `ImsRcsManager` = state/availability
  only; `CarrierMessagingService` = SMS/MMS only, zero RCS methods.
  (frameworks/base, android17-release: telephony/.../RcsUceAdapter.java,
  ImsRcsManager.java, core/java/android/service/carrier/CarrierMessagingService.java)
- Gating permissions: `PERFORM_IMS_SINGLE_REGISTRATION` (`internal|role` —
  system app **and** default SMS role, revoked on role loss);
  `ACCESS_RCS_USER_CAPABILITY_EXCHANGE` (`internal|role` — system app + SMS/Dialer/Contacts role);
  `CONNECTIVITY_USE_RESTRICTED_NETWORKS` (`signature|privileged`).
  A Play-store app can never satisfy the `internal`/privileged half.
- Carrier Services (`com.google.android.ims`) exists to support **Google's
  Messages app** (Play listing); RCS client logic lives in Messages. No stable
  public IPC exposes its transport. Google's own Jibe docs state: "The
  Messages and Carrier Services apps enable RCS functionality on Android
  devices," with messages flowing Messages → carrier Jibe Cloud → Jibe Hub →
  recipient carrier. (https://docs.jibemobile.com/intro)
- Samsung Messages is discontinued (shutdown July 2026; Google Messages is the
  default RCS client on Galaxy devices including the S23).
  (https://www.samsung.com/us/support/troubleshoot/TSG10010566,
  https://9to5google.com/2026/07/02/samsung-messages-july-shut-down-reminder)
- NZ carriers (Spark, One NZ, 2degrees) provide no RCS service of their own;
  NZ Android users get RCS via Google's infrastructure, not carrier IMS —
  community report, UNVERIFIED, needs on-device confirmation
  (https://www.reddit.com/r/newzealand/comments/1fljy0r/help_rcs_messaging_on_iphones).
  Consistent with NZ NCSC noting RCS is not visible over NZ mobile networks
  like SMS is (https://www.ncsc.govt.nz/insights-and-research/insights-reports/quarter-two-cyber-security-insights/beyond-sms).
  Consequence: a direct SIP client may have no NZ carrier IMS core to register
  to at all — Milestone C must test provisioning, not assume it.
- Default-SMS role grants SMS/MMS handling only — zero RCS transport.
- rust-rcs-client (Apache-2.0) is the only end-to-end open client, but:
  SIP AKA needs SIM-channel access = system/priv-app (its own README);
  no capability exchange; CPM standalone + HTTP-FT only; UP_2.4/config FQDN
  logic tuned for Chinese carriers; C ABI has no versioning/destroy-runtime
  and panics on null/NUL inputs. Reusable as protocol reference + SIP/HTTP/GBA
  core, not shippable as-is. Full audit: `existing-projects.md`.
- NZ carriers are Spark, One NZ, 2degrees. Whether each supports RCS via Jibe
  or own IMS, and whether they require AKA, is UNVERIFIED — needs on-device
  provisioning tests (Milestone C).

## Approach verdicts

### A. Reuse a Google RCS service without Google Messages — NO-GO (stock)
Prerequisites: privileged preinstall + SMS role + private IPC knowledge.
Blockers (all VERIFIED):
- Client logic lives in Messages; Carrier Services exposes Jibe binders
  (`IChatSession`, file-transfer, contacts, engine-controller…), but every
  call runs `SecurityUtil` UID-allowlist enforcement — statically verified in
  the shipped Carrier Services build `carrierservices.android_20250826_00_RC00`
  (v31153903): `ChatSessionEngine` → `jee.d(context, Binder.getCallingUid())`
  throws `RemoteException("Operation not allowed: Package not white listed.")`
  for UIDs outside the allowlist.
- The allowlist admits only package `com.google.android.apps.messaging`
  (Phenotype flag `carrier_services_security_flags_white_listed_packages`)
  whose signing certs SHA-1 match Google's
  (`..._white_listed_signatures`). Spoofing the package name fails the
  signature check; a third-party UID can never pass.
- `RcsService.onBind` additionally refuses when `canCarrierServicesRun` is
  false (carrier eligibility), and engine→client callbacks are explicit
  broadcasts to the Messages package (`RcsEngineImpl` sends provisioning and
  `ZERO_SESSION_ID` intents with `setPackage("com.google.android.apps.messaging")`).
- The flags are server-overridable via Phenotype, so Google can rotate the
  trust anchors without an app update — any unofficial reliance breaks
  silently. No stable public IPC exists.
- Variant A2 (send *through* Messages' `EXTERNAL_MESSAGING_API`): also shut.
  The permission is `dangerous`, but the service peer allowlists Samsung/Google
  signatures (`allow_any_app_to_connect_do_not_use_in_public_builds` defaults
  false), and it requires Messages installed — failing the acceptance
  criterion by definition. See `reverse-engineering.md`.
Only viable as an OEM-partnered system app, which contradicts the project goal.

### B. Integrate through official Android IMS/RCS APIs — NO-GO (Play-store app)
Prerequisites: preinstalled privileged system app holding the SMS role.
Blockers: `PERFORM_IMS_SINGLE_REGISTRATION`/`ACCESS_RCS_USER_CAPABILITY_EXCHANGE`
are `internal|role`; `CONNECTIVITY_USE_RESTRICTED_NETWORKS` is
`signature|privileged`. CONDITIONAL GO only for a carrier/OEM-partnered
system-image build — documented as a possible future, not the main path.

### C. Direct carrier-facing client from open-source code — CONDITIONAL GO
Prerequisites: system privilege (or root) for SIM-channel AKA on AKA-only
carriers; carrier config FQDN + OTP interception; per-carrier validation,
starting with NZ carriers on the S23.
Dependencies: rust-rcs-core SIP/HTTP/GBA (reuse), new capability-exchange,
group-chat/MSRP hardening, new narrow FFI layer (current C ABI is unstable).
Security: never log bodies/tokens; AKA keys never leave the SIM channel;
provisioning over TLS only. Known blockers: AKA unreachable on stock;
UP_2.4 assumptions may fail on NZ carriers; worse, NZ carriers may expose no
IMS RCS core at all (RCS arrives via Google infrastructure), which would leave
a direct client with nothing to register to — Milestone C provisioning tests
on the S23 decide this, and a negative result is a NO-GO for C in NZ.

### D. Hybrid: engine + backend adapters, honest capability gating — GO
Ship SMS/MMS (default-SMS role, fully supported) now; put every RCS path
behind a backend-availability + privilege probe; expose one public SDK API
over all transports; never claim RCS from package presence. This is the
architecture in `docs/architecture.md`.

## Recommendation
Build D. Start C as a privileged-path adapter reusing rust-rcs-core, keep B
as a documented system-image option, drop A. Next engineering task: run
`RcsCapabilityProbe` (in `transport/probe/`) on the S23 and record which
packages/classes exist and whether Messages is required for the carrier's
provisioning to succeed.

## GrapheneOS Messaging #44 state (checked 2026-12-24)
GrapheneOS has a working RCS proof of concept (reported 2026-11-21 on issue
#44): MLS E2EE interoperable with Google Messages and iOS, typing
indicators, receipts, reactions, media/file sharing. Per maintainers: the
initial implementation depends on sandboxed Google Play (the DroidGuard/
ACS route) while avoiding the Google Messages app itself; a fully
standalone carrier path is planned eventually. The PoC was not published;
code was expected to start landing in the GrapheneOS/Messaging repo —
**watch that repo** for the first public implementation to validate
against. Their own analysis (inthewaves, 2026-06-30) identifies the hard
blockers for standalone E2EE: operating a federated KDS, GSMA vendor ID,
trusted-root-certificate agreement with Google/Apple. Reusing Google
servers/Play services is tracked separately in their issue #456. This
validates approach D's sequencing: Google-ACS route first (with explicit
permission/attestation constraints), carrier-direct later, E2EE last.
