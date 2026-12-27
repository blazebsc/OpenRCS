# OpenRCS architecture (Milestone A)

Status: proposed. See ADR-0001 for the backend decision.

## Current stock-device RCS architecture

```mermaid
flowchart TB
    subgraph device [Stock Android device]
        IMSV[ImsService<br/>vendor priv-app<br/>single IMS registration]
        CS[Carrier Services<br/>com.google.android.ims<br/>transport enabler]
        GM[Google Messages<br/>RCS client + UI + Jibe]
        UCE[RcsUceAdapter<br/>capabilities only]
        SMSROLE[Default SMS app<br/>SMS/MMS only]
    end
    IMSV -->|SipDelegate privileged<br/>internal-role perms| GM
    CS --> GM
    UCE -->|presence queries| GM
    SMSROLE -->|no RCS transport| IMSV
    GM -->|RCS over carrier/Jibe| NET[Carrier RCS network]
    IMSV -->|MMTEL| NET
```

Third-party apps can reach `UCE` (if privileged+role, which Play apps are
not) but no message-level API. That is why OpenRCS carries its own engine.

## Proposed OpenRCS architecture

```mermaid
flowchart TB
    subgraph app [OpenRCS Messenger / host app e.g. QUIK]
        UI[Compose UI<br/>conversation list, SMS/MMS/RCS unified]
    end
    subgraph sdk [OpenRCS SDK]
        API[MessagingClient / RcsClient<br/>Kotlin + Java-callable API]
        ENG[RCS engine<br/>registration + message state<br/>capability gating]
    end
    subgraph adapters [Backend adapters]
        SMS[SMS/MMS adapter<br/>default-SMS role]
        DIRECT[Direct RCS adapter<br/>rust-rcs-core via narrow FFI<br/>privileged AKA path]
        IMSB[Android IMS adapter<br/>system-image builds only]
    end
    UI --> API --> ENG
    ENG --> SMS
    ENG --> DIRECT
    ENG -.->|not built until a<br/>partnered image exists| IMSB
    SMS --> SYS[(System telephony DB<br/>source of truth)]
    DIRECT --> NET[Carrier RCS network]
    PROBE[RcsCapabilityProbe<br/>reports backends honestly] --> ENG
```

## Modules (create only with concrete benefit)

- `core/model` — DONE (skeleton): Transport, Message, Conversation,
  Participant, Attachment, ContactCapabilities, RegistrationState,
  MessageStatus, MessagingResult, MessagingError. JVM-only (`contentUri` is a
  String; Uri conversion at the Android boundary).
- `core/engine` — DONE (skeleton): RegistrationStateMachine (pure,
  timer-free; host schedules BACKOFF retries), MessageStateTracker,
  CpimParser (strict, fails closed).
- `transport/probe` — DONE: `RcsCapabilityProbe` reports package presence,
  enabled state, IMS class availability. Presence is never reported as
  "connected".
- Milestone B: `sdk/android` (public API over engine+adapters), `app`
  (Messenger, default-SMS role, SMS/MMS via telephony DB), `transport/sms`.
- Milestone C: `transport/rcs-direct` (narrow JNI/UniFFI over rust-rcs-core;
  capability exchange first — the engine refuses RCS sends to unconfirmed
  contacts). No `transport/rcs-google`: no confirmed interface (feasibility A).
- Milestone E: `integrations/quik` (`:rcs` module + patch at
  `MessageRepositoryImpl.sendNewMessages/sendMessage`).

## Language split
Kotlin for SDK/app UI (Java-callable API surface for QUIK); Rust for protocol
reuse (rust-rcs-core). New narrow FFI — the current C ABI is unstable
(panics, no versioning). JNI vs UniFFI decided in Milestone C when the FFI
surface is frozen.

## Public SDK surface (v0.1 sketch, from skeleton types)
`MessagingClient`: `backends()`, `registrationState(): Flow`,
`capabilities(address)`, `send(message): MessagingResult`,
`messages(): Flow events (new/delivery/read/failure)`.
Every result names its `Transport`; unsupported features return
`MessagingError.UNSUPPORTED`, never a fake success.

## Implementation checklist (dependency order)
1. [x] A1: feasibility + project audits + verdicts.
2. [x] A2: `core/model` + `core/engine` + JVM tests green (37 total).
3. [x] A3: `RcsCapabilityProbe` compiles against android.jar.
4. [x] A4: binary REA pass — Carrier Services UID-allowlist + Messages
   external-API gating verified from shipped APKs (`docs/research/reverse-engineering.md`).
5. [x] C0 (presence half): S23 run 2026-10-14 — no Carrier Services package;
   Messages present+enabled (Samsung-dynamic build); Samsung Messages disabled;
   vendor `com.sec.imsservice` enabled; IMS APN up with P-CSCF. Default SMS
   (QUIK) untouched. Probe `<queries>` false-negative caught and fixed.
   Provisioning/send attempts still open (need authorised account + approval).
6. [x] B1: `sdk/android` API (`sdk/api`) + `transport/sms` + Messenger `app`
   (default-SMS role incl. pre-29 fallback, conversation list from telephony
   DB, SMS send/receive). MMS send device-verified 2026-12-24
   (provider rows + public `SmsManager.sendMultimediaMessage`), group MMS
   and group SMS 2026-12-26; Binder host + Flow client done
   (`research/binder-host.md`, `SDK_DESIGN.md`).
7. [x] C1: `transport/rcs-direct` — `DirectRcsClient` over
   `RegistrationStateMachine`, capability-gated sends, fake-driver tests.
   Live JNI + capability exchange over rust-rcs-core open (needs device).
8. [x] D1: `samples/basic` on the SDK; SDK guide `docs/sdk.md`.
9. [x] E1: QUIK adapter (`integrations/quik/`: `RcsGate`, decorator,
   guide) re-verified at QUIK@ca9c7361 (2026-12-25, data + presentation
   assemble green in a scratch clone).
10. [x] F1: GPL-3.0-only `LICENSE`, licence audit, build/install docs,
    carrier compat, SECURITY, SDK_DESIGN, ANDROID_INTEGRATION; public repo
    https://github.com/blazebsc/OpenRCS (2026-12-26).
11. [x] B2 (MMS part): MMS send/group MMS device-verified 2026-12-24/26;
    contact-name lookup exists. Remaining polish: notifications /
    quick-reply / multi-SIM picker.

## Known honest gaps (not hidden)
- Live carrier RCS is not proven: NZ carrier has no RCS ACS, Google route
  blocked upstream; verified SMS/MMS only. See `research/rcs-spike-decision.md`.
- MMS inbound relies on the platform MmsService + provider reads; same-device
  loop delivery was not observed (send path is verified).
- `transport:rcs-direct` has no native SIP wiring yet; without AKA it
  reports FAILED, by design.
- QUIK adapter: compile-verified only; no upstream push without approval.
- Root-lab priv-app staging (`research/rcs-root-lab.md`) is lab-only, not a
  shipping mechanism.
