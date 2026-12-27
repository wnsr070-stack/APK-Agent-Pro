# P1 Baseline Audit — Memory Lab and APK Modification Pipeline

**Reviewed branch:** `work/p0-memory-guest-safety`  
**Verified source snapshot:** commit `4353a42930ff0e2a93b617f51b3d6f9cd14c1206`  
**CI evidence:** Run #72, Android 13 emulator (API 33), 57/57 unit tests, 2/2 Binder instrumentation tests.  
**Scope:** Read-only audit of the extracted source-review artifact from Run #72. No application source or P0 workflow behavior was changed for this audit.

## Executive finding

The project already contains real APK inspection, a constrained Smali/DEX rebuild path, APK repackaging/signing, a 4 KB in-process memory sandbox, and a separate synthetic Android memory-test target. However, it does **not yet contain a target-aware adaptive method selector**, and the Android IPC test-target client is not connected to the Memory Lab screen. These are distinct gaps and should not be hidden behind a generic "engine available" status.

## 1. Memory Lab — implemented

- `MemorySandboxEngine` provides typed INT32/FLOAT32/DOUBLE64/BYTES searches, exact/fuzzy and changed/unchanged/increased/decreased comparisons, snapshots, watches, range scans, hex inspection, and guarded writes.
- The writable arena is a fixed internal 4 KB `ByteBuffer`; bounds, alignment, finite numeric values, and region boundaries are checked.
- Own-process diagnostics read `/proc/self/maps` and own-process telemetry. This is not access to another app's memory.
- `AuthorizedMemoryTargetAdapter` provides an allowlisted named-value contract with exact package/target identity checks, debug-target checks, explicit authorized scope, type validation, and an in-memory operation audit list.
- `AndroidMemoryTargetIpcClient` connects to a separately installed synthetic test app over Messenger/Binder. The service is protected by a signature permission and exposes named test values only.
- Unit tests cover adapter identity, allowlisting, typed writes, audit events, invalid values, and disconnect behavior. Run #72 executed the separate-app Binder instrumentation tests successfully.

## 2. Memory Lab — gaps before P1 can be called complete

- The Memory Lab UI is currently wired to `MemorySandboxEngine`; it does not expose a user-facing connect/select/read/write flow for `AndroidMemoryTargetIpcClient`.
- The separate-process IPC instrumentation test verifies a controlled synthetic target. It does not prove compatibility with arbitrary third-party applications.
- The IPC test target exposes named synthetic values; it does not expose raw process addresses or `/proc/<pid>/mem`.
- The in-process adapter's audit list is not a durable audit store. The Android IPC test currently verifies read/write behavior but does not verify a persisted audit record from the target process.
- Target lifecycle, explicit target confirmation in the UI, durable audit export, reconnect/timeout behavior, and end-to-end UI tests remain to be implemented.
- No arbitrary external-process memory access is implemented or claimed.

## 3. APK patch/rebuild pipeline — implemented

- `ApkAnalysisEngine` inspects APK archives, package metadata, permissions, DEX headers, native libraries, signatures, and manifest component metadata.
- `PatchEngine` validates a patch against a workspace file, checks the patch-definition SHA-256, requires exactly one literal match, previews a diff, rechecks the source hash, creates a backup, and supports rollback/import/export. Its apply operation edits a **workspace text file**; it is not by itself an APK patcher.
- `PatchLabEngine` can disassemble a selected class from a specified DEX entry, assemble workspace Smali into a DEX, and repack/sign a separate APK copy.
- `DexMergeEngine` maps replacement classes back to their original DEX owners and preserves untouched classes in those DEX entries. New class allocation is explicitly rejected.
- APK repackaging strips old signatures, signs with the supplied keystore, and verifies the resulting APK through the signing engine.

## 4. APK patch/rebuild pipeline — important limitations

- The current Smali disassembly entry point defaults to `classes.dex`; the caller must explicitly select a secondary DEX entry. There is no complete automated cross-multidex code-path discovery workflow.
- The current DEX merge path supports replacing existing class descriptors. It deliberately does not allocate new classes or redistribute classes across DEX files.
- The current patch definition is a literal find/replace template. It does not infer the intended behavior, trace a target-specific code path, or synthesize a new patch from the app/version evidence.
- `RebuildEngine` validates workspace structure or packages a workspace as a ZIP. Its own documentation correctly states that it does not compile a Kotlin/Gradle project into an APK on-device. The real APK output path currently comes from the dedicated APK repack/sign flow, not from generic workspace ZIP export.
- No complete install → launch → requested-behavior verification loop is demonstrated by the P0 CI run.

## 5. Adaptive method selection — not implemented yet

`EngineRegistry` probes whether individual tools and dependencies are present and describes their broad execution class/capability. That is a capability inventory, not a target-specific decision engine.

No verified component currently:
1. fingerprints a target APK and requested change as a structured job;
2. scores candidate methods against package/version, DEX layout, resource/native composition, signing constraints, Android API, and runtime requirements;
3. rejects incompatible method combinations before mutation;
4. explains evidence, confidence, and alternatives to the user; and
5. records the selected method and validates its observable result.

Therefore, assistants can help inspect evidence and recommend a path, but the repository does not yet implement the automatic method-selection system discussed for the later Adaptive Patch Generation / Multi-Method stages.

## 6. Recommended P1 work order

1. Connect the existing Android 13 synthetic target IPC client to a clearly separated Memory Lab target panel; keep the 4 KB sandbox panel distinct.
2. Require explicit target package, target ID, protocol version, debug status, and authorized-test-scope confirmation before connecting.
3. Show only the target's declared named-value allowlist. Display before/after values and operation outcomes; never imply raw memory access.
4. Persist auditable events with timestamp, package, target ID, variable ID, type, old/new values, and success/failure. Redact sensitive values if any future test target declares them.
5. Add failure-path and UI instrumentation coverage: wrong package/target, non-debug target, missing signature permission, unavailable service, timeout, disconnect, invalid type/value, denied write, and audit persistence.
6. Keep P0 Android 13 emulator validation unchanged while adding P1-specific tests in a separate, clearly identified workflow stage.

After the Memory Lab P1 acceptance criteria are met, perform a dedicated Patch Engine behavior audit and implement the target-aware Adaptive Method Selector as the next stage. The selector must choose one primary compatible method and add secondary methods only when an explicit compatibility check proves they can coexist; it must never run every available method indiscriminately.

## Acceptance rule

P1 is not complete because the screen renders or the IPC service binds. It is complete only when the user can explicitly connect to the authorized synthetic target, read and write an allowlisted value, observe the before/after result, retrieve the corresponding audit event, disconnect safely, and pass the negative-path tests. This does not claim support for arbitrary external process memory.
