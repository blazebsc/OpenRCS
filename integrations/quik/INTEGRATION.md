# QUIK integration guide (OpenRCS → QUIK, inspected at quik-sms/quik@0254204, re-verified at @ca9c7361)

QUIK modules: `presentation` (app/UI), `android-smsmms` (PDU layer),
`domain` (`MessageRepository` contract + `Send*` interactors), `data`
(`MessageRepositoryImpl`, `QkTransaction` over SmsManager), `common`.
Groovy Gradle, minSdk 23, compileSdk 34. QUIK is GPL-3.0; the two adapter
files below are GPL-3.0 too (project licence GPL-3.0-only since 2026-12-24).

## Seam
`MessageRepository.sendNewMessages/sendMessage` funnel every send
(`SendNewMessage` → repo → `QkTransaction`). The adapter decorates the repo
(`MessageRepository by impl`) so reads, sync and UI are untouched.

## Steps
1. Depend on the SDK without publishing — composite build in QUIK's
   `settings.gradle`:
   ```groovy
   includeBuild('../OpenRCS') {
       dependencySubstitution {
           substitute(module('org.openrcs:sdk-api')).using(project(':sdk:api'))
       }
   }
   ```
   and in **both** `data/build.gradle` and `presentation/build.gradle`:
   `implementation 'org.openrcs:sdk-api'` (presentation's kapt needs the
   `RcsClient` type visible for `provideRcsClient()` — found 2026-12-25
   when extending verification from `:data` to `:presentation`).
2. Copy `RcsGate.kt` + `RcsMessageRepository.kt` to
   `data/src/main/java/dev/octoshrimpy/quik/repository/`.
3. One-line rebind in
   `presentation/.../injection/AppModule.kt:212`:
   ```kotlin
   fun provideMessageRepository(impl: MessageRepositoryImpl, gate: RcsGate): MessageRepository =
       RcsMessageRepository(impl, gate)
   ```
4. Provide an `RcsClient` (Dagger): return the direct-RCS client when the
   OpenRCS probe confirms a backend, else null (falls through to SMS).

## Behaviour contract (verified by adapter tests in OpenRCS, device RCS
## needs a privileged backend per the feasibility report)
- Group/MMS/delayed/unknown-capability sends always use QUIK's path.
- RCS sends reuse QUIK rows (`markSending/markSent/markFailed`); no duplicate
  conversations or messages.
- Removing the SDK dep + reverting step 3 restores stock behaviour.
- RCS state honesty comes from the SDK (`UNSUPPORTED`/`NOT_REGISTERED`
  results → `markFailed` with the SDK error code); the adapter never invents
  capability.

## Do not
Push to QUIK upstream, open PRs, or publish a fork without explicit approval.

## Verification (2026-10-13 at @0254204; re-verified 2026-12-25 at @ca9c7361)
Scratch clone + the two adapter files + AppModule rebind +
`provideRcsClient() = null` + composite `includeBuild('../OpenRCS')` +
`implementation 'org.openrcs:sdk-api'` in data **and** presentation:
`:data:assembleDebug` and `:presentation:assembleDebug` **BUILD SUCCESSFUL**
(2026-12-25 run), Dagger factories generated for both classes
(`RcsGate_Factory`, `RcsMessageRepository_Factory`). Seam files
(`MessageRepositoryImpl`, `MessageRepository`, `AppModule` rebind point)
are byte-identical between 0254204 and ca9c7361 (empty diff).
Environment notes (clone-only, not part of the patch): Gradle
8.10.2 (QUIK wrapper 8.2 predates the composite's AGP requirement), JDK 17
(Kotlin 1.7 kapt vs module walls), kapt `--add-opens jdk.compiler/*` in the
clone's `gradle.properties`. With `provideRcsClient() = null` the gate always
falls through — stock SMS/MMS behaviour preserved by construction.
