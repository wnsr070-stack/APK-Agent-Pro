package com.example.domain.model

import androidx.compose.runtime.Immutable

/**
 * Phase 18: Mandatory capability classification separating ordinary APK-internal
 * features from root, system, guest/emulator, and external-service requirements.
 */
enum class CapabilityClass(val code: String, val label: String, val description: String) {
    A_APK_INTERNAL(
        code = "A",
        label = "A — APK-INTERNAL",
        description = "Runs inside APK Agent Pro on ordinary Android without root, subject to normal Android sandbox rules."
    ),
    B_ROOT_REQUIRED(
        code = "B",
        label = "B — ROOT-REQUIRED",
        description = "Requires verified root privileges (uid=0) on the target host or inside an authorized rooted guest."
    ),
    C_SYSTEM_PRIVILEGE_REQUIRED(
        code = "C",
        label = "C — SYSTEM-PRIVILEGE-REQUIRED",
        description = "Requires system-level permissions or privileged installation (/system/priv-app)."
    ),
    D_EMULATOR_GUEST_DEPENDENT(
        code = "D",
        label = "D — EMULATOR/GUEST-DEPENDENT",
        description = "Requires a supported, running Android virtual environment or attached emulator."
    ),
    E_EXTERNAL_SERVICE_DEPENDENT(
        code = "E",
        label = "E — EXTERNAL-SERVICE-DEPENDENT",
        description = "Requires an external HTTPS AI provider or host build server (JDK/AAPT2/D8)."
    )
}

/**
 * Phase 14: Never confuse these four memory inspection categories.
 */
enum class MemoryAccessCategory(val label: String, val detail: String) {
    HOST_ANDROID_PROCESS(
        "HOST_ANDROID_PROCESS",
        "Own-process memory maps (/proc/self/maps) readable strictly inside APK Agent Pro's own UID sandbox."
    ),
    GUEST_VIRTUAL_ANDROID_PROCESS(
        "GUEST_VIRTUAL_ANDROID_PROCESS",
        "Isolated rooted guest OS process memory (NOT AVAILABLE without a running rooted Android guest)."
    ),
    APK_STATIC_INSPECTION(
        "APK_STATIC_INSPECTION",
        "Static binary inspection of DEX/ELF/resources read from an imported APK archive."
    ),
    INTERNAL_TEST_BUFFER(
        "INTERNAL_TEST_BUFFER",
        "Controlled 4KB ByteBuffer sandbox owned directly by APK Agent Pro for safe value/pattern tests."
    )
}

@Immutable
data class CapabilityProbeReport(
    val apksigSigningAvailable: Boolean,
    val apksigVerificationAvailable: Boolean,
    val aapt2Available: Boolean,
    val d8Available: Boolean,
    val zipalignAvailable: Boolean,
    val hostRootAvailable: Boolean,
    val guestVirtualLabAvailable: Boolean,
    val guestRootVerified: Boolean
) {
    fun toSummaryLines(): List<String> = listOf(
        "[A] apksig Signing (Apache-2.0): ${if (apksigSigningAvailable) "AVAILABLE (requires authorized keystore)" else "UNAVAILABLE"}",
        "[A] apksig Verification (Apache-2.0): ${if (apksigVerificationAvailable) "AVAILABLE" else "UNAVAILABLE"}",
        "[E] Resource Compiler (aapt2): ${if (aapt2Available) "AVAILABLE (host toolchain)" else "NOT ON DEVICE (host-only)"}",
        "[E] DEX Compiler (d8): ${if (d8Available) "AVAILABLE (host toolchain)" else "NOT ON DEVICE (host-only)"}",
        "[E] Native zipalign binary: ${if (zipalignAvailable) "AVAILABLE (host toolchain)" else "NOT ON DEVICE (pure-Kotlin align fallback available)"}",
        "[B] Host Root: ${if (hostRootAvailable) "BINARY DETECTED (not escalated)" else "NOT AVAILABLE (non-rooted)"}",
        "[D] Rooted Android 13 Guest Lab: ${if (guestVirtualLabAvailable && guestRootVerified) "VERIFIED" else "NOT AVAILABLE"}"
    )
}
