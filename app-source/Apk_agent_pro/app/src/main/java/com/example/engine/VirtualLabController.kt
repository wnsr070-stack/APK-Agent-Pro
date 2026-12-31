package com.example.engine

import android.os.Build
import com.example.domain.model.CapabilityClass
import java.io.File

data class GuestResourcePreflight(
    val availableRamMb: Long,
    val availableDiskMb: Long,
    val cpuCores: Int,
    val kvmPresent: Boolean,
    val qemuPresent: Boolean,
    val readyToBootGuest: Boolean,
    val reason: String
)

data class GuestOperationResult(
    val state: WorkerJobState,
    val message: String,
    val logs: List<String> = emptyList()
)

data class VirtualLabStatus(
    val hostAndroidVersion: String,
    val hostApiLevel: Int,
    val supportedAbis: List<String>,
    val hostSuBinaryPresent: Boolean,
    val hostRootVerified: Boolean,
    val guestLabStatus: String,
    val guestRootVerified: Boolean,
    val guestTechnology: String,
    val capabilityClass: CapabilityClass,
    val summary: String,
    val requirements: List<String>,
    val preflight: GuestResourcePreflight? = null
)

data class GuestProfile(
    val id: String,
    val name: String,
    val apiLevel: Int,
    val ramMb: Int,
    val storageMb: Int,
    val abi: String,
    val transport: String, // "QEMU_KVM" or "ADB_BRIDGE"
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Extensible Guest Backend interface (Part 3 Section 16).
 * Keeps guest lifecycle isolated from the host Android OS and AI Studio preview emulator.
 */
interface VirtualGuestBackend {
    fun preflightCheck(): GuestResourcePreflight
    fun createGuest(name: String, apiLevel: Int): GuestOperationResult
    fun startGuest(): GuestOperationResult
    fun stopGuest(): GuestOperationResult
    fun restartGuest(): GuestOperationResult
    fun installApk(apkFile: File): GuestOperationResult
    fun listProcesses(): GuestOperationResult
    fun inspectStorage(): GuestOperationResult
    fun readGuestLogs(): GuestOperationResult
    fun verifyGuestRoot(): GuestOperationResult
    fun getLogs(): List<String>
}

class QemuKvmProbeBackend : VirtualGuestBackend {
    private val logs = mutableListOf<String>()

    override fun preflightCheck(): GuestResourcePreflight {
        val rt = Runtime.getRuntime()
        val ramMb = (rt.maxMemory() / (1024 * 1024)).coerceAtLeast(1L)
        val diskMb = runCatching { File("/").usableSpace / (1024 * 1024) }.getOrDefault(0L)
        val cores = rt.availableProcessors()
        val kvm = File("/dev/kvm").exists()
        val qemu = File("/usr/bin/qemu-system-aarch64").canExecute() || File("/usr/bin/qemu-system-x86_64").canExecute()
        val reason = when {
            !kvm && !qemu -> "BLOCKED: Neither /dev/kvm nor QEMU binary is present in this environment (gVisor / non-rooted Android)."
            !kvm -> "BLOCKED: /dev/kvm virtualization accelerator is missing."
            !qemu -> "BLOCKED: QEMU system emulator is not installed."
            else -> "Host prerequisites detected; bootable Android 13 guest image required."
        }
        return GuestResourcePreflight(ramMb, diskMb, cores, kvm, qemu, kvm && qemu, reason)
    }

    private fun blocked(op: String): GuestOperationResult {
        val pre = preflightCheck()
        val msg = "$op unavailable — ${pre.reason}"
        logs.add("[BLOCKED] $msg")
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }

    override fun createGuest(name: String, apiLevel: Int) = blocked("createGuest($name, API $apiLevel)")
    override fun startGuest() = blocked("startGuest")
    override fun stopGuest() = blocked("stopGuest")
    override fun restartGuest() = blocked("restartGuest")
    override fun installApk(apkFile: File) = blocked("installApk(${apkFile.name})")
    override fun listProcesses() = blocked("listProcesses")
    override fun inspectStorage() = blocked("inspectStorage")
    override fun readGuestLogs() = blocked("readGuestLogs")
    override fun verifyGuestRoot() = blocked("verifyGuestRoot (never inferred from host su; requires guest adb shell id -> uid=0(root))")
    override fun getLogs(): List<String> = logs.toList()
}

/**
 * Real ADB Bridge Backend: talks to an attached physical device or external Android 13 emulator
 * via host `adb`. Never fabricates devices or root access.
 */
class AdbBridgeGuestBackend(
    private val adbPath: String = "/opt/android/sdk/platform-tools/adb",
    private val targetSerial: String? = null,
    private val commandRunner: (String, List<String>, Long) -> WorkerJobResult = { path, args, timeout ->
        HybridBuildWorker.executeCommand(path, args, timeoutSeconds = timeout)
    }
) : VirtualGuestBackend {
    private val logs = mutableListOf<String>()

    private fun runAdb(args: List<String>, timeout: Long = 10L) = commandRunner(adbPath, args, timeout)

    private fun verifiedSerial(): Pair<String?, String> {
        val serial = targetSerial?.trim().orEmpty()
        if (serial.isBlank()) return null to "No emulator serial explicitly configured; no device is auto-selected."
        if (!serial.matches(Regex("emulator-[0-9]+"))) return null to "Physical-device serials are blocked; only explicit emulator-N serials are allowed."
        val devices = runAdb(listOf("devices", "-l"))
        if (devices.state != WorkerJobState.SUCCEEDED) return null to "ADB unavailable: " + devices.reason
        val attached = devices.stdout.lineSequence().drop(1).any { line ->
            val fields = line.trim().split(Regex("\\s+"))
            fields.size >= 2 && fields[0] == serial && fields[1] == "device"
        }
        if (!attached) return null to "Configured emulator is not attached and ready."
        val qemu = runAdb(listOf("-s", serial, "shell", "getprop", "ro.kernel.qemu"))
        if (qemu.state != WorkerJobState.SUCCEEDED || qemu.stdout.trim() != "1") return null to "Emulator identity check failed (ro.kernel.qemu != 1)."
        val sdk = runAdb(listOf("-s", serial, "shell", "getprop", "ro.build.version.sdk"))
        if (sdk.state != WorkerJobState.SUCCEEDED || sdk.stdout.trim() != "33") return null to "Android 13 API 33 emulator required."
        return serial to "Verified Android 13 emulator " + serial
    }

    override fun preflightCheck(): GuestResourcePreflight {
        val rt = Runtime.getRuntime()
        val (serial, reason) = verifiedSerial()
        return GuestResourcePreflight(
            (rt.maxMemory() / (1024 * 1024)).coerceAtLeast(1L),
            runCatching { File("/").usableSpace / (1024 * 1024) }.getOrDefault(0L),
            rt.availableProcessors(), File("/dev/kvm").exists(), serial != null, serial != null,
            if (serial != null) reason + "; existing emulator only, not created or booted by this app." else "BLOCKED: " + reason
        )
    }

    private fun runShell(label: String, args: List<String>): GuestOperationResult {
        val (serial, reason) = verifiedSerial()
        if (serial == null) {
            val msg = label + " blocked: " + reason
            logs.add("[BLOCKED] " + msg)
            return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
        }
        val result = runAdb(listOf("-s", serial) + args, 20L)
        val summary = if (result.state == WorkerJobState.SUCCEEDED) result.stdout.trim().take(2000) else result.reason
        logs.add("[" + result.state + "] " + label + " on " + serial + ": " + summary.take(240))
        return GuestOperationResult(result.state, summary, logs.toList())
    }

    override fun createGuest(name: String, apiLevel: Int): GuestOperationResult {
        val msg = "Guest creation is unavailable: ADB Bridge only attaches to an existing verified Android 13 emulator; a profile is not a virtual device."
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun startGuest(): GuestOperationResult {
        val msg = "ADB Bridge cannot boot or create a guest. " + verifiedSerial().second
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun stopGuest(): GuestOperationResult {
        val msg = "Power-off is disabled for external emulator targets."
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun restartGuest(): GuestOperationResult {
        val msg = "Restart is disabled to prevent accidental reboot of a connected device."
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun installApk(apkFile: File): GuestOperationResult {
        if (!apkFile.exists() || !apkFile.isFile || !apkFile.canRead())
            return GuestOperationResult(WorkerJobState.FAILED, "APK missing or unreadable: " + apkFile.name, logs.toList())
        return runShell("installApk", listOf("install", "-r", apkFile.absolutePath))
    }
    override fun listProcesses() = runShell("listProcesses", listOf("shell", "ps", "-A"))
    override fun inspectStorage() = runShell("inspectStorage", listOf("shell", "df", "-h"))
    override fun readGuestLogs() = runShell("readGuestLogs", listOf("logcat", "-d", "-t", "40"))
    override fun verifyGuestRoot(): GuestOperationResult {
        val result = runShell("verifyGuestRoot", listOf("shell", "id"))
        if (result.state != WorkerJobState.SUCCEEDED) return result
        val root = result.message.contains("uid=0(root)")
        val msg = if (root) "VERIFIED GUEST ROOT: " + result.message else "NOT ROOTED: " + result.message
        logs.add("[ROOT] " + msg)
        return GuestOperationResult(if (root) WorkerJobState.SUCCEEDED else WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun getLogs(): List<String> = logs.toList()
}

/**
 * Sections 16 & 17: Honest Virtual Android Laboratory Controller.
 * Never simulates virtualization, never treats a simple app container as an Android OS,
 * and never claims root (`uid=0(root)`) without verified guest command evidence.
 */
object VirtualLabController {

    private val qemuBackend: VirtualGuestBackend = QemuKvmProbeBackend()
    private val adbBackend: VirtualGuestBackend = AdbBridgeGuestBackend()
    private val profiles = mutableListOf(
        GuestProfile(
            id = "profile_a13_arm64",
            name = "Android 13 Lab (ARM64)",
            apiLevel = 33,
            ramMb = 4096,
            storageMb = 8192,
            abi = "arm64-v8a",
            transport = "QEMU_KVM"
        )
    )

    @Volatile
    var activeTransport: String = "QEMU_KVM"

    val backend: VirtualGuestBackend
        get() = if (activeTransport == "ADB_BRIDGE") adbBackend else qemuBackend

    fun listProfiles(): List<GuestProfile> = profiles.toList()

    fun addProfile(name: String, apiLevel: Int, ramMb: Int, storageMb: Int, abi: String, transport: String): GuestProfile {
        val p = GuestProfile(
            id = "guest_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Android $apiLevel Guest" },
            apiLevel = apiLevel.coerceIn(26, 36),
            ramMb = ramMb.coerceIn(1024, 16384),
            storageMb = storageMb.coerceIn(2048, 65536),
            abi = abi.ifBlank { "arm64-v8a" },
            transport = if (transport == "ADB_BRIDGE") "ADB_BRIDGE" else "QEMU_KVM"
        )
        profiles.add(0, p)
        return p
    }

    private val suCandidatePaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/system/app/Superuser.apk"
    )

    fun inspectEnvironment(): VirtualLabStatus {
        val suPresent = suCandidatePaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val preflight = backend.preflightCheck()
        return VirtualLabStatus(
            hostAndroidVersion = Build.VERSION.RELEASE ?: "unknown",
            hostApiLevel = Build.VERSION.SDK_INT,
            supportedAbis = abis,
            hostSuBinaryPresent = suPresent,
            hostRootVerified = false, // Never claim uid=0(root) without explicit verification
            guestLabStatus = if (preflight.readyToBootGuest) "READY_NO_IMAGE_OR_DEVICE_ATTACHED" else "NOT AVAILABLE",
            guestRootVerified = false,
            guestTechnology = when {
                activeTransport == "ADB_BRIDGE" && preflight.readyToBootGuest -> "ADB Bridge attached"
                activeTransport == "ADB_BRIDGE" -> "ADB Bridge (no device/emulator attached)"
                preflight.readyToBootGuest -> "QEMU/KVM detected (guest image required)"
                else -> "None running (gVisor/non-rooted Android lacks /dev/kvm & QEMU)."
            },
            capabilityClass = CapabilityClass.D_EMULATOR_GUEST_DEPENDENT,
            summary = "No rooted Android 13 virtual guest is active. Host operations remain strictly inside normal Android sandboxing.",
            requirements = listOf(
                "Hardware virtualization (/dev/kvm / AVF) + QEMU or attached ADB emulator with Android 13 image.",
                "Explicit guest root verification via `adb shell id` returning `uid=0(root)`.",
                "Guest root remains strictly isolated from the user's real Android host device."
            ),
            preflight = preflight
        )
    }
}
