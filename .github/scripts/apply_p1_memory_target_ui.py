from pathlib import Path
import sys
root = Path(sys.argv[1]).resolve()
src = root / "app/src/main/java/com/example"
def patch(path, old, new, label):
    data = path.read_text(encoding="utf-8")
    if data.count(old) != 1:
        raise SystemExit(label + ": anchor count " + str(data.count(old)))
    path.write_text(data.replace(old, new, 1), encoding="utf-8")
p = src / "ui/screens/MemorySandboxScreen.kt"
if "import androidx.compose.material3.Checkbox\n" not in p.read_text(encoding="utf-8"):
    patch(p, 'import androidx.compose.material3.Button\n', 'import androidx.compose.material3.Button\nimport androidx.compose.material3.Checkbox\n', "checkbox import")

# These parameters and state holders are already part of the canonical Memory Lab
# screen. Verify them rather than attempting to insert duplicate declarations.
data = p.read_text(encoding="utf-8")
required_parameters = (
    "targetConnected: Boolean", "targetBusy: Boolean", "targetStatus: String",
    "targetValues: Map<String, String>", "targetAudit: List<String>",
    "onConnectTarget: () -> Unit", "onDisconnectTarget: () -> Unit",
    "onRefreshTarget: () -> Unit", "onWriteTargetValue: (String, String) -> Unit"
)
missing_parameters = [item for item in required_parameters if item not in data]
if missing_parameters:
    raise SystemExit("Existing Memory Lab target parameter(s) missing: " + ", ".join(missing_parameters))

required_state = (
    'var scopeConfirmed by remember { mutableStateOf(false) }',
    'var selectedTargetValue by remember { mutableStateOf("player.hp") }',
    'var targetWriteValue by remember { mutableStateOf("") }'
)
missing_state = [item for item in required_state if item not in data]
if missing_state:
    raise SystemExit("Existing Memory Lab target state missing: " + ", ".join(missing_state))

# Add only the presentation panel; do not duplicate parameters or state.
if "Separate Test Target (Binder)" not in data:
    patch(p, '''        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {''', '''        WarmCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {''', "panel")
else:
    print("P1_MEMORY_TARGET_UI_PANEL_ALREADY_PRESENT=true")

print("P1_MEMORY_TARGET_UI_PANEL_APPLIED=true")
patch(p, '''        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {''', '''        WarmCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {''', "panel")
print("P1_MEMORY_TARGET_UI_PANEL_APPLIED=true")
