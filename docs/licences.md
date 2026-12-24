# Licence audit (Milestone F)

Project licence: **GPL-3.0-only** for all project-authored code (changed
2026-12-24 by maintainer decision; previously Apache-2.0 intent — all SPDX
headers swept). Full text: `LICENSE`.

## Runtime/shipped dependencies
| Artifact | Licence | Notes |
|---|---|---|
| androidx.appcompat / material / recyclerview | Apache-2.0 | UI only; Apache-2.0 is GPLv3-compatible, notices retained |
| kotlin-stdlib (transitive) | Apache-2.0 | version-skew guarded in root build.gradle |
| rust-rcs-core (future `transport:rcs-direct` JNI) | Apache-2.0 | not vendored yet; compatible |

## Test-only
| Artifact | Licence |
|---|---|
| junit:junit:4.13.2 | EPL-1.0 (test scope, not shipped) |

## Boundary rules (enforced)
- The whole project is GPL-3.0-only, including `integrations/quik/*`
  (QUIK itself is GPL-3.0).
- No QUIK, AOSP-test-app, or decompiled-Google code is vendored anywhere.
  REA outputs informed the feasibility report only.
- Reference repositories kept in the parent lab directory (rust-rcs-*,
  rcs-rs, rcsjta, RustyRcs) are not part of this project and keep their
  upstream licences; reuse parts only with their notices intact.
