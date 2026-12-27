# APK Agent Pro — Engineering Roadmap

## Scope and operating rules
- Android-native reverse engineering and adaptive modification across the Google Play app ecosystem: standard APKs, split-APK delivery sets, multidex, obfuscated DEX, resources, native libraries, app components, and app/version-specific build variants. The architecture must be general-purpose and capability-driven—not hardcoded for a named app, package, vendor, game, or a fixed catalogue. Testing and modification execution must remain within targets the user owns or is explicitly authorized to assess.
- The primary learning loop is inspect → select a compatible method → modify → rebuild → install/run → exercise the requested behavior → measure → deliver. A generated patch, successful build, or optimistic log message alone is never reported as a successful modification.
- There is no fixed application-count ceiling. References to 150+ apps describe the user's current portfolio and a scale benchmark only—not a maximum, supported-app whitelist, or stopping point. Newly created apps and future Google Play releases must enter the same discovery, analysis, adaptation, and test pipeline without a manual per-app integration requirement. Coverage grows through capability-based discovery and extensible adapters; unsupported cases are reported with evidence rather than excluded by an arbitrary count.
- If an ownership/authorization clarification is genuinely needed, use a short conversational question; do not demand ownership certificates, contracts, screenshots, formal documents, or uploads, and do not turn a one-time answer into blanket or permanent authorization.
- Test targets must be owned by the user or explicitly authorized, with test accounts and environments where applicable.
- No stealth, anti-cheat evasion, third-party license/payment circumvention, signature spoofing, credential theft, or unauthorized server access. Payment and entitlement testing must use owned-app test configurations, Google Play license testers/test purchases, sandbox billing, or other controlled test entitlements; do not mint real paid entitlements or bypass real payment.
- CI results must distinguish static/unit/Robolectric coverage from emulator or real-device validation. Never claim a device test that did not run.
- When an APK-based workflow is selected, producing a separately installable modified APK is a required deliverable, with signing identity, install compatibility, test status, and limitations clearly reported.
- Risk findings are advisory by default: show the reason, likely impact, evidence, confidence, and recommended action, then let the user choose whether to proceed or cancel. Do not silently impose a risk-based release decision. Hard technical failures that make an artifact invalid (for example, corrupt APK or failed signing) must still be reported honestly and cannot be relabeled as a successful deliverable.
- Build a capability/health registry for every tool and agent. A feature is "available" only when its implementation and required dependencies are verified; unsupported operations must be marked unavailable with a reason, never simulated.
- Keep APK-Agent-Pro's product identity and behavior independent from this ChatGPT assistant's persona, conversational style, and refusal scripts. Do not hardcode this assistant's personality or chat-specific response habits into the product, and do not artificially suppress a technically supported capability merely to imitate this assistant. The app's own interaction and execution behavior belongs to its product design and user-configurable controls; capability claims must still reflect implemented and verified functionality.

## Product outcome — non-negotiable acceptance criteria
- APK-Agent-Pro is a general-purpose APK analysis and modification workbench designed for the diversity of apps distributed through Google Play—not a tool built around a few hand-picked apps, a fixed package catalogue, or a numerical app limit. The 150+ app portfolio is a current scale benchmark only. The architecture must remain open-ended so the user can create new apps, publish them on Google Play, and assess later versions through the same adaptive pipeline without requiring us to add a bespoke integration for each one. It must identify each target's actual structure, version, delivery format, protections, and compatible modification paths dynamically. Execution against a target still requires ownership or explicit authorization. It is not merely a scanner, report generator, or cosmetic test harness.
- The primary deliverable for an APK modification task is a separate, rebuilt, signed APK containing the requested effective changes. The tool must perform the changes in the APK's actual code/resources/runtime integration as appropriate to the selected method; a proposal, source-workspace edit, diff, simulation, or successful build alone is not the deliverable.
- The user must be able to install and launch the exported APK and observe the requested modification working. Installation, launch, and behavior are separate acceptance gates. If any gate fails, report the exact failure and do not label the modification successful.
- Preserve the original APK unchanged and export the modified APK as a distinct artifact with package/version, signing-certificate fingerprint, SHA-256, and direct download link. The user may compare original and modified builds independently in a separate environment.
- The modification engine must provide a reusable, app-agnostic framework that discovers target-specific structure and selects evidence-driven techniques across technically applicable APK layers. It must handle the range of Google Play app architectures and delivery layouts—including split APK sets, multidex, obfuscation, resources, and native libraries—without assuming one package layout or one patch method. App-specific adapters and generated change sets are produced from the inspected target/version, not manually hardcoded as the only path. Unsupported, protected, or incompatible targets must be reported honestly; broad ecosystem coverage is an engineering objective, not a claim that every app is automatically modifiable.
- Purchase and entitlement logic is a first-class, general-purpose analysis and modification domain across supported Google Play apps—not a Sandbox-only checkbox and not a package-specific feature. The engine must discover each app's purchase flow and enforcement design, then adapt its analysis and permitted modification strategy to that target/version. For owned/authorized targets, it must assess client-side trust, receipt and signature validation, replay/idempotency, duplicate processing, local-state tampering, user/product binding, grant/revocation behavior, and client/server enforcement. Where a weakness can be safely and lawfully demonstrated, it must produce a separate modified APK and verify the observable effect. This broad analysis capability must not be confused with permission to forge real Play purchases or grant unauthorized paid entitlements.
- The purchase-analysis engine must be reusable across different Google Play billing integrations and app-side entitlement implementations; it must not be limited to one developer's test harness or one fixed Sandbox flow. For execution, use authorized app-owned validation paths, test accounts, license testers, controlled backends, or other explicitly permitted environments. Do not build a general-purpose mechanism to forge live Google Play transactions, bypass real payment, steal entitlements, or obtain paid features without authorization.
- Reports and automated checks are supporting evidence for the installable modified-APK deliverable; they are not substitutes for it.

## Delivery sequence

### 0. P0 foundation — completed baseline, continue hardening
- Require explicit Android 13 emulator serials for ADB; never auto-select or reboot a physical device.
- Preserve every original class in the owning DEX when replacing an existing class; reject unsupported new-class allocation.
- Keep ordinary Egyptian-Arabic conversation separate from operational agent execution.
- Add end-to-end signed-APK reopen/verify coverage for multidex preservation and true ZIP alignment verification.
- Maintain deterministic builds, reproducible test inputs, structured logs, and per-session target/approval isolation.

### 1. Memory Lab — current implementation stage
- Typed exact, fuzzy, changed, unchanged, increased, and decreased scans.
- Stable offsets and region identity; typed alignment, overflow, and region-boundary checks.
- Numeric and byte-pattern reads/writes currently restricted to the internal 4KB sandbox arena.
- Next: add an explicitly scoped runtime test adapter for owned/authorized sample apps, with process/region identity checks, clear target confirmation, read/write audit records, and strict isolation. Do not silently expand the current synthetic arena into arbitrary-device or third-party process access.
- Snapshot comparisons, watch lists, tick mutation, and regression tests for float precision and invalid writes.
- Every memory operation must report the exact target, region, data type, before/after value, outcome, and whether the result was verified in a live authorized target or only in the internal sandbox.

### 2. APK Reverse Engineering & Adaptive Patch Generation Lab
- Generalized inspection for Google Play app delivery formats, including standalone APKs and complete split-APK sets; manifest, resources, DEX/multidex, Smali, native libraries, signing identity, app components, dynamic-feature relationships, and version/build fingerprints. Detect incomplete split sets and unsupported packaging instead of silently treating them as complete APKs.
- Trace selected code paths and app-side checks in owned/authorized targets; produce evidence-linked findings rather than guessing from names.
- Build an app-agnostic Adaptive Patch Generator for the Google Play ecosystem: accept the requested in-scope behavior and exact target/version; inspect the target's real code/resources/runtime structure; infer the relevant implementation path from evidence; generate a target-specific change set; validate compatibility and side effects; and apply it only after the requested operation is clear. The generator must not depend on a manually curated patch for every app or assume that the same patch works across apps.
- Keep reusable patch templates as optional accelerators, not as substitutes for target-specific analysis. Record when a template was used, adapted, or rejected.
- Class-preserving DEX merge and multidex entry retention; reject ambiguous or unsafe edits. Support resource/configuration edits and other modification methods only where compatibility is established.
- Patch history, source hashes, reversible change sets, and explicit target-ownership authorization.
- Rebuild, signing, certificate reporting, post-build APK verification, and a standalone modified APK artifact for APK-based workflows.
- Add archive safety limits: duplicate entry rejection, entry-count and decompressed-size ceilings, compression-ratio checks, path traversal protection, and bounded streaming instead of unbounded readBytes().
- Verify actual ZIP data alignment on the final APK; do not claim zipalign unless a real alignment operation and post-build verifier ran.
- Support actual code/resource/runtime modifications and export installable APKs for owned/authorized targets; do not reduce this lab to reports or simulated outcomes. Purchase/entitlement changes must be scoped to controlled app-owned demonstrations and must not enable fraudulent live purchases or unauthorized paid-entitlement grants.
- For purchase/entitlement logic in owned apps, provide offensive, target-specific analysis and modification attempts—not only passive checks or Sandbox smoke tests. Exercise receipt validation, replay/idempotency, duplicate grants, pending/cancelled/error states, local-state tampering, user/product binding, and client/server enforcement; where a weakness is demonstrated, build a separate modified APK for a controlled, observable proof of impact. Use test entitlements/test backends or app-owned controlled validation paths; do not mint unauthorized real paid entitlements or bypass live Google Play payment.

### 3. Multi-Method Modification & Runtime Lab
The application must not assume one modification technique fits every target. Inspect compatibility and select from these distinct methods:
- Direct APK modification: modify authorized code/resources/configuration, rebuild and sign a separate APK, then verify and exercise it.
- Analysis/runtime tooling: use the applicable APK, memory, instrumentation, and isolated-runtime tools for targets that are not suitable for static APK edits.
- Floating Mod Menu: optional small overlay icon that opens a simple list of ON/OFF switches. Each switch must invoke a real, preconfigured modification in an owned/authorized test target; it is only a toggle UI, not a monitoring dashboard. Support an in-app implementation or a separate overlay companion where Android permissions and target compatibility allow it.
- Record which methods are compatible, selected, unavailable, or rejected, and why. Do not present a cosmetic toggle as a working modification.
- Measure actual runtime outcomes: install, launch, key app flows, requested behavior, persistence after restart, crashes, and observed local/backend acceptance or rejection. Separate client-side behavior from server-side decisions.
- When a modification is requested, define an observable acceptance check before applying it. A change is successful only if the resulting app demonstrates the requested behavior, not merely because a file diff exists.
- Export a separately installable APK for the user to install and inspect whenever the workflow is APK-based. Include package name, version, signing certificate/fingerprint, artifact hash, install result, launch result, tested behavior, known limitations, and a direct artifact link.
- If the APK builds but fails to install, fails to launch, crashes, or launches without the requested change taking effect, mark the operation as failed/partially successful with the observed reason. Never claim "modified successfully" from build success alone.

### 4. Online Compatibility & Integrity Lab
- Compare original and modified builds against the original backend only for owned apps or explicitly authorized test accounts/environments.
- Inspect app-side integrity checks, signing/version compatibility, API contracts, TLS/connectivity failures, and server rejection telemetry.
- Record network metadata safely with credentials/tokens redacted.
- Produce before/after reports identifying the changed component and observable compatibility outcome.
- Do not conceal modifications from a service or defeat anti-cheat, licensing, payment, or server-side authorization controls.
- Clearly distinguish local-only changes from changes accepted by an authorized test backend; never imply that changing a client display value changed authoritative account balances or purchases.

### 5. Internet Resource, Skill & Patch Acquisition Lab
- Give the agents controlled outbound internet access for research and retrieval of files, skill/tool packages, reference assets, compatibility data, and patches needed for owned or explicitly authorized apps.
- Provide a resource-discovery pipeline: search trusted repositories/catalogues, compare versions and compatibility, inspect provenance and licensing, and retain the exact source URL and retrieval timestamp.
- Provide resumable, size-bounded downloads over HTTPS with redirect and host validation, caching, version pinning, SHA-256 verification, and signature verification where publishers provide signatures.
- Quarantine downloads before use. Apply archive/path-traversal and decompression-bomb limits, malware/content scanning where available, file-type validation, and dependency checks; never execute an untrusted package or script merely because it downloaded successfully.
- Stage approved resources in a managed local library with metadata, hashes, versions, dependency manifests, and rollback/removal support. Let the relevant agent request and use only the capabilities and files it needs.
- Support patch discovery and preparation for user-owned or explicitly authorized targets; inspect patch applicability against the exact app/version and produce a reversible change set. Do not fetch or apply patches intended to bypass third-party purchases, licensing, DRM, anti-cheat, or server authorization.
- Separate ordinary task execution autonomy from self-update approval; they are independent controls and must never be conflated.
- Ordinary task execution mode is selected by the user through a dedicated button beside the chat composer, with exactly two choices: **Ask before every operation** (show the next operation and wait for approval before performing it) or **Autonomous until task completion** (after the user gives a task, carry out its permitted sequence end-to-end without pausing for step-by-step approvals, then return a complete report). The selected mode applies to the requested app analysis/modification/build/test workflow and is visible/changeable by the user. It does not silently authorize self-updates, unrelated tasks, or out-of-scope operations.
- Self-update/tool-acquisition is always initiated by the user's conversational request (for example, asking the assistant to update itself). The assistant must first research and prepare a human-readable proposal listing each tool/dependency/file, current and proposed version, trusted source and provenance, why it is needed, compatibility, download size where known, permissions/risks, and expected changes. It must then wait for the user's natural-language approval or refusal in the conversation before downloading, installing, replacing, or executing newly acquired tools. The ordinary task-execution mode never bypasses this self-update approval gate.
- After approval, perform bounded downloads, integrity/signature and compatibility checks, quarantine and scan, staged installation, smoke tests, audit logging, and rollback preparation. Do not silently execute newly downloaded code. If verification fails, leave the prior working tool intact and report the failure.
- Keep separate audit records for task-operation approvals and self-update approvals. In either task mode, enforce non-bypassable safety gates for suspicious files, sensitive permissions/data, destructive or irreversible changes, and out-of-scope targets; explain hard stops clearly and keep a complete audit trail.
- Handle offline/no-network states honestly, show download progress and failure reasons, and never report a resource as available until integrity and compatibility checks pass.

### 6. Virtual Lab — VMOS / X8 Sandbox / Virtual Android research
- Study the public architecture and capabilities of VMOS, X8 Sandbox, and Virtual Android.
- Implement honest guest lifecycle/status, app isolation, snapshots, storage/network controls, and Android 13 compatibility where technically available.
- Clearly label unavailable virtualization, root, KVM, or guest capabilities; never simulate success.
- Integrate authorized app tests with the Online Compatibility & Integrity Lab and Multi-Method Modification Lab.
- Provide a repeatable test profile per target app/version so original and modified APKs can be compared under equivalent guest/device conditions.

### 7. Agent Coordinator and session isolation
- Route normal conversation directly; invoke agents only for explicit operational requests.
- Keep internal agent logs out of user-facing chat; coordinator owns final status and reports.
- Isolate workspaces, approvals, target scope, and execution logs per session.
- Implement the two-choice task-execution selector beside the chat composer and persist the user's selected task mode according to the app's session/settings design. The coordinator must honor **Ask before every operation** versus **Autonomous until task completion** for ordinary requested work, show progress while running, avoid unnecessary pauses in autonomous mode, and return a final evidence-based report.
- Keep self-update approval as a separate conversational workflow: request, proposal/report, explicit natural-language approval or refusal, then controlled update. Never infer self-update approval from the task-mode selector.
- Preserve recent context and Egyptian colloquial Arabic responses with explicit provider-consent boundaries.
- Give each tool/agent an explicit contract: inputs, supported targets, dependencies, output artifacts, validation method, failure states, and permissions. The coordinator must choose a compatible working tool rather than invoke every tool indiscriminately.
- Expose per-tool readiness and test status so the user can distinguish implemented, partially implemented, unavailable, and verified-working capabilities.

### 8. Batch Testing, Coverage & Performance Benchmark
- Add a batch queue for user-supplied Google Play APKs/split-APK sets across an open-ended and continuously growing portfolio. The user's current 150+ apps are a minimum scale benchmark, never a cap. The queue must accept newly developed apps and future Google Play releases without a fixed app-count limit or bespoke codebase/hand-authored patch catalogue per app. Maintain a per-target manifest of package, version, delivery format, hashes, authorization scope, detected architecture, compatible methods, test profile, requested operations, and results.
- Run analysis and compatible runtime tests independently per app; isolate failures so one broken target does not stop the entire batch.
- Produce per-app and aggregate reports: analyzable rate, test coverage, reproducible findings, successful authorized modifications, APK build rate, install rate, launch rate, behavior-verification rate, crash rate, false-positive rate, and skipped tests with reasons.
- Treat the user's aspirational "9 out of 10" target as a benchmark goal for eligible, supported test cases—not a promise that 90% of arbitrary apps can be modified or that every app contains an exploitable weakness. Publish numerator, denominator, exclusions, and confidence/coverage context.
- Add regression corpora and version-aware test cases so improvements can be measured across app updates without silently reusing stale patch assumptions.
- Support resumable batches, bounded concurrency, cancellation, per-app logs, and direct links to individual APK artifacts where generated.

### 9. Full validation and release
- Unit, Robolectric, integration, DEX/APK round-trip, signing, archive-safety, runtime-toggle, and regression suites.
- Emulator-backed tests where a verified emulator is actually available; add real-device testing only when an authorized device test is explicitly run.
- Validate the end-to-end APK deliverable: artifact exists and hash matches; package/version are correct; signature verifies; installation succeeds in the selected test environment; launch succeeds; and the requested behavior is observed.
- Present a risk/compatibility notice with evidence, impact, confidence, and recommended action. The user chooses whether to proceed with an artifact that has disclosed non-fatal risks or warnings.
- Keep hard technical failures separate from advisory risk decisions: invalid/corrupt artifacts and failed signing are not successful APK outputs, while non-fatal warnings are presented for the user's decision.
- Publish direct APK artifact links when available; retain workflow and commit links for every change.
