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



## Binding project guardrails — apply to every stage

These rules take precedence over convenience, shortcuts, and CI implementation details. They are permanent project constraints unless the user explicitly changes them.

- **Branch and repository scope:** perform project work only in `work/p0-memory-guest-safety`. Never commit, merge, cherry-pick, or push project changes to `main`. Do not modify unrelated repositories or branches.
- **Protected project areas:** do not touch `twin-city/imperial-visual-prototype` or `EquipmentVisualManager.gd`. Do not introduce Firebase or Google services integration, and never add or require `google-services.json`. Do not remove AndroidX, Android SDK, or required platform dependencies to make a build pass.
- **Workflow source-of-truth:** retain the established CI model: the workflow checks out the committed source, applies only its intended test/build preparation, builds and tests, and uploads evidence/artifacts. **Do not add Git Push or source-commit operations inside GitHub Actions.** Do not make the workflow push its own source/workflow changes back to the repository. Source changes are committed separately through the approved repository workflow.
- **Successful baseline protection:** every new implementation commit must be based on the latest verified successful commit. Do not rewrite or amend a successful baseline, and do not bundle unrelated tools into an existing successful commit. Each independently deliverable tool or bounded sub-tool gets its own commit and validation run.
- **No false green:** never weaken, delete, skip, mock, or suppress tests, warnings, or errors merely to obtain a successful run. Fix the root cause; remove code only when it is genuinely obsolete and prove that removal is safe. A successful workflow does not make its warnings irrelevant. Report unresolved warnings and distinguish build, unit, instrumentation, emulator, device, install, launch, and behavior results.
- **No simulated capabilities:** do not mark a tool, runtime, virtualization feature, target connection, APK modification, or behavior as working unless the real implementation and its acceptance test prove it. Clearly label partial, unavailable, unsupported, and not-yet-tested capabilities.
- **No speculative naming or architecture:** use actual names and registration patterns from the current source. If a product-level choice changes user-visible behavior, permissions, architecture, or workflow, explain the alternatives and wait for the user's decision. For routine implementation details, choose the compatible option and document it.
- **No premature phases:** complete and verify the application-stage tools and their dependencies before starting P0 completion. P0 hardening is Stage 9 below. Assistant-to-tool operational integration is Stage 10 and must remain postponed until Stage 9 is complete.
- **Preserve existing work:** keep all already implemented tools and their useful functionality. Extend or complete them; do not replace working implementations with stubs, rebuild them unnecessarily, or remove capabilities merely because they are not part of the next stage.
- **Original artifacts:** preserve original APK/source archives and inputs unchanged. Modified APKs and generated outputs must be separate, identifiable artifacts.
- **User authorization:** operate only on apps and targets the user owns or is explicitly authorized to assess. No payment, entitlement, license, DRM, anti-cheat, credential, or server-authorization circumvention.

## Authoritative ten-stage execution plan

The following is the only implementation order. The detailed capability specifications later in this file remain binding technical requirements, but their older grouping does not override this stage order. Every stage/sub-tool must be reviewed before implementation, tested against its acceptance criteria, committed independently, and treated as complete only after evidence is available.

### Stage 1 — Canonical source materialization and app-source validation
- Run `materialize_source.sh` from the repository root and establish the canonical `app-source` tree used by the application and CI.
- Preserve the original source ZIP/archive; do not delete or replace it as a side effect of materialization.
- Commit the materialized source, required workflow/source-preparation changes, and script changes together only when they form the single Stage 1 deliverable. Keep the workflow free of Git Push/source-commit steps.
- Build and run the Binder/source validation against `app-source`, proving CI is building the canonical source rather than an accidental or stale copy.
- **Acceptance:** source materialization is reproducible; canonical source is present; Binder tests pass; original archive remains intact; build/test evidence identifies the exact source revision.

### Stage 2 — Isolated demonstration app and real Smali modification
- Create or retain a small, purpose-built demonstration app owned by the project. Keep its original APK unchanged.
- Have APK-Agent-Pro inspect the demo, locate a known text value in Smali, prepare a precise change, and show the before/after diff.
- Rebuild and sign a separate modified APK using the supported toolchain.
- Run an emulator-backed test that installs/opens the modified demo and verifies the changed text is actually visible or otherwise observable in the app.
- **Acceptance:** test evidence proves the original remains unchanged and the separately built APK contains and displays the requested text change. A successful assembly/build alone is insufficient.

### Stage 3 — Android installation, launch, and APK identity verification
- Add the user-facing install action using Android's official package-installer/consent flow; never silently bypass Android confirmation.
- Add a separate open/launch action for the installed package and report actual launch results.
- Produce a result record containing package name, version name/code, signing-certificate identity/fingerprint, APK SHA-256, install result, launch result, and exact failure details.
- Keep install, launch, and requested-behavior verification as separate gates.
- **Acceptance:** instrumentation or emulator evidence proves successful install and launch for the demo APK; denied, incompatible, signature-mismatched, and failed operations expose their real platform error rather than a generic success/failure label.

### Stage 4 — APK resources, manifest, archive safety, and Resource Doctor completion
- Support evidence-based edits to resources, resource values, XML, and AndroidManifest data in an isolated copy, followed by rebuild, signing, and post-build verification.
- Complete and verify Resource Doctor's resource-table decoding, resource inventory, search, reference graph, directory view, malformed-table handling, and bounded archive handling.
- Retain APK Analysis and DEX Integrity Audit capabilities; do not replace them with report-only placeholders.
- Enforce duplicate-entry detection, bounded entry counts and decompressed sizes, compression-ratio limits, path-traversal protection, and safe streaming.
- Verify that resource/manifest changes survive packaging and appear in the installed demonstration app.
- **Acceptance:** tests cover resource-table variants and malformed inputs; a controlled resource/manifest change is visible after installation; invalid archives are rejected with a precise reason.

### Stage 5 — Split APK sets, multidex discovery, and class-preserving DEX operations
- Complete SplitApkSetInspector integration for base plus configuration/feature splits, including package/version/signing consistency, duplicate split names, unreadable files, and incomplete/unsupported set reporting.
- Search for a requested class or symbol across every DEX file automatically; do not assume `classes.dex` is the only DEX.
- Preserve all untouched classes in their owning DEX when replacing an existing class. Reject unsupported new-class allocation and ambiguous placement rather than silently dropping classes.
- Verify split-set signing, rebuild, installation, and launch as a group where the platform/test environment supports it.
- **Acceptance:** a purpose-built split demo with multiple DEX files proves class discovery across DEX boundaries, set validation, preservation of untouched classes, and install/launch behavior. Unsupported cases are reported explicitly.

### Stage 6 — Evidence-based code selection, change planning, and reversible patch proposals
- Given a user request, inspect the exact authorized app/version and trace the relevant code/resource/runtime path. Every proposed target must be linked to concrete evidence (class/method/resource, call path, condition, or test observation).
- Present the candidate location, reasoning, confidence, expected effect, risks, and exact diff/change plan before applying it. Do not guess from class names or apply a generic patch solely because a template exists.
- If evidence is insufficient or multiple candidates remain ambiguous, report that the tool cannot identify a safe target and ask a focused question where needed.
- Keep changes reversible with original hashes, backups/change sets, precondition rechecks, rollback, and a clear audit trail.
- Validate candidate selection on at least two different owned demonstration apps and include a negative case where the correct result is “cannot determine.”
- This stage may use existing patch facilities where their verified contracts fit, but **the full Plan Zero/Patch Engine review and hardening remains in Stage 9**; do not pull that deferred review forward.
- **Acceptance:** both positive demos identify the correct evidence-backed target and produce a reviewable diff; the negative demo refuses to invent a target; rollback restores the original state.

### Stage 7 — Memory Lab completion for owned test targets
- Finish the Memory Lab as a real, user-accessible tool, not only a synthetic in-process sandbox or an isolated Binder test.
- Complete the UI flow to select/connect an explicitly authorized test target, confirm target/process/region identity, inspect supported named values, perform permitted typed operations, reconnect safely, and report target lifecycle/timeouts.
- Persist an auditable record for every operation, including target identity, region/value identifier, type, before/after values where applicable, timestamp, requested action, approval/scope, result, and verification level. Provide a way to inspect/export the durable history.
- Complete target disconnect/reconnect, stale identity, permission denial, invalid type/range, timeout, target death, and recovery tests.
- Retain the internal 4KB sandbox and synthetic cross-app Binder target as controlled test fixtures. Do not expand this into arbitrary third-party process memory access.
- **Acceptance:** UI-driven tests prove authorized target connection and named-value operations; audit records survive app restart and can be reviewed; unauthorized/mismatched targets are rejected; no test relies on arbitrary process access.

### Stage 8 — Remaining application tools, local intelligence, and scale validation
Each independently deliverable item in this stage must have its own review, implementation commit, workflow run, and acceptance evidence. Do not combine unrelated items into one bulk commit merely because they share this stage.

1. **Trusted tool/resource acquisition:** discover tools, dependencies, skills, reference assets, and patches from trusted sources; show provenance, license, version, compatibility, size, and permissions; require explicit user approval before acquisition or installation; use bounded resumable downloads, SHA-256/signature checks, quarantine, scanning, and rollback. Never silently execute downloaded code.
2. **Local model runtime:** integrate a real Android-compatible local LLM with model manager, quantized model support, hardware/memory profiles, integrity checks, actual inference smoke tests, cancellation, and honest capability reporting. Do not substitute canned responses or a scripted chatbot.
3. **Local voice:** add genuine local speech-to-text and text-to-speech where supported, including Arabic support where the selected engine/model supports it. Verify airplane-mode use after assets are installed; do not silently fall back to cloud speech.
4. **Floating tool/mod menu:** implement the optional floating icon and simple ON/OFF controls only for real, preconfigured, authorized operations. Verify each toggle's effect; a cosmetic switch is not a working feature.
5. **Virtual Lab:** research and implement genuine VMOS/X8/Virtual Android guest capabilities where technically available, including lifecycle, isolation, snapshots, storage/network controls, and Android 13 compatibility. Mark unavailable capabilities honestly; never simulate a guest or KVM result.
6. **Online compatibility and integrity:** verify authorized app/backend compatibility, signing/version/API/TLS/connectivity behavior, and server acceptance/rejection using controlled accounts/environments. Redact secrets and do not evade integrity, anti-cheat, payment, or server controls.
7. **Batch testing and performance:** add resumable, isolated batch queues with bounded concurrency, per-target evidence, coverage, build/install/launch/behavior/crash metrics, regression corpora, and individual artifact links. The 150+ portfolio is a minimum scale benchmark, not a ceiling or a promise of universal modifiability.
8. **Remaining dependency/tool health:** complete capability and dependency checks for every tool, distinguish offline-ready/local/network/remote requirements, fix root causes of relevant warnings, and expose implemented/partial/unavailable/verified states.

**Stage 8 acceptance:** each sub-tool passes its own real functional tests and is committed independently. The aggregate stage is not complete while any required sub-tool is only a plan, stub, simulated result, or unverified dependency.

### Stage 9 — Plan Zero / P0 completion and full execution-safety hardening
- Only begin after Stages 1–8 and their required tools are complete and verified.
- Review and finish the entire P0 foundation: explicit Android 13 emulator serial selection, safe device targeting, DEX preservation, Arabic conversation/execution separation, ZIP alignment, deterministic builds, session/target/approval isolation, and all remaining baseline gaps.
- Review and harden Patch Engine and all privileged execution boundaries here, not during earlier tool stages. Verify exact-match/precondition/hash checks, diff preview, backup, rollback, target scope, approval enforcement, and failure recovery.
- Complete the approval/control plane and session isolation tests. No privileged or destructive operation may execute without its required approval and scope.
- Resolve or explicitly document all warnings and dependency diagnostics; do not suppress them or delete required platform libraries to get a green build.
- **Acceptance:** tests prove no unauthorized operation executes, no target/session state leaks, DEX classes are preserved, final APK alignment is genuinely verified, and recovery/rollback works after injected failures.

### Stage 10 — Real assistant-to-tool integration and end-to-end delivery
- Begin only after Stage 9 is complete. Connect the assistant/coordinator to the finished tools through explicit typed contracts, readiness checks, permissions, and verified result schemas.
- Keep normal conversation separate from operational execution. The user-facing task mode has exactly two choices: **Ask before every operation** and **Autonomous until task completion**. Self-update/tool acquisition remains a separate approval workflow and is never authorized by task mode.
- Route requests only to compatible, verified tools; enforce ownership/authorization, session isolation, operation approvals, audit records, cancellation, rollback, and hard safety gates in every mode.
- Test real multi-step requests from Egyptian colloquial Arabic through inspection, evidence-backed planning, user approval, modification, rebuild, signing, installation, launch, requested-behavior verification, and final artifact/report delivery.
- **Acceptance:** end-to-end tests prove the assistant invokes real tools, every operation passes the control plane, the resulting modified APK is separately installable and verified, and all failures are reported honestly.

## Product outcome — non-negotiable acceptance criteria
- APK-Agent-Pro is a general-purpose APK analysis and modification workbench designed for the diversity of apps distributed through Google Play—not a tool built around a few hand-picked apps, a fixed package catalogue, or a numerical app limit. The 150+ app portfolio is a current scale benchmark only. The architecture must remain open-ended so the user can create new apps, publish them on Google Play, and assess later versions through the same adaptive pipeline without requiring us to add a bespoke integration for each one. It must identify each target's actual structure, version, delivery format, protections, and compatible modification paths dynamically. Execution against a target still requires ownership or explicit authorization. It is not merely a scanner, report generator, or cosmetic test harness.
- The primary deliverable for an APK modification task is a separate, rebuilt, signed APK containing the requested effective changes. The tool must perform the changes in the APK's actual code/resources/runtime integration as appropriate to the selected method; a proposal, source-workspace edit, diff, simulation, or successful build alone is not the deliverable.
- The user must be able to install and launch the exported APK and observe the requested modification working. Installation, launch, and behavior are separate acceptance gates. If any gate fails, report the exact failure and do not label the modification successful.
- Preserve the original APK unchanged and export the modified APK as a distinct artifact with package/version, signing-certificate fingerprint, SHA-256, and direct download link. The user may compare original and modified builds independently in a separate environment.
- The modification engine must provide a reusable, app-agnostic framework that discovers target-specific structure and selects evidence-driven techniques across technically applicable APK layers. It must handle the range of Google Play app architectures and delivery layouts—including split APK sets, multidex, obfuscation, resources, and native libraries—without assuming one package layout or one patch method. App-specific adapters and generated change sets are produced from the inspected target/version, not manually hardcoded as the only path. Unsupported, protected, or incompatible targets must be reported honestly; broad ecosystem coverage is an engineering objective, not a claim that every app is automatically modifiable.
- Purchase and entitlement logic is a first-class, general-purpose analysis and modification domain across supported Google Play apps—not a Sandbox-only checkbox and not a package-specific feature. The engine must discover each app's purchase flow and enforcement design, then adapt its analysis and permitted modification strategy to that target/version. For owned/authorized targets, it must assess client-side trust, receipt and signature validation, replay/idempotency, duplicate processing, local-state tampering, user/product binding, grant/revocation behavior, and client/server enforcement. Where a weakness can be safely and lawfully demonstrated, it must produce a separate modified APK and verify the observable effect. This broad analysis capability must not be confused with permission to forge real Play purchases or grant unauthorized paid entitlements.
- The purchase-analysis engine must be reusable across different Google Play billing integrations and app-side entitlement implementations; it must not be limited to one developer's test harness or one fixed Sandbox flow. For execution, use authorized app-owned validation paths, test accounts, license testers, controlled backends, or other explicitly permitted environments. Do not build a general-purpose mechanism to forge live Google Play transactions, bypass real payment, steal entitlements, or obtain paid features without authorization.
- Reports and automated checks are supporting evidence for the installable modified-APK deliverable; they are not substitutes for it.

## Detailed capability specifications retained from the original roadmap

The following sections preserve the original technical requirements and acceptance details. They are capability specifications, not a second execution schedule; the authoritative implementation order is Stages 1–10 above.

### Retained capability specification — P0 foundation — completed baseline, continue hardening
- Require explicit Android 13 emulator serials for ADB; never auto-select or reboot a physical device.
- Preserve every original class in the owning DEX when replacing an existing class; reject unsupported new-class allocation.
- Keep ordinary Egyptian-Arabic conversation separate from operational agent execution.
- Add end-to-end signed-APK reopen/verify coverage for multidex preservation and true ZIP alignment verification.
- Maintain deterministic builds, reproducible test inputs, structured logs, and per-session target/approval isolation.

### Retained capability specification — Memory Lab — current implementation stage
- Typed exact, fuzzy, changed, unchanged, increased, and decreased scans.
- Stable offsets and region identity; typed alignment, overflow, and region-boundary checks.
- Numeric and byte-pattern reads/writes currently restricted to the internal 4KB sandbox arena.
- Next: add an explicitly scoped runtime test adapter for owned/authorized sample apps, with process/region identity checks, clear target confirmation, read/write audit records, and strict isolation. Do not silently expand the current synthetic arena into arbitrary-device or third-party process access.
- Snapshot comparisons, watch lists, tick mutation, and regression tests for float precision and invalid writes.
- Every memory operation must report the exact target, region, data type, before/after value, outcome, and whether the result was verified in a live authorized target or only in the internal sandbox.

### Retained capability specification — APK Reverse Engineering & Adaptive Patch Generation Lab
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

### Retained capability specification — Multi-Method Modification & Runtime Lab
The application must not assume one modification technique fits every target. Inspect compatibility and select from these distinct methods:
- Direct APK modification: modify authorized code/resources/configuration, rebuild and sign a separate APK, then verify and exercise it.
- Analysis/runtime tooling: use the applicable APK, memory, instrumentation, and isolated-runtime tools for targets that are not suitable for static APK edits.
- Floating Mod Menu: optional small overlay icon that opens a simple list of ON/OFF switches. Each switch must invoke a real, preconfigured modification in an owned/authorized test target; it is only a toggle UI, not a monitoring dashboard. Support an in-app implementation or a separate overlay companion where Android permissions and target compatibility allow it.
- Record which methods are compatible, selected, unavailable, or rejected, and why. Do not present a cosmetic toggle as a working modification.
- Measure actual runtime outcomes: install, launch, key app flows, requested behavior, persistence after restart, crashes, and observed local/backend acceptance or rejection. Separate client-side behavior from server-side decisions.
- When a modification is requested, define an observable acceptance check before applying it. A change is successful only if the resulting app demonstrates the requested behavior, not merely because a file diff exists.
- Export a separately installable APK for the user to install and inspect whenever the workflow is APK-based. Include package name, version, signing certificate/fingerprint, artifact hash, install result, launch result, tested behavior, known limitations, and a direct artifact link.
- If the APK builds but fails to install, fails to launch, crashes, or launches without the requested change taking effect, mark the operation as failed/partially successful with the observed reason. Never claim "modified successfully" from build success alone.

### Retained capability specification — Online Compatibility & Integrity Lab
- Compare original and modified builds against the original backend only for owned apps or explicitly authorized test accounts/environments.
- Inspect app-side integrity checks, signing/version compatibility, API contracts, TLS/connectivity failures, and server rejection telemetry.
- Record network metadata safely with credentials/tokens redacted.
- Produce before/after reports identifying the changed component and observable compatibility outcome.
- Do not conceal modifications from a service or defeat anti-cheat, licensing, payment, or server-side authorization controls.
- Clearly distinguish local-only changes from changes accepted by an authorized test backend; never imply that changing a client display value changed authoritative account balances or purchases.

### Retained capability specification — Internet Resource, Skill & Patch Acquisition Lab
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

### Retained capability specification — Virtual Lab — VMOS / X8 Sandbox / Virtual Android research
- Study the public architecture and capabilities of VMOS, X8 Sandbox, and Virtual Android.
- Implement honest guest lifecycle/status, app isolation, snapshots, storage/network controls, and Android 13 compatibility where technically available.
- Clearly label unavailable virtualization, root, KVM, or guest capabilities; never simulate success.
- Integrate authorized app tests with the Online Compatibility & Integrity Lab and Multi-Method Modification Lab.
- Provide a repeatable test profile per target app/version so original and modified APKs can be compared under equivalent guest/device conditions.

### Retained capability specification — Agent Coordinator and session isolation
- Route normal conversation directly; invoke agents only for explicit operational requests.
- Keep internal agent logs out of user-facing chat; coordinator owns final status and reports.
- Isolate workspaces, approvals, target scope, and execution logs per session.
- Implement the two-choice task-execution selector beside the chat composer and persist the user's selected task mode according to the app's session/settings design. The coordinator must honor **Ask before every operation** versus **Autonomous until task completion** for ordinary requested work, show progress while running, avoid unnecessary pauses in autonomous mode, and return a final evidence-based report.
- Keep self-update approval as a separate conversational workflow: request, proposal/report, explicit natural-language approval or refusal, then controlled update. Never infer self-update approval from the task-mode selector.
- Preserve recent context and Egyptian colloquial Arabic responses with explicit provider-consent boundaries.
- Give each tool/agent an explicit contract: inputs, supported targets, dependencies, output artifacts, validation method, failure states, and permissions. The coordinator must choose a compatible working tool rather than invoke every tool indiscriminately.
- Expose per-tool readiness and test status so the user can distinguish implemented, partially implemented, unavailable, and verified-working capabilities.

### Retained capability specification — Batch Testing, Coverage & Performance Benchmark
- Add a batch queue for user-supplied Google Play APKs/split-APK sets across an open-ended and continuously growing portfolio. The user's current 150+ apps are a minimum scale benchmark, never a cap. The queue must accept newly developed apps and future Google Play releases without a fixed app-count limit or bespoke codebase/hand-authored patch catalogue per app. Maintain a per-target manifest of package, version, delivery format, hashes, authorization scope, detected architecture, compatible methods, test profile, requested operations, and results.
- Run analysis and compatible runtime tests independently per app; isolate failures so one broken target does not stop the entire batch.
- Produce per-app and aggregate reports: analyzable rate, test coverage, reproducible findings, successful authorized modifications, APK build rate, install rate, launch rate, behavior-verification rate, crash rate, false-positive rate, and skipped tests with reasons.
- Treat the user's aspirational "9 out of 10" target as a benchmark goal for eligible, supported test cases—not a promise that 90% of arbitrary apps can be modified or that every app contains an exploitable weakness. Publish numerator, denominator, exclusions, and confidence/coverage context.
- Add regression corpora and version-aware test cases so improvements can be measured across app updates without silently reusing stale patch assumptions.
- Support resumable batches, bounded concurrency, cancellation, per-app logs, and direct links to individual APK artifacts where generated.

### Retained capability specification — Full validation and release
- Unit, Robolectric, integration, DEX/APK round-trip, signing, archive-safety, runtime-toggle, and regression suites.
- Emulator-backed tests where a verified emulator is actually available; add real-device testing only when an authorized device test is explicitly run.
- Validate the end-to-end APK deliverable: artifact exists and hash matches; package/version are correct; signature verifies; installation succeeds in the selected test environment; launch succeeds; and the requested behavior is observed.
- Present a risk/compatibility notice with evidence, impact, confidence, and recommended action. The user chooses whether to proceed with an artifact that has disclosed non-fatal risks or warnings.
- Keep hard technical failures separate from advisory risk decisions: invalid/corrupt artifacts and failed signing are not successful APK outputs, while non-fatal warnings are presented for the user's decision.
- Publish direct APK artifact links when available; retain workflow and commit links for every change.


### Retained capability specification — Provider-Independent Local Intelligence Runtime
- Make an actual local language model a first-class execution option, so APK-Agent-Pro remains useful when no provider API key is configured and when the device has no internet connection. "No provider" must never mean a scripted chatbot, canned responses, or a UI-only offline mode.
- Add a provider-neutral model/runtime interface with three explicit operating modes: **Local only** (on-device model, no provider calls), **Connected provider** (user-configured API), and **Hybrid** (local-first with provider use only when enabled and permitted). Show the active mode and model/provider clearly; never silently send project files, prompts, or code to an external provider.
- Integrate a real Android-compatible local inference backend (evaluate llama.cpp/GGUF and other maintained Android runtimes against APK-Agent-Pro's min-SDK, ABI, licensing, memory, and performance requirements). Support quantized models, streaming token output, cancellation, context limits, and model capability metadata. Keep the backend replaceable rather than binding the product to one model vendor.
- Provide a model manager for bundled or user-downloaded models: trusted source/provenance, model card and license, exact version, file size, required RAM/storage, SHA-256 verification, resumable bounded download, storage checks, safe deletion, and clear first-run setup. A model is not "installed" or "ready" until integrity and a real inference smoke test pass.
- Establish device-tier profiles and honest capability gates. On constrained Android devices, prefer small quantized models and bounded context; explain when code generation, long-context repository analysis, or multi-step planning may be slower or unavailable. Do not claim parity with a large hosted model. Allow heavier inference on a connected provider only when the user has enabled that mode.
- Give the local assistant genuine task capabilities through a tool-calling/agent loop: understand the user's request, ask a focused clarification when essential, inspect authorized project files, search symbols and dependencies, plan changes, generate code and reversible patches, run available static checks/tests/builds, inspect failures, iterate within configured limits, and produce evidence-based reports. The model proposes tool calls; deterministic application services validate arguments, scope, permissions, and results.
- Connect the local agent to the existing APK analysis, Adaptive Patch Generator, rebuild/sign/verify, Memory Lab, resource library, and test workflow through explicit typed tool contracts. Each tool must declare whether it works fully offline, needs a local dependency, needs network access, or requires a remote CI/device service. The coordinator must not pretend an unavailable tool ran.
- Separate model reasoning from privileged execution. The model must not directly execute arbitrary shell commands or bypass the approval/control plane. Apply existing per-operation approvals, target ownership/authorization checks, session isolation, self-update approval, audit records, rollback, and hard safety gates identically in Local, Connected, and Hybrid modes.
- Keep conversation state and project context locally where feasible, with user-visible controls for retention, deletion, and export. Keep API credentials in secure Android storage; never place provider secrets in prompts, logs, generated patches, or model files.
- Add deterministic fallback behavior when a model is missing, too large, unsupported, or fails to load: explain the exact blocker and retain access to non-AI deterministic tools where possible. Never label rule-based fallback as local AI.
- Make connectivity user-controlled rather than a prerequisite: the app must continue to offer its local assistant when the internet is unavailable, and it must not disable networking by default. Provide an explicit, visible **Online** / **Offline** choice. Online mode may use internet research, downloads, documentation, and optional configured providers; if no API key is configured, it must transparently use the local model instead of blocking the chat or demanding credentials. Offline mode must make no network/provider requests and must continue using the installed local model and locally available tools.
- Support real two-way voice conversation in both modes: local speech-to-text for microphone input and local text-to-speech for spoken replies, including Arabic support where the selected on-device engines/models support it. Voice must remain usable in airplane mode after required speech assets are installed; do not silently fall back to a cloud speech API. Provide text chat as a complete alternative, microphone permission handling, visible listening/speaking states, cancellation, and clear diagnostics when a local speech model is missing or unsupported.
- Define offline task capability by installed local dependencies, not by the presence of a network indicator. The assistant should be able to inspect local APK/project files, search local code, plan changes, generate and apply approved reversible patches, run locally installed analyzers/build tools/tests, and report results without internet. Tasks requiring a fresh download, remote documentation, cloud CI, remote build workers, online services, or unavailable device/emulator infrastructure must be marked as network-dependent and queued or explained—not faked as completed.
- On first setup while online, let the user optionally download and verify the local language and speech models plus required toolchains. After setup, retain the verified assets for offline use; show their storage footprint, model/runtime readiness, supported languages, and which agent tools are offline-ready. Do not require an API key, account subscription, or live provider connection for baseline local chat and locally executable coding tasks.
- Keep Online mode fully connected when the user wants it: do not force airplane mode or turn off connectivity merely because the local model is selected. Local-only inference and network availability are separate controls; in Online mode the user may still use browser/download capabilities while choosing not to send prompts or files to a provider.
- Define acceptance tests for airplane-mode conversation, real local inference, Arabic/English instruction handling, repository/file inspection, patch generation, approval enforcement, offline-available checks/builds, low-memory recovery, model corruption, cancellation, and no-network tool reporting. Verify on representative low-, mid-, and high-memory Android devices; publish model size, peak RAM, latency, battery impact, and tested task success rates.
- Treat local model execution and offline tool availability as separate capabilities: a local model can reason without internet, but downloads, remote CI, online research, cloud builds, and services requiring external backends remain unavailable offline unless their required assets and execution tools are already present locally.
