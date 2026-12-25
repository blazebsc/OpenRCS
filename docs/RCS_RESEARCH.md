# RCS research index

Evidence-first summary; details in the linked docs. No live-RCS
claim is made anywhere in this project until a carrier-signalled
provisioning + message exchange is device-proven.

## Verdicts
- `research/feasibility.md` — Approaches A (reuse Google
  Carrier Services/Messages IPC) NO-GO, binary-verified;
  B (native IMS APIs) NO-GO for stock APKs, conditional for
  system images; C (direct carrier client) conditional;
  D (hybrid engine + honest gating) GO — implemented.
- `research/rcs-spike-decision.md` (2026-12-25) — NZ route
  decision: Spark/Skinny expose no ACS (Android carrier config
  and Apple bundle checked); Google route blocked at rcs-rs
  Sync throttling + ICC-AKA permission gates; GrapheneOS RCS
  code not landed (re-checked 2026-12-25, still `d29e167e`).
  Revisit triggers listed there.
- `research/reverse-engineering.md` — shipped-APK evidence:
  Carrier Services UID/signature allowlist; Messages external
  API Samsung/Google-signature gated; Messages build has zero
  `SipDelegateManager`/`RcsUceAdapter` references (Tachyon +
  DroidGuard backend instead).
- `research/existing-projects.md` — rust stack audit
  (rust-rcs-core reusable core; rust-rcs-client carrier-tuned,
  unstable ABI), rcsjta archaeology, QUIK seam.
- `research/mms-send.md` — MMS send on stock Samsung:
  provider-row route + public `SmsManager` API, device-verified
  after persister-faithful header fixes (incl. Transaction-ID).

## Current product behaviour
SDK/Binder report available transports honestly: SMS/MMS when
the host holds the SMS role, RCS never claimed on this
device/carrier. See `compatibility.md` for the device matrix.
