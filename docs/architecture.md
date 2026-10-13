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
2. [x] A2: `core/model` + `core/engine` + 19 JVM tests green.
3. [x] A3: `RcsCapabilityProbe` compiles against android.jar.
4. [ ] C0: run probe on S23; record Messages/Carrier-Services presence,
   enabled state, IMS classes; attempt carrier provisioning; document NZ
   results per carrier. (Needs explicit approval: no setting changes.)
5. [ ] B1: `sdk/android` API + `transport/sms` + `app` skeleton (default-SMS
   role, conversation list from telephony DB). SMS/MMS usable with no RCS.
6. [ ] C1: capability-exchange over rust-rcs-core; engine-gated sends.
7. [ ] C2: direct-adapter registration + controlled send/receive on authorised
   accounts; record whether Messages is installed/enabled/required.
8. [ ] D1: sample app on SDK; Java-callable API tests.
9. [ ] E1: QUIK `:rcs` module + patch + integration guide (no upstream push).
10. [ ] F1: licence audit, ProGuard rules, publishable AAR, carrier compat doc.
