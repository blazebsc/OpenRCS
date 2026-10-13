# OpenRCS — reusable RCS for independent Android messaging apps

Goal: an independent open-source app sends/receives real RCS without Google
Messages installed, with every platform/carrier/Google dependency documented.
Google Play services is an optional compatibility route, never a requirement.

## Status (Milestone A complete)
- `docs/research/feasibility.md` — verdicts: A NO-GO, B NO-GO (CONDITIONAL for
  system images), C CONDITIONAL GO, D GO.
- `docs/research/existing-projects.md` — rust stack audit, rcsjta, QUIK seam.
- `docs/architecture.md` + `docs/adr/` — hybrid engine design, diagram, checklist.
- Skeleton: `core/model`, `core/engine` (19 JVM tests green), `transport/probe`
  (compile-checked vs android.jar).
- Licence intent: Apache-2.0 for SDK/core (full audit + text in Milestone F).

## Build
```sh
./gradlew :core:engine:test        # JVM unit tests
sh transport/probe/compile-probe.sh # probe compile-check (needs Android SDK)
```

## Next task
Run the probe on the Galaxy S23 (needs explicit approval; changes nothing)
and record NZ carrier results — checklist item C0 in `docs/architecture.md`.
