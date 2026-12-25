# OpenRCS — reusable RCS for independent Android messaging apps

Goal: an independent open-source app sends/receives real RCS without Google
Messages installed, with every platform/carrier/Google dependency documented.
Google Play services is an optional compatibility route, never a requirement.

## Status (2026-12-25)
- SMS + MMS send **device-verified** on Galaxy S23 (Spark/Skinny);
  Binder host `:sdk:binder` **device-proven** (connect, signature
  denial, consent allowlist, history queries — see
  `docs/research/binder-host.md`). RCS transport: no-go/blocked
  on this carrier/device today (`docs/research/rcs-spike-decision.md`
  — NZ has no carrier ACS; Google route blocked upstream);
  SDK reports RCS honestly unavailable until a revisit trigger fires.
- `docs/research/feasibility.md` — verdicts: A NO-GO (binary-verified), B NO-GO
  (CONDITIONAL for system images), C CONDITIONAL GO, D GO.
- `docs/research/existing-projects.md` — rust stack audit, rcsjta, QUIK seam.
- `docs/research/reverse-engineering.md` — shipped-APK static evidence.
- `docs/architecture.md` + `docs/adr/` — hybrid engine design, diagram,
  checklist, honest gaps. `docs/ROADMAP.md` — current plan.
- `docs/sdk.md`, `docs/build.md`, `docs/compatibility.md`, `docs/licences.md`,
  `docs/SECURITY.md`, `docs/ANDROID_INTEGRATION.md`.
- Code: `core/model`, `core/engine` (JVM tests green), `sdk/api`,
  `sdk/binder`, `transport/sms` (SMS/MMS send/receive), `transport/rcs-direct`
  (capability-gated client, fake-driver tested), Messenger `app`
  (default-SMS role, provider-backed conversations, Binder `HostService`),
  `samples/basic` (Binder client proof), `integrations/quik` (decorator + guide).
  First-party app decision: fork Fossify, add RCS only (native SMS/MMS kept).
- Licence: GPL-3.0-only for the whole project (see `LICENSE`,
  `docs/licences.md`).

## Build
```sh
./gradlew build                  # JVM tests + both APKs
```
APKs: `app/build/outputs/apk/debug/app-debug.apk`,
`samples/basic/build/outputs/apk/debug/basic-debug.apk`.

## Next tasks
- Publication: create the project remote and push (repo currently
  has no git remote) — maintainer action.
- RCS: revisit only on the triggers in
  `docs/research/rcs-spike-decision.md` (GrapheneOS code landing,
  rcs-rs passing Sync, Spark publishing an ACS, ROM partner path).
  No live-RCS claim is made.
- Kotlin/Flow client is device-exercised; Fossify fork product
  work (RCS-only additions) starts when an RCS transport exists.
