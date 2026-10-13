# OpenRCS — reusable RCS for independent Android messaging apps

Goal: an independent open-source app sends/receives real RCS without Google
Messages installed, with every platform/carrier/Google dependency documented.
Google Play services is an optional compatibility route, never a requirement.

## Status (Milestones A–F, code-complete; device validation pending)
- `docs/research/feasibility.md` — verdicts: A NO-GO (binary-verified), B NO-GO
  (CONDITIONAL for system images), C CONDITIONAL GO, D GO.
- `docs/research/existing-projects.md` — rust stack audit, rcsjta, QUIK seam.
- `docs/research/reverse-engineering.md` — shipped-APK static evidence.
- `docs/architecture.md` + `docs/adr/` — hybrid engine design, diagram,
  checklist, honest gaps.
- `docs/sdk.md`, `docs/build.md`, `docs/compatibility.md`, `docs/licences.md`.
- Code: `core/model`, `core/engine` (37 JVM tests green), `sdk/api`,
  `transport/sms` (SmsManager send/receive), `transport/rcs-direct`
  (capability-gated client, fake-driver tested), Messenger `app`
  (default-SMS role, provider-backed conversations, SMS send/receive),
  `samples/basic`, `integrations/quik` (decorator + guide).
- Licence intent: Apache-2.0 for SDK/core (full text before publication);
  `integrations/quik/*` is GPL-3.0 by boundary rule.

## Build
```sh
./gradlew build                  # JVM tests + both APKs
```
APKs: `app/build/outputs/apk/debug/app-debug.apk`,
`samples/basic/build/outputs/apk/debug/basic-debug.apk`.

## Next task needing the S23 (explicit approval required)
Checklist C0 in `docs/architecture.md` / procedure in
`docs/compatibility.md`: run the probe, attempt provisioning on an
authorised account, record NZ results. Nothing is sent or changed without
approval. Until then, no live-RCS claim is made.
