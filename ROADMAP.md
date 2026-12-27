# APK Agent Pro — Engineering Roadmap

## Scope and operating rules
- Android-native APK reverse engineering, authorized security testing, controlled modification, runtime experimentation, and virtual-environment research.
- The primary learning loop is inspect → select a compatible method → modify → rebuild → install/run → exercise the requested behavior → measure → deliver. A generated patch, successful build, or optimistic log message alone is never reported as a successful modification.
- Test targets must be owned by the user or explicitly authorized, with test accounts and environments where applicable.
- No stealth, anti-cheat evasion, third-party license/payment circumvention, signature spoofing, credential theft, or unauthorized server access. Payment and entitlement testing must use owned-app test configurations, Google Play license testers/test purchases, sandbox billing, or other controlled test entitlements; do not mint real paid entitlements or bypass real payment.
- CI results must distinguish static/unit/Robolectric coverage from emulator or real-device validation. Never claim a device test that did not run.
- When an APK-based workflow is selected, producing a separately installable modified APK is a required deliverable, with signing identity, install compatibility, test status, and limitations clearly reported.
- Risk findings are advisory by default: show the reason, likely impact, evidence, confidence, and recommended action, then let the user choose whether to proceed or cancel. Do not silently impose a risk-based release decision. Hard technical failures that make an artifact invalid (for example, corrupt APK or failed signing) must still be reported honestly and cannot be relabeled as a successful deliverable.
- Build a capability/health registry for every tool and agent. A feature is "available" only when its implementation and required dependencies are verified; unsupported operations must be marked unavailable with a reason, never simulated.

## Product outcome — non-negotiable acceptance criteria
- APK-Agent-Pro is an offensive APK analysis and modification workbench for apps the user owns or is explicitly authorized to assess. It is not merely a scanner, report generator, or cosmetic test harness.
- The primary deliverable for an APK modification task is a separate, rebuilt, signed APK containing the requested effective changes. The tool must perform the changes in the APK's actual code/resources/runtime integration as appropriate to the selected method; a proposal, source-workspace edit, diff, simulation, or successful build alone is not the deliverable.
- The user must be able to install and launch the exported APK and observe the requested modification working. Installation, launch, and behavior are separate acceptance gates. If any gate fails, report the exact failure and do not label the modification successful.
- Preserve the original APK unchanged and export the modified APK as a distinct artifact with package/version, signing-certificate fingerprint, SHA-256, and direct download link. The user may compare original and modified builds independently in a separate environment.
- The modification engine must support target-specific, evidence-driven techniques across the APK layers that are technically applicable, rather than limiting the product to fixed text replacements or a single patch catalogue. Unsupported or incompatible targets must be reported honestly.
- Purchase and entitlement security is a first-class offensive-modification objective, not a superficial Sandbox-only checkbox. For owned/authorized apps, the tool must analyze and attempt to demonstrate weaknesses in purchase flow and entitlement enforcement, including client-side trust, receipt validation, replay and duplicate processing, local-state tampering, user/product binding, and incorrect grant/revocation behavior. It must produce a modified APK for permitted controlled demonstrations and clearly show whether the requested behavior actually took effect.
- Purchase testing may use controlled test entitlements, test backends, license testers, and app-owned validation paths to prove flaws without creating unauthorized real-world charges, paid entitlements, or bypassing live Google Play payment. Do not build a general-purpose mechanism for fraudulent live purchases or entitlement theft.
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
- Structured APK inspection: manifest, resources, DEX/multidex, Smali, native libraries, signing identity, app component inventory, and version/build fingerprint.
- Trace selected code paths and app-side checks in owned/authorized targets; produce evidence-linked findings rather than guessing from names.
- Replace dependence on a fixed patch catalogue as the sole patching strategy with an adaptive Patch Generator: take the user's requested, in-scope change plus the exact target/version; inspect relevant code/resources; propose a target-specific change set; validate applicability; and apply it only after the requested operation is clear.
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
- Add a global autonomy preference shared by all agents: **Automatic execution** (continue through permitted search, download, verification, staging, and low-risk use without asking at every step) or **Ask at each stage** (present the proposed action, source, file, and expected effect, then wait for the user's approval).
- In either mode, enforce non-bypassable safety gates for suspicious files, untrusted executable code, sensitive permissions/data, destructive or irreversible changes, and out-of-scope targets; require explicit approval where appropriate and keep a complete audit trail.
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
- Preserve recent context and Egyptian colloquial Arabic responses with explicit provider-consent boundaries.
- Give each tool/agent an explicit contract: inputs, supported targets, dependencies, output artifacts, validation method, failure states, and permissions. The coordinator must choose a compatible working tool rather than invoke every tool indiscriminately.
- Expose per-tool readiness and test status so the user can distinguish implemented, partially implemented, unavailable, and verified-working capabilities.

### 8. Batch Testing, Coverage & Performance Benchmark
- Add a batch queue for a user-supplied collection of owned/authorized APKs, including the user's intended portfolio of 150+ apps/games. Maintain a per-app manifest of package, version, hash, authorization scope, test profile, requested checks, and results.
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
