package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MemoryScanEntity
import com.example.domain.model.CompareMode
import com.example.domain.model.MemoryCellResult
import com.example.domain.model.MemoryRegion
import com.example.domain.model.MemoryValueType
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors

import com.example.engine.MemoryDiffEntry
import com.example.engine.MemorySnapshot
import com.example.engine.OwnProcessTelemetry
import com.example.engine.ProcessMapEntry

@Composable
fun MemorySandboxScreen(
    language: AppLanguage,
    regions: List<MemoryRegion>,
    selectedRegion: String,
    results: List<MemoryCellResult>,
    watchedCells: List<MemoryCellResult>,
    hexDump: String,
    scanHistory: List<MemoryScanEntity>,
    ownProcessMaps: List<String> = emptyList(),
    parsedProcessMaps: List<ProcessMapEntry> = emptyList(),
    ownTelemetry: OwnProcessTelemetry? = null,
    snapshots: List<MemorySnapshot> = emptyList(),
    snapshotDiffEntries: List<MemoryDiffEntry> = emptyList(),
    snapshotDiffText: String = "",
    guestAccessStatus: String = "BLOCKED: No verified rooted Android guest active.",
    targetConnected: Boolean = false,
    targetBusy: Boolean = false,
    targetStatus: String = "لم يتم الاتصال بالهدف التجريبي.",
    targetValues: Map<String, String> = emptyMap(),
    targetAudit: List<String> = emptyList(),
    onConnectTarget: () -> Unit = {},
    onDisconnectTarget: () -> Unit = {},
    onRefreshTarget: () -> Unit = {},
    onWriteTargetValue: (String, String) -> Unit = { _, _ -> },
    onRefreshDiagnostics: () -> Unit = {},
    onRangeSearch: (min: Double, max: Double, type: MemoryValueType, refine: Boolean) -> Unit = { _, _, _, _ -> },
    onCaptureSnapshot: (label: String) -> Unit = {},
    onCompareSnapshot: (snapshotId: String) -> Unit = {},
    onDeleteSnapshot: (snapshotId: String) -> Unit = {},
    onFilterMaps: (perm: String, name: String) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onSelectRegion: (String) -> Unit,
    onSearch: (query: String, type: MemoryValueType, compare: CompareMode, refine: Boolean) -> Unit,
    onWriteValue: (offset: Int, type: MemoryValueType, value: String) -> Unit,
    onSimulateTick: () -> Unit,
    onResetSandbox: () -> Unit,
    onToggleWatch: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val semantic = LocalSemanticColors.current
    var query by remember { mutableStateOf("100") }
    var rangeMin by remember { mutableStateOf("0") }
    var rangeMax by remember { mutableStateOf("500") }
    var isRangeMode by remember { mutableStateOf(false) }
    var snapshotLabel by remember { mutableStateOf("") }
    var mapPermFilter by remember { mutableStateOf("") }
    var mapNameFilter by remember { mutableStateOf("") }
    var valueType by remember { mutableStateOf(MemoryValueType.INT32) }
    var compareMode by remember { mutableStateOf(CompareMode.EXACT) }
    var tab by remember { mutableIntStateOf(0) } // 0=Search, 1=Watch, 2=Hex, 3=Snaps, 4=Maps
    var editTarget by remember { mutableStateOf<MemoryCellResult?>(null) }
    var scopeConfirmed by remember { mutableStateOf(false) }
    var selectedTargetValue by remember { mutableStateOf("player.hp") }
    var targetWriteValue by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "مختبر الذاكرة (Memory Lab)" else "Memory Lab",
            onBack = onBack,
            action = {
                IconButton(onClick = onResetSandbox) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reset Sandbox")
                }
            }
        )

        // Prominent transparent Android Sandbox boundary notice
        Surface(
            color = semantic.statusInfoBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (isAr)
                    "نطاق مصرح به فعلياً: ساحة الذاكرة الداخلية (4KB ByteBuffer) + بيانات عملية التطبيق نفسه (/proc/self/maps و /proc/self/status). لا يتم محاكاة الوصول لعمليات أخرى."
                else
                    "Real authorized scope: own 4KB ByteBuffer arena + own-process /proc/self/maps & /proc/self/status. External process access is NEVER simulated.",
                style = MaterialTheme.typography.labelSmall,
                color = semantic.statusInfo,
                modifier = Modifier.padding(12.dp)
            )
        }

        WarmCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (isAr) "هدف اختبار منفصل (Binder)" else "Separate Test Target (Binder)", fontWeight = FontWeight.Bold)
                Text(if (isAr) "اتصال بالتطبيق التجريبي المنفصل فقط. القيم مسماة ومسموح بها؛ لا يوجد وصول لذاكرة تطبيقات عشوائية."
                    else "Connects only to the separate synthetic test app. Values are named and allowlisted; no arbitrary app memory access.",
                    style = MaterialTheme.typography.bodySmall, color = semantic.statusInfo)
                Text(targetStatus, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = scopeConfirmed, onCheckedChange = { scopeConfirmed = it }, enabled = !targetConnected && !targetBusy)
                    Text(if (isAr) "أؤكد أن هذا هدف اختباري أملكه أو مصرح لي باختباره." else "I confirm this is my own or authorized test target.", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onConnectTarget, enabled = !targetBusy && !targetConnected && scopeConfirmed) { Text(if (isAr) "اتصال" else "Connect") }
                    OutlinedButton(onClick = onDisconnectTarget, enabled = !targetBusy && targetConnected) { Text(if (isAr) "فصل" else "Disconnect") }
                    OutlinedButton(onClick = onRefreshTarget, enabled = !targetBusy && targetConnected) { Text(if (isAr) "تحديث" else "Refresh") }
                }
                if (targetConnected) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        targetValues.keys.forEach { id ->
                            FilterChip(selected = selectedTargetValue == id,
                                onClick = { selectedTargetValue = id; targetWriteValue = targetValues[id].orEmpty() },
                                label = { Text(id) })
                        }
                    }
                    Text((if (isAr) "القيمة الحالية: " else "Current value: ") + targetValues[selectedTargetValue].orEmpty(), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(value = targetWriteValue, onValueChange = { targetWriteValue = it },
                        label = { Text(if (isAr) "القيمة الجديدة" else "New value") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { onWriteTargetValue(selectedTargetValue, targetWriteValue) },
                        enabled = !targetBusy && selectedTargetValue in targetValues && targetWriteValue.isNotBlank()) {
                        Text(if (isAr) "كتابة القيمة المسموح بها" else "Write allowlisted value")
                    }
                    if (targetAudit.isNotEmpty()) {
                        Text(if (isAr) "سجل العمليات المحفوظ" else "Persisted operation audit", fontWeight = FontWeight.Bold)
                        targetAudit.takeLast(5).reversed().forEach { Text(it, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(if (isAr) "بحث" else "Search") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(if (isAr) "مراقبة (${watchedCells.size})" else "Watch") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Hex") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text(if (isAr) "لقطات (${snapshots.size})" else "Snaps") })
            Tab(selected = tab == 4, onClick = { tab = 4; onRefreshDiagnostics() }, text = { Text("Maps") })
        }

        when (tab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        WarmCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = !isRangeMode,
                                        onClick = { isRangeMode = false },
                                        label = { Text(if (isAr) "بحث دقيق / مقارنة" else "Exact / Compare") }
                                    )
                                    FilterChip(
                                        selected = isRangeMode,
                                        onClick = { isRangeMode = true },
                                        label = { Text(if (isAr) "بحث نطاق (Min..Max)" else "Range (Min..Max)") }
                                    )
                                }
                                if (isRangeMode) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = rangeMin,
                                            onValueChange = { rangeMin = it },
                                            label = { Text(if (isAr) "من" else "Min") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = rangeMax,
                                            onValueChange = { rangeMax = it },
                                            label = { Text(if (isAr) "إلى" else "Max") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                } else {
                                    OutlinedTextField(
                                        value = query,
                                        onValueChange = { query = it },
                                        label = { Text(if (isAr) "القيمة (أو بايتات مثل DE AD BE EF)" else "Value (or bytes like DE AD BE EF)") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MemoryValueType.entries.forEach { t ->
                                        FilterChip(
                                            selected = valueType == t,
                                            onClick = { valueType = t },
                                            label = { Text(t.label) }
                                        )
                                    }
                                }
                                if (!isRangeMode) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CompareMode.entries.forEach { m ->
                                            FilterChip(
                                                selected = compareMode == m,
                                                onClick = { compareMode = m },
                                                label = { Text(m.name) }
                                            )
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            if (isRangeMode) {
                                                val minV = rangeMin.toDoubleOrNull() ?: 0.0
                                                val maxV = rangeMax.toDoubleOrNull() ?: 100.0
                                                onRangeSearch(minV, maxV, valueType, false)
                                            } else {
                                                onSearch(query, valueType, compareMode, false)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.Search, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isAr) "فحص جديد" else "New Scan")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (isRangeMode) {
                                                val minV = rangeMin.toDoubleOrNull() ?: 0.0
                                                val maxV = rangeMax.toDoubleOrNull() ?: 100.0
                                                onRangeSearch(minV, maxV, valueType, true)
                                            } else {
                                                onSearch(query, valueType, compareMode, true)
                                            }
                                        },
                                        enabled = results.isNotEmpty(),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (isAr) "تضييق" else "Refine")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onSimulateTick,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (isAr) "تحديث دورة القيم في ساحة الاختبار" else "Tick Internal Arena State")
                                }
                            }
                        }
                    }

                    items(results, key = { "${it.offset}_${it.valueType}" }) { cell ->
                        MemoryCellCard(
                            cell = cell,
                            onEdit = { editTarget = cell },
                            onToggleWatch = { onToggleWatch(cell.offset) }
                        )
                    }
                }
            }
            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(watchedCells, key = { it.offset }) { cell ->
                        MemoryCellCard(
                            cell = cell,
                            onEdit = { editTarget = cell },
                            onToggleWatch = { onToggleWatch(cell.offset) }
                        )
                    }
                }
            }
            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            regions.forEach { r ->
                                FilterChip(
                                    selected = selectedRegion == r.name,
                                    onClick = { onSelectRegion(r.name) },
                                    label = { Text(r.name) }
                                )
                            }
                        }
                    }
                    item {
                        WarmCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = hexDump,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                }
            }
            3 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        WarmCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (isAr) "حفظ لقطة ذاكرة مسمّاة" else "Capture Named Snapshot",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                OutlinedTextField(
                                    value = snapshotLabel,
                                    onValueChange = { snapshotLabel = it },
                                    label = { Text(if (isAr) "اسم اللقطة (مثل before_edit)" else "Snapshot Label (e.g. before_edit)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        onCaptureSnapshot(snapshotLabel)
                                        snapshotLabel = ""
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (isAr) "التقاط لقطة الآن" else "Capture Snapshot Now")
                                }
                            }
                        }
                    }
                    items(snapshots, key = { it.id }) { snap ->
                        WarmCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(snap.label, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "${snap.sizeBytes} B • SHA-256: ${snap.sha256.take(16)}…",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = { onCompareSnapshot(snap.id) }) {
                                            Text(if (isAr) "مقارنة" else "Compare")
                                        }
                                        TextButton(onClick = { onDeleteSnapshot(snap.id) }) {
                                            Text(if (isAr) "حذف" else "Del", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (snapshotDiffEntries.isNotEmpty()) {
                        item {
                            Text(
                                text = if (isAr) "نتيجة المقارنة قبل / بعد (${snapshotDiffEntries.size})" else "Before / After Diff (${snapshotDiffEntries.size})",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        items(snapshotDiffEntries, key = { "diff_${it.offset}" }) { d ->
                            WarmCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "${d.addressHex}${d.label?.let { " ($it)" } ?: ""}: ${d.beforeInt32} → ${d.afterInt32} (Δ=${if (d.delta >= 0) "+" else ""}${d.delta}, uint32=${d.afterUint32})",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                    if (scanHistory.isNotEmpty()) {
                        item {
                            Text(
                                text = if (isAr) "سجل عمليات البحث (${scanHistory.size})" else "Scan History (${scanHistory.size})",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(scanHistory, key = { it.id }) { s ->
                            WarmCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("${s.valueType} • ${s.queryText} (${s.compareMode})", style = MaterialTheme.typography.bodySmall)
                                        Text(s.targetRegion, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    PillBadge(
                                        text = "${s.hitsCount} hits",
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
            4 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        WarmCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "HOST_ANDROID_PROCESS (/proc/self/maps & /proc/self/status)",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Bold
                                )
                                ownTelemetry?.let { t ->
                                    Text(
                                        text = "PID=${t.pid} | UID=${t.uid} | TracerPid=${t.tracerPid} | Threads=${t.threads}\nVmRSS=${t.vmRss} | VmSize=${t.vmSize}\nJVM Heap: ${t.heapUsedMb}/${t.heapTotalMb} MB (max ${t.heapMaxMb} MB)",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                                Text(
                                    text = "GUEST_VIRTUAL_ANDROID_PROCESS: $guestAccessStatus",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.5.sp,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = mapPermFilter,
                                        onValueChange = { mapPermFilter = it },
                                        label = { Text(if (isAr) "صلاحية (r/w/x)" else "Perm (r/w/x)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.42f)
                                    )
                                    OutlinedTextField(
                                        value = mapNameFilter,
                                        onValueChange = { mapNameFilter = it },
                                        label = { Text(if (isAr) "تصفية المسار" else "Filter Path") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.58f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onFilterMaps(mapPermFilter, mapNameFilter) },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (isAr) "تصفية الخريطة" else "Filter Maps")
                                    }
                                    OutlinedButton(onClick = onRefreshDiagnostics, modifier = Modifier.weight(1f)) {
                                        Text(if (isAr) "تحديث" else "Refresh")
                                    }
                                }
                            }
                        }
                    }
                    if (snapshotDiffText.isNotBlank()) {
                        item {
                            WarmCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = snapshotDiffText,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                    if (parsedProcessMaps.isNotEmpty()) {
                        items(parsedProcessMaps.take(80), key = { "${it.startAddr}_${it.offset}_${it.inode}" }) { m ->
                            WarmCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${m.startAddr}-${m.endAddr} [${m.permissions}] ${m.offset}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.5.sp,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = m.pathname,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            WarmCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = ownProcessMaps.joinToString("\n").ifBlank { "No maps loaded." },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    lineHeight = 13.sp,
                                    modifier = Modifier
                                        .padding(12.dp)
                                        .horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editTarget?.let { cell ->
        var newVal by remember { mutableStateOf(cell.currentValue) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("${if (isAr) "تعديل عنوان اختباري" else "Edit Sandbox Value"} ${cell.addressHex}") },
            text = {
                OutlinedTextField(
                    value = newVal,
                    onValueChange = { newVal = it },
                    label = { Text(cell.label ?: cell.valueType.label) },
                    singleLine = true
                )
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text(if (isAr) "إلغاء" else "Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onWriteValue(cell.offset, cell.valueType, newVal)
                        editTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text(if (isAr) "تطبيق" else "Apply")
                }
            }
        )
    }
}

@Composable
private fun MemoryCellCard(
    cell: MemoryCellResult,
    onEdit: () -> Unit,
    onToggleWatch: () -> Unit
) {
    WarmCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${cell.addressHex} ${cell.label?.let { "• $it" } ?: ""}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${cell.valueType.label}: ${cell.currentValue} (prev: ${cell.previousValue})",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            IconButton(onClick = onToggleWatch) {
                Icon(
                    imageVector = if (cell.isWatched) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = "Watch",
                    tint = if (cell.isWatched) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "Edit value")
            }
        }
    }
}
