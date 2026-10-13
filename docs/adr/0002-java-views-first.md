# ADR-0002: Java + Views for Milestone B, Kotlin deferred

Date: 2026-10-13. Status: accepted.

## Context
The brief prefers Kotlin/Compose, but this environment has no Kotlin toolchain
and QUIK (the first integration target) is a Java/Dagger/Realm app. The SDK
must be trivially consumable from Java with zero language-runtime surprises.

## Decision
- SDK, transports and engine stay in Java 8-compatible source (desugared
  `CompletableFuture` for async; minSdk 24 already includes it).
- The Messenger app uses classic Views + Material Components in Java — no
  Kotlin/Gradle-plugin downloads, no Compose compiler.
- Revisit Kotlin/Compose when QUIK-side or UI needs justify the toolchain.

## Consequences
- No `kotlin-stdlib` in the SDK's transitive deps — easier adoption.
- Coroutines/Flow stay out; Java callers get `CompletableFuture` + listener
  interfaces. A Kotlin extension module can be added later without breaking
  the Java surface.
