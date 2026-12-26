# APK Agent Pro — Engineering Roadmap

## Scope and operating rules
- Android-native APK reverse engineering, authorized security testing, controlled modification, runtime experimentation, and virtual-environment research.
- The primary learning loop is inspect → modify → rebuild → install/run → exercise → measure → explain. A successful build alone is never reported as a successful runtime modification.
- Test targets must be owned by the user or explicitly authorized, with test accounts and environments where applicable.
- No stealth, anti-cheat evasion, third-party license/payment circumvention, signature spoofing, credential theft, or unauthorized server access.
- CI results must distinguish unit/Robolectric coverage from real-device or emulator validation. Never claim a device test that did not run.
- When an APK-based workflow is selected, producing a separately installable modified APK is a required deliverable, with signature/install compatibility and limitations clearly reported.

## Delivery sequence

### 0. P0 foundation — completed baseline, continue hardening
- Require explicit Android 13 emulator serials for ADB; never auto-select or reboot a physical device.
- Preserve every original class in the owning DEX when replacing an existing class; reject unsupported new-class allocation.
- Keep ordinary Egyptian-Arabic conversation separate from operational agent execution.
- Add end-to-end signed-APK reopen/verify coverage for multidex preservation and true ZIP alignment verification.

### 1. Memory Lab — current implementation stage
- Typed exact, fuzzy, changed, unchanged, increased, and decreased scans.
- Stable offsets and region identity; typed alignment, overflow, and region-boundary checks.
- Numeric and byte-pattern reads/writes currently restricted to the internal 4KB sandbox arena.
- Next: add an explicitly scoped runtime test adapter for owned/authorized sample apps, with process/region identity checks, clear target confirmation, read/write audit records, and strict isolation. Do not silently expand the current synthetic arena into arbitrary-device or third-party process access.
- Snapshot comparisons, watch lists, tick mutation, and regression tests for float precision and invalid writes.

### 2. APK Reverse Engineering & Modification Lab
- Structured APK inspection: manifest, resources, DEX/multidex, Smali, native libraries, signing identity, and app component inventory.
- Trace selected code paths and app-side checks in owned/authorized targets; produce evidence-linked findings rather than guessing from names.
- Class-preserving DEX merge and multidex entry retention; reject ambiguous or unsafe edits.
- Patch history, source hashes, reversible change sets, and explicit target-ownership authorization.
- Rebuild, signing, certificate reporting, post-build APK verification, and a standalone modified APK artifact for APK-based workflows.
- Add archive safety limits: duplicate entry rejection, entry-count and decompressed-size ceilings, compression-ratio checks, path traversal protection, and bounded streaming instead of unbounded readBytes().
- Verify actual ZIP data alignment on the final APK; do not claim zipalign unless a real alignment operation and post-build verifier ran.
- Support authorized behavior experiments and controlled modification scenarios; do not ship recipes for bypassing third-party purchases, licenses, DRM, or anti-cheat.

### 3. Multi-Method Modification & Runtime Lab
The application must not assume one modification technique fits every target. Inspect compatibility and select from these distinct methods:
- Direct APK modification: modify authorized code/resources/configuration, rebuild and sign a separate APK, then verify and exercise it.
- Analysis/runtime tooling: use the applicable APK, memory, instrumentation, and isolated-runtime tools for targets that are not suitable for static APK edits.
- Floating Mod Menu: optional small overlay icon that opens a simple list of ON/OFF switches. Each switch must invoke a real, preconfigured modification in an owned/authorized test target; it is only a toggle UI, not a monitoring dashboard. Support an in-app implementation or a separate overlay companion where Android permissions and target compatibility allow it.
- Record which methods are compatible, selected, unavailable, or rejected, and why. Do not present a cosmetic toggle as a working modification.
- Measure actual runtime outcomes: launch, key app flows, persistence after restart, crashes, and observed local/backend acceptance or rejection. Separate client-side behavior from server-side decisions.

### 4. Online Compatibility & Integrity Lab
- Compare original and modified builds against the original backend only for owned apps or explicitly authorized test accounts/environments.
- Inspect app-side integrity checks, signing/version compatibility, API contracts, TLS/connectivity failures, and server rejection telemetry.
- Record network metadata safely with credentials/tokens redacted.
- Produce before/after reports identifying the changed component and observable compatibility outcome.
- Do not conceal modifications from a service or defeat anti-cheat, licensing, payment, or server-side authorization controls.

### 5. Internet Resource, Skill & Patch Acquisition Lab
- Give the agents controlled outbound internet access for research and retrieval of files, skill/tool packages, reference assets, compatibility data, and patches needed for owned or explicitly authorized apps.
- Provide a resource-discovery pipeline: search trusted repositories/catalogues, compare versions and compatibility, inspect provenance and licensing, and retain the exact source URL and retrieval timestamp.
- Provide resumable, size-bounded downloads over HTTPS with redirect and host validation, caching, version pinning, SHA-256 verification, and signature verification where publishers provide signatures.
- Quarantine downloads before use. Apply archive/path-traversal and decompression-bomb limits, malware/content scanning where available, file-type validation, and dependency checks; never execute an untrusted package or script merely because it downloaded successfully.
- Stage approved resources in a managed local library with metadata, hashes, versions, dependency manifests, and rollback/removal support. Let the relevant agent request and use only the capabilities and files it needs.
- Support patch discovery and preparation for user-owned or explicitly authorized targets; inspect patch applicability against the exact app/version and produce a reversible change set. Do not fetch or apply patches intended to bypass third-party purchases, licensing, DRM, anti-cheat, or server authorization.
- Add a global autonomy preference shared by all agents: **Automatic execution** (continue through permitted search, download, verification, staging, and low-risk use without asking at every step) or **Ask at each stage** (present the proposed action, source, file, and expected effect, then wait for the user's approval).
- In either mode, enforce non-bypassable safety gates for suspicious files, untrusted executable code, sensitive permissions/data, destructive or irreversible changes, and out-of-scope targets; require explicit approval where appropriate and keep a complete audit trail.
- Handle offline/no-network states honestly, show download progress and failure reasons, and never report a resource as available until integrity and compatibility checks pass.

### 6. Virtual Lab — VMOS / X8 Sandbox / Virtual Android research
- Study the public architecture and capabilities of VMOS, X8 Sandbox, and Virtual Android.
- Implement honest guest lifecycle/status, app isolation, snapshots, storage/network controls, and Android 13 compatibility where technically available.
- Clearly label unavailable virtualization, root, KVM, or guest capabilities; never simulate success.
- Integrate authorized app tests with the Online Compatibility & Integrity Lab and Multi-Method Modification Lab.

### 7. Agent Coordinator and session isolation
- Route normal conversation directly; invoke agents only for explicit operational requests.
- Keep internal agent logs out of user-facing chat; coordinator owns final status and reports.
- Isolate workspaces, approvals, target scope, and execution logs per session.
- Preserve recent context and Egyptian colloquial Arabic responses with explicit provider-consent boundaries.

### 8. Full validation and release
- Unit, Robolectric, integration, DEX/APK round-trip, signing, archive-safety, runtime-toggle, and regression suites.
- Emulator-backed tests where a verified emulator is actually available; add real-device testing only when an authorized device test is explicitly run.
- Release gate: build success, tests green, APK signature verification, artifact integrity, and clear known-limitations report.
- Publish direct APK artifact links when available; retain workflow and commit links for every change.
