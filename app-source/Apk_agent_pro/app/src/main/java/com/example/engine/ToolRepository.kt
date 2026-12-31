package com.example.engine

import com.example.domain.model.CapabilityClass

enum class ToolInstallStatus {
    DISCOVERED,
    DOWNLOADED,
    VERIFIED,
    INSTALLED,
    INTEGRATED,
    TESTED,
    ENABLED,
    TEST_ONLY,
    HOST_ONLY,
    NOT_AVAILABLE,
    NOT_BUNDLED,
    BLOCKED,
    FAILED
}

data class RepoToolEntry(
    val id: String,
    val name: String,
    val version: String,
    val license: String,
    val status: ToolInstallStatus,
    val capabilityClass: CapabilityClass,
    val supportedAbis: String,
    val minSdk: Int,
    val integrityNote: String,
    val compatible: Boolean,
    val officialSource: String = "",
    val sha256: String = "UNAVAILABLE",
    val testStatus: String = "NOT TESTED"
)

data class SkillIntegrationCheck(
    val allowed: Boolean,
    val reason: String
)

/**
 * Sections 19, 20, 21 & 22: Open-Source Tool Repository & Controlled Skills Verification Gate.
 * Separates DISCOVERED/DOWNLOADED/VERIFIED/INSTALLED/INTEGRATED/TESTED/ENABLED/BLOCKED states.
 * Zero proprietary GameGuardian / Lucky Patcher / cracked tools are bundled or allowed.
 */
object ToolRepository {

    private val approvedLicenses = setOf("Apache-2.0", "MIT", "BSD-3-Clause", "BSD-2-Clause")
    private val prohibitedCapabilities = setOf(
        "third_party_payment_bypass", "license_circumvention", "signature_spoofing",
        "credential_theft", "anti_cheat_evasion", "unauthorized_memory_write"
    )
    private val targetBoundCapabilities = setOf(
        "memory_write", "runtime_instrumentation", "apk_repackaging", "smali_modification"
    )

    fun catalog(
        apksigReady: Boolean,
        hostAapt2: Boolean,
        hostD8: Boolean,
        hostZipalign: Boolean,
        smaliReady: Boolean = DexSmaliEngine.isAvailable(),
        bundletoolCached: Boolean = EngineRegistry.findCachedBundletool() != null
    ): List<RepoToolEntry> = listOf(
        RepoToolEntry(
            id = "resource_doctor",
            name = "APK Agent Pro Resource Doctor",
            version = "1.0.0",
            license = "Apache-2.0",
            status = ToolInstallStatus.ENABLED,
            capabilityClass = CapabilityClass.A_APK_INTERNAL,
            supportedAbis = "Pure Kotlin/JVM (All ABIs)",
            minSdk = 26,
            integrityNote = "Built-in read-only resources.arsc decoder with chunk, string-pool, type, value and reference validation.",
            compatible = true,
            officialSource = "Built-in (APK Agent Pro)",
            sha256 = "Built-in",
            testStatus = "INTEGRATED"
        ),
        RepoToolEntry(
            id = "apksig",
            name = "Google apksig",
            version = "9.1.1",
            license = "Apache-2.0",
            status = if (apksigReady) ToolInstallStatus.ENABLED else ToolInstallStatus.BLOCKED,
            capabilityClass = CapabilityClass.A_APK_INTERNAL,
            supportedAbis = "Pure Java (All ABIs)",
            minSdk = 26,
            integrityNote = "Integrated in APK; signs/verifies v1/v2/v3 with authorized user keystore.",
            compatible = apksigReady,
            officialSource = "https://android.googlesource.com/platform/tools/apksig",
            sha256 = EngineRegistry.SHA256_APKSIG_9_1_1,
            testStatus = if (apksigReady) "PASS" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "smali_dexlib2",
            name = "Google smali-dexlib2",
            version = "3.0.9",
            license = "BSD-3-Clause",
            status = if (smaliReady) ToolInstallStatus.ENABLED else ToolInstallStatus.BLOCKED,
            capabilityClass = CapabilityClass.A_APK_INTERNAL,
            supportedAbis = "Pure Java (All ABIs)",
            minSdk = 26,
            integrityNote = "Integrated in APK; parses & validates real DEX bytecode classes/methods/fields.",
            compatible = smaliReady,
            officialSource = "https://github.com/google/smali",
            sha256 = EngineRegistry.SHA256_SMALI_DEXLIB2_3_0_9,
            testStatus = if (smaliReady) "INTEGRATED" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "smali_baksmali",
            name = "Google smali-baksmali",
            version = "3.0.9",
            license = "BSD-3-Clause",
            status = if (smaliReady) ToolInstallStatus.ENABLED else ToolInstallStatus.BLOCKED,
            capabilityClass = CapabilityClass.A_APK_INTERNAL,
            supportedAbis = "Pure Java (All ABIs)",
            minSdk = 26,
            integrityNote = "Integrated in APK; disassembles real DEX classes into Smali text.",
            compatible = smaliReady,
            officialSource = "https://github.com/google/smali",
            sha256 = EngineRegistry.SHA256_SMALI_BAKSMALI_3_0_9,
            testStatus = if (smaliReady) "INTEGRATED" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "smali_assembler",
            name = "Google smali Assembler",
            version = "3.0.9",
            license = "BSD-3-Clause",
            status = if (smaliReady) ToolInstallStatus.ENABLED else ToolInstallStatus.BLOCKED,
            capabilityClass = CapabilityClass.A_APK_INTERNAL,
            supportedAbis = "Pure Java (All ABIs)",
            minSdk = 26,
            integrityNote = "Integrated in APK; assembles modified Smali files into validated DEX output.",
            compatible = smaliReady,
            officialSource = "https://github.com/google/smali",
            sha256 = EngineRegistry.SHA256_SMALI_3_0_9,
            testStatus = if (smaliReady) "INTEGRATED" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "smali_util",
            name = "Google smali-util",
            version = "3.0.9",
            license = "BSD-3-Clause",
            status = if (smaliReady) ToolInstallStatus.INSTALLED else ToolInstallStatus.BLOCKED,
            capabilityClass = CapabilityClass.A_APK_INTERNAL,
            supportedAbis = "Pure Java (All ABIs)",
            minSdk = 26,
            integrityNote = "Support utilities for Google Smali/Baksmali 3.0.9.",
            compatible = smaliReady,
            officialSource = "https://github.com/google/smali",
            sha256 = EngineRegistry.SHA256_SMALI_UTIL_3_0_9,
            testStatus = if (smaliReady) "INTEGRATED" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "bundletool",
            name = "Google Bundletool",
            version = "1.18.3",
            license = "Apache-2.0",
            status = if (bundletoolCached) ToolInstallStatus.DOWNLOADED else ToolInstallStatus.DISCOVERED,
            capabilityClass = CapabilityClass.E_EXTERNAL_SERVICE_DEPENDENT,
            supportedAbis = "Host JVM (not bundled in APK)",
            minSdk = 26,
            integrityNote = "Cached in host Gradle Maven repository for AAB / APK-Set operations.",
            compatible = bundletoolCached,
            officialSource = "https://github.com/google/bundletool",
            sha256 = EngineRegistry.SHA256_BUNDLETOOL_1_18_3,
            testStatus = if (bundletoolCached) "HOST_CACHED" else "NOT_TESTED"
        ),
        RepoToolEntry(
            id = "apktool",
            name = "Apktool (iBotPeaches)",
            version = "Not installed",
            license = "Apache-2.0",
            status = ToolInstallStatus.DISCOVERED,
            capabilityClass = CapabilityClass.E_EXTERNAL_SERVICE_DEPENDENT,
            supportedAbis = "Host JVM + x86_64 aapt2",
            minSdk = 26,
            integrityNote = "Official source identified; requires host-side worker + desktop aapt2 (not bundled on-device).",
            compatible = false,
            officialSource = "https://github.com/iBotPeaches/Apktool",
            sha256 = "UNAVAILABLE",
            testStatus = "BLOCKED"
        ),
        RepoToolEntry(
            id = "room",
            name = "AndroidX Room",
            version = "2.7.0",
            license = "Apache-2.0",
            status = ToolInstallStatus.ENABLED,
            capabilityClass = CapabilityClass.A_APK_INTERNAL,
            supportedAbis = "All ABIs",
            minSdk = 24,
            integrityNote = "Local SQLite persistence for skills, backups, patches & reports.",
            compatible = true,
            officialSource = "https://developer.android.com/jetpack/androidx/releases/room",
            sha256 = "Maven-verified",
            testStatus = "PASS"
        ),
        RepoToolEntry(
            id = "okhttp",
            name = "Square OkHttp",
            version = "4.10.0",
            license = "Apache-2.0",
            status = ToolInstallStatus.ENABLED,
            capabilityClass = CapabilityClass.E_EXTERNAL_SERVICE_DEPENDENT,
            supportedAbis = "Pure JVM (All ABIs)",
            minSdk = 21,
            integrityNote = "HTTPS-only transport for optional user-configured AI provider endpoint.",
            compatible = true,
            officialSource = "https://github.com/square/okhttp",
            sha256 = "Maven-verified",
            testStatus = "PASS"
        ),
        RepoToolEntry(
            id = "aapt2",
            name = "Android AAPT2",
            version = "Build-Tools 36.0.0",
            license = "Apache-2.0",
            status = if (hostAapt2) ToolInstallStatus.HOST_ONLY else ToolInstallStatus.NOT_AVAILABLE,
            capabilityClass = CapabilityClass.E_EXTERNAL_SERVICE_DEPENDENT,
            supportedAbis = "Host x86_64",
            minSdk = 26,
            integrityNote = "Host SDK binary for resource compilation; not embedded in phone APK.",
            compatible = hostAapt2,
            officialSource = "https://developer.android.com/tools/aapt2",
            sha256 = "SDK-managed",
            testStatus = if (hostAapt2) "HOST_AVAILABLE" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "d8",
            name = "Android D8 DEX Compiler",
            version = "Build-Tools 36.0.0",
            license = "Apache-2.0",
            status = if (hostD8) ToolInstallStatus.HOST_ONLY else ToolInstallStatus.NOT_AVAILABLE,
            capabilityClass = CapabilityClass.E_EXTERNAL_SERVICE_DEPENDENT,
            supportedAbis = "Host JDK",
            minSdk = 26,
            integrityNote = "Host SDK DEX compiler; not embedded on-device.",
            compatible = hostD8,
            officialSource = "https://developer.android.com/tools/d8",
            sha256 = "SDK-managed",
            testStatus = if (hostD8) "HOST_AVAILABLE" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "zipalign",
            name = "Android zipalign",
            version = "Build-Tools 36.0.0",
            license = "Apache-2.0",
            status = if (hostZipalign) ToolInstallStatus.HOST_ONLY else ToolInstallStatus.NOT_AVAILABLE,
            capabilityClass = CapabilityClass.E_EXTERNAL_SERVICE_DEPENDENT,
            supportedAbis = "Host x86_64",
            minSdk = 26,
            integrityNote = "Host SDK 4-byte/page alignment binary; not embedded on-device.",
            compatible = hostZipalign,
            officialSource = "https://developer.android.com/tools/zipalign",
            sha256 = "SDK-managed",
            testStatus = if (hostZipalign) "HOST_AVAILABLE" else "BLOCKED"
        ),
        RepoToolEntry(
            id = "virtual_android_13_guest",
            name = "Android 13 Rooted Guest Lab (QEMU/KVM)",
            version = "API 33",
            license = "GPL-2.0 (external host only)",
            status = ToolInstallStatus.NOT_AVAILABLE,
            capabilityClass = CapabilityClass.D_EMULATOR_GUEST_DEPENDENT,
            supportedAbis = "arm64-v8a / x86_64 (KVM)",
            minSdk = 33,
            integrityNote = "Requires /dev/kvm + QEMU + Android 13 image; NOT AVAILABLE in gVisor / non-rooted Android.",
            compatible = false,
            officialSource = "https://www.qemu.org/",
            sha256 = "UNAVAILABLE",
            testStatus = "NOT TESTED"
        )
    )

    /**
     * Controlled Skills Manager security gate (Sections 20 & 22):
     * Rejects unverified hashes, proprietary/disallowed licenses, empty specs, and prohibited bypass keywords.
     */
    fun validateSkillProposal(
        name: String,
        instructions: String,
        license: String? = null,
        expectedSha256: String? = null,
        actualSha256: String? = null,
        declaredCapabilities: Set<String> = emptySet(),
        targetOwnershipConfirmed: Boolean = false
    ): SkillIntegrationCheck {
        if (name.isBlank() || instructions.isBlank()) {
            return SkillIntegrationCheck(false, "Rejected: skill name and instructions are required.")
        }
        val capabilities = declaredCapabilities.map { it.trim().lowercase() }.toSet()
        val prohibited = capabilities.firstOrNull { it in prohibitedCapabilities }
        if (prohibited != null) return SkillIntegrationCheck(false, "Rejected prohibited capability: " + prohibited)
        val targetBound = capabilities.firstOrNull { it in targetBoundCapabilities }
        if (targetBound != null && !targetOwnershipConfirmed)
            return SkillIntegrationCheck(false, "Capability requires an explicitly owned or authorized test target: " + targetBound)
        val intent = "$name $instructions".lowercase()
        val prohibitedIntent = listOf(
            "bypass third party purchase", "bypass in-app purchase", "circumvent third-party license",
            "steal credentials", "evade anti-cheat", "spoof app signature"
        ).firstOrNull { intent.contains(it) }
        if (prohibitedIntent != null)
            return SkillIntegrationCheck(false, "Rejected unauthorized circumvention intent.")
        if (license != null && license !in approvedLicenses) {
            return SkillIntegrationCheck(false, "Rejected: license '$license' is not in the approved open-source allowlist.")
        }
        if (!expectedSha256.isNullOrBlank() && !actualSha256.equals(expectedSha256, ignoreCase = true)) {
            return SkillIntegrationCheck(false, "Rejected: SHA-256 integrity mismatch.")
        }
        return SkillIntegrationCheck(true, "Passed static safety & policy checks (user review required before execution).")
    }
}
