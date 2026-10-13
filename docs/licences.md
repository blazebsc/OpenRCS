# Licence audit (Milestone F)

Intent: Apache-2.0 for `core/*`, `sdk/*`, `transport/*`, `app`, `samples`.
Full `LICENSE` text lands before any publication; all new files carry
SPDX headers already.

## Runtime/shipped dependencies
| Artifact | Licence | Notes |
|---|---|---|
| androidx.appcompat / material / recyclerview | Apache-2.0 | UI only |
| kotlin-stdlib (transitive) | Apache-2.0 | version-skew guarded in root build.gradle |
| rust-rcs-core (future `transport:rcs-direct` JNI) | Apache-2.0 | not vendored yet; compatible |

## Test-only
| Artifact | Licence |
|---|---|
| junit:junit:4.13.2 | EPL-1.0 (test scope, not shipped) |

## Boundary rules (enforced)
- `integrations/quik/*` is GPL-3.0 (QUIK-derived context) and must never be
  copied into the Apache-2.0 core. Headers say so on each file.
- No QUIK, AOSP-test-app, or decompiled-Google code is vendored anywhere.
  REA outputs informed the feasibility report only.
- Rust crates are referenced, not copied; their Apache-2.0 notices stay with
  their repos.
