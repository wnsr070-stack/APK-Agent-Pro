package com.example.domain.model

import androidx.compose.runtime.Immutable

enum class AgentRole(val id: String, val colorHex: Long) {
    ANALYZER("analyzer", 0xFF246BCE),
    CODER("coder", 0xFFE07A28),
    REPAIR("repair", 0xFF7B4CE2),
    COORDINATOR("coordinator", 0xFF158062)
}

enum class ExecutionMode {
    AUTO_EXECUTE,
    ASK_FIRST
}

enum class TaskRunState {
    IDLE,
    RUNNING,
    PAUSED,
    AWAITING_APPROVAL,
    COMPLETED,
    CANCELLED,
    FAILED
}

enum class FileCategory {
    MANIFEST,
    DEX,
    SMALI,
    KOTLIN,
    JAVA,
    XML,
    JSON,
    TEXT,
    RESOURCE,
    ASSET,
    IMAGE,
    AUDIO,
    VIDEO,
    NATIVE_LIB,
    ELF,
    BINARY,
    DIRECTORY,
    OTHER
}

enum class DiffType {
    UNCHANGED,
    ADDED,
    REMOVED
}

enum class MemoryValueType(val byteSize: Int, val label: String) {
    INT32(4, "Int32"),
    FLOAT32(4, "Float"),
    DOUBLE64(8, "Double"),
    BYTES(1, "Bytes")
}

enum class CompareMode {
    EXACT,
    FUZZY,
    CHANGED,
    UNCHANGED,
    INCREASED,
    DECREASED
}

@Immutable
data class AgentMessage(
    val id: String,
    val role: AgentRole?, // null = user
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val statusBadge: String? = null,
    val diffPreview: List<DiffLine>? = null,
    val requiresApproval: Boolean = false,
    val approvalId: String? = null,
    val isApproved: Boolean? = null,
    val actionRoute: String? = null,
    val actionLabel: String? = null
)

@Immutable
data class PendingApproval(
    val id: String,
    val agent: AgentRole,
    val title: String,
    val description: String,
    val targetPath: String,
    val riskLevel: String,
    val diffPreview: List<DiffLine> = emptyList(),
    val onApproveAction: String,
    val sessionId: String = ""
)

@Immutable
data class ExecutionLogEntry(
    val id: String,
    val timestamp: Long,
    val agent: AgentRole,
    val message: String,
    val isError: Boolean = false,
    val isWarning: Boolean = false
)

@Immutable
data class InstalledAppInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sourceDir: String,
    val apkSizeBytes: Long,
    val isSystemApp: Boolean,
    val isDebuggable: Boolean,
    val minSdk: Int,
    val targetSdk: Int,
    val firstInstallTime: Long,
    val lastUpdateTime: Long
)

@Immutable
data class WorkspaceFile(
    val path: String,
    val name: String,
    val category: FileCategory,
    val sizeBytes: Long,
    val compressedSizeBytes: Long = -1L,
    val isDirectory: Boolean = false,
    val isEditable: Boolean = false,
    val sha256: String? = null
)

@Immutable
data class DexInfo(
    val fileName: String,
    val magicVersion: String,
    val fileSize: Int,
    val headerSize: Int,
    val stringIdsSize: Int,
    val typeIdsSize: Int,
    val protoIdsSize: Int,
    val fieldIdsSize: Int,
    val methodIdsSize: Int,
    val classDefsSize: Int,
    val isValid: Boolean,
    val endianTag: String,
    val actualSizeBytes: Long = -1L,
    val declaredSizeMatchesEntry: Boolean = true,
    val tableOffsetsValid: Boolean = true,
    val dataSectionValid: Boolean = true,
    val integrityStatus: String = "HEADER_ONLY"
)

@Immutable
data class ElfInfo(
    val fileName: String,
    val abiFolder: String,
    val elfClass: String,
    val endianness: String,
    val machineArch: String,
    val sizeBytes: Long,
    val isValid: Boolean
)

@Immutable
data class PermissionAnalysis(
    val name: String,
    val shortName: String,
    val protectionLevel: String,
    val isSensitive: Boolean
)

@Immutable
data class ArchiveSafetyReport(
    val duplicateEntries: List<String>,
    val unsafePaths: List<String>,
    val oversizedEntries: List<String>,
    val extremeCompressionEntries: List<String>,
    val totalUncompressedBytes: Long,
    val entryCount: Int,
    val isSafe: Boolean
)

@Immutable
data class ManifestComponentAnalysis(
    val componentType: String,
    val className: String,
    val exported: Boolean,
    val enabled: Boolean,
    val permission: String?,
    val processName: String?
)

@Immutable
data class ApkAnalysisReport(
    val sourceName: String,
    val sourcePath: String,
    val sourceKind: String, // "APK" or "PROJECT_ZIP" or "INSTALLED_APP"
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val fileSizeBytes: Long,
    val sha256: String,
    val entryCount: Int,
    val manifestEntries: Int,
    val dexFiles: List<DexInfo>,
    val nativeLibs: List<ElfInfo>,
    val permissions: List<PermissionAnalysis>,
    val detectedFrameworks: List<String>,
    val resourceCount: Int,
    val assetCount: Int,
    val smaliCount: Int,
    val sourceCodeCount: Int,
    val signatureSha256: String?,
    val isDebuggable: Boolean,
    val issues: List<String>,
    val inspectedItems: List<String>,
    val skippedItems: List<String>,
    val analyzedAt: Long = System.currentTimeMillis(),
    val manifestComponents: List<ManifestComponentAnalysis> = emptyList(),
    val archiveSafety: ArchiveSafetyReport? = null
)

@Immutable
data class DiffLine(
    val type: DiffType,
    val oldLineNumber: Int?,
    val newLineNumber: Int?,
    val content: String
)

@Immutable
data class MemoryRegion(
    val name: String,
    val startOffset: Int,
    val sizeBytes: Int,
    val permissions: String,
    val description: String
)

@Immutable
data class MemoryCellResult(
    val addressHex: String,
    val offset: Int,
    val regionName: String,
    val valueType: MemoryValueType,
    val currentValue: String,
    val previousValue: String,
    val label: String?,
    val isWatched: Boolean = false
)

@Immutable
data class AiProviderConfig(
    val providerName: String = "Custom Endpoint",
    val endpointUrl: String = "",
    val apiKeyMasked: String = "",
    val hasApiKey: Boolean = false,
    val modelName: String = "",
    val freeModelMode: Boolean = false,
    val fallbackEndpointUrl: String = "",
    val requireConsentBeforeSend: Boolean = true
)

sealed class UiState<out T> {
    data object Idle : UiState<Nothing>()
    data object Loading : UiState<Nothing>()
    data class Success<T>(val data: T) : UiState<T>()
    data class Error(val message: String) : UiState<Nothing>()
}
