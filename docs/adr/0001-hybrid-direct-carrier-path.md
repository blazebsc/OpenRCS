# ADR-0001: Hybrid engine with a direct-carrier RCS path

Date: 2026-10-13. Status: accepted.

## Context
No stock-device path lets a Play-store app send P2P RCS through Google or
AOSP components (feasibility approaches A and B are NO-GO: `internal|role`
and `signature|privileged` gates). The only working open client,
rust-rcs-client, needs system privilege for SIM-channel AKA. SMS/MMS via the
default-SMS role works everywhere.

## Decision
Build a transport-independent engine + SDK (approach D) that ships SMS/MMS
first, adds a direct-carrier RCS adapter reusing rust-rcs-core behind a
privilege/capability probe (approach C, conditional), documents the
system-image IMS path without building it (approach B, conditional), and does
not build a Google-component adapter (approach A, no confirmed interface).

## Consequences
- RCS works only where the probe confirms backend + privilege; everywhere else
  the app is an honest SMS/MMS client. Stock-device RCS without carrier/OEM
  cooperation remains an open blocker, tracked in Milestone C, not hidden.
- New narrow FFI over rust-rcs-core; the current C ABI is not a stable base.
- QUIK integration needs a small fork patch, not just a dependency.
