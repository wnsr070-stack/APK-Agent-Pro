# APK Agent Pro — Engineering Roadmap

## Scope and operating rules
- Android-native APK analysis, repair, controlled modification, memory experimentation, and virtual-environment research.
- All dynamic memory writes and scans remain confined to APK Agent Pro's own synthetic in-memory arena unless a separately authorized, owned test target is explicitly supported and isolated.
- No stealth, anti-cheat evasion, third-party license/payment circumvention, signature spoofing, or unauthorized server access.
- CI results must distinguish unit/Robolectric coverage from real-device or emulator validation. Never claim a device test that did not run.

## Delivery sequence

### 0. P0 foundation — completed baseline, continue hardening
- Require explicit Android 13 emulator serials for ADB; never auto-select or reboot a physical device.
- Preserve every original class in the owning DEX when replacing an existing class; reject unsupported new-class allocation.
- Keep ordinary Egyptian-Arabic conversation separate from operational agent execution.
- Add end-to-end signed-APK reopen/verify coverage for multidex preservation and true ZIP alignment verification.

### 1. Memory Lab — current implementation stage
- Typed exact, fuzzy, changed, unchanged, increased, and decreased scans.
- Stable offsets and region identity; typed alignment, overflow, and region-boundary checks.
- Numeric and byte-pattern reads/writes restricted to the internal 4KB sandbox arena.
- Snapshot comparisons, watch lists, tick mutation, and regression tests for float precision and invalid writes.
- Keep own-process maps and process telemetry read-only and limited to APK Agent Pro itself.

### 2. APK Modification & Repair Engine
- Structured APK editor for manifest/resources and authorized DEX/Smali modifications.
- Class-preserving DEX merge and multidex entry retention; reject ambiguous or unsafe edits.
- Rebuild, zip alignment, signing, certificate reporting, and post-build APK verification.
- Patch history, source hashes, reversible change sets, and explicit target-ownership authorization.
- Defensive patch catalog for repairing or hardening owned/test applications; no recipes for bypassing third-party purchases, licenses, DRM, or anti-cheat.

### 3. Online Compatibility & Integrity Lab
- Compare original and modified builds against the original backend only for owned apps or explicitly authorized test accounts/environments.
- Inspect app-side integrity checks, signing/version compatibility, API contracts, TLS/connectivity failures, and server rejection telemetry.
- Record network metadata safely with credentials/tokens redacted.
- Produce before/after reports identifying the changed component and observable compatibility outcome.
- Do not conceal modifications from a service or defeat anti-cheat, licensing, payment, or server-side authorization controls.

### 4. Virtual Lab — VMOS / X8 Sandbox / Virtual Android research
- Study the public architecture and capabilities of VMOS, X8 Sandbox, and Virtual Android.
- Implement honest guest lifecycle/status, app isolation, snapshots, storage/network controls, and Android 13 compatibility where technically available.
- Clearly label unavailable virtualization, root, KVM, or guest capabilities; never simulate success.
- Integrate authorized app tests with the Online Compatibility & Integrity Lab.

### 5. Agent Coordinator and session isolation
- Route normal conversation directly; invoke agents only for explicit operational requests.
- Keep internal agent logs out of user-facing chat; coordinator owns final status and reports.
- Isolate workspaces, approvals, target scope, and execution logs per session.
- Preserve recent context and Egyptian colloquial Arabic responses with explicit provider-consent boundaries.

### 6. Full validation and release
- Unit, Robolectric, integration, DEX/APK round-trip, signing, and regression suites.
- Emulator-backed tests where a verified emulator is actually available.
- Release gate: build success, tests green, APK signature verification, artifact integrity, and clear known-limitations report.
- Publish direct APK artifact links when available; retain workflow and commit links for every change.
