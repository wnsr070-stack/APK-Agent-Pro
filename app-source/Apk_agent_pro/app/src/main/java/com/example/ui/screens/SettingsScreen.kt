package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProviderConfig
import com.example.ui.components.PillBadge
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    language: AppLanguage,
    themeMode: ThemeMode,
    providerConfig: AiProviderConfig,
    isTestingConnection: Boolean,
    testConnectionResult: String?,
    onChangeLanguage: (AppLanguage) -> Unit,
    onChangeTheme: (ThemeMode) -> Unit,
    onSaveProvider: (
        endpointUrl: String,
        apiKeyInput: String,
        modelName: String,
        freeModelMode: Boolean,
        fallbackEndpointUrl: String,
        requireConsent: Boolean
    ) -> Unit,
    onClearApiKey: () -> Unit,
    onTestConnection: (endpointUrl: String, apiKeyInput: String, modelName: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.ARABIC
    val semantic = LocalSemanticColors.current

    var endpointUrl by remember(providerConfig.endpointUrl) { mutableStateOf(providerConfig.endpointUrl) }
    var apiKeyInput by remember { mutableStateOf("") }
    var modelName by remember(providerConfig.modelName) { mutableStateOf(providerConfig.modelName) }
    var freeModelMode by remember(providerConfig.freeModelMode) { mutableStateOf(providerConfig.freeModelMode) }
    var fallbackUrl by remember(providerConfig.fallbackEndpointUrl) { mutableStateOf(providerConfig.fallbackEndpointUrl) }
    var requireConsent by remember(providerConfig.requireConsentBeforeSend) { mutableStateOf(providerConfig.requireConsentBeforeSend) }
    var showAdvancedRouting by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = if (isAr) "الإعدادات" else "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // AI Provider Card — strictly 3 main fields per specification!
        item {
            WarmCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAr) "إعدادات مزود الذكاء الاصطناعي" else "AI Provider Settings",
                            style = MaterialTheme.typography.titleMedium
                        )
                        PillBadge(
                            text = if (providerConfig.hasApiKey) "KEYSTORE OK" else "NOT SET",
                            containerColor = if (providerConfig.hasApiKey) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (providerConfig.hasApiKey) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // 1. Provider URL / Service Endpoint
                    OutlinedTextField(
                        value = endpointUrl,
                        onValueChange = { endpointUrl = it },
                        label = { Text(if (isAr) "1. Provider URL / Service Endpoint" else "1. Provider URL / Service Endpoint") },
                        placeholder = { Text("https://api.openai.com/v1") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_url_input")
                    )

                    // 2. API Key (NEVER shown in full after saving)
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(if (isAr) "2. API Key" else "2. API Key") },
                        placeholder = {
                            Text(
                                if (providerConfig.hasApiKey) providerConfig.apiKeyMasked
                                else "sk-..."
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_key_input")
                    )

                    if (providerConfig.hasApiKey) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${if (isAr) "المفتاح المحفوظ (مخفي):" else "Saved key (masked):"} ${providerConfig.apiKeyMasked}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            TextButton(onClick = onClearApiKey) {
                                Text(if (isAr) "حذف المفتاح" else "Clear", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    // 3. Model Name
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        label = { Text(if (isAr) "3. Model Name" else "3. Model Name") },
                        placeholder = { Text("gpt-4o-mini / llama-3.1-8b-instruct") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_model_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                onSaveProvider(endpointUrl, apiKeyInput, modelName, freeModelMode, fallbackUrl, requireConsent)
                                apiKeyInput = ""
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_provider_button")
                        ) {
                            Text(if (isAr) "Save Settings" else "Save Settings")
                        }
                        OutlinedButton(
                            onClick = { onTestConnection(endpointUrl, apiKeyInput, modelName) },
                            enabled = !isTestingConnection && endpointUrl.isNotBlank(),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_connection_button")
                        ) {
                            if (isTestingConnection) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(2.dp))
                            } else {
                                Text("Test Connection")
                            }
                        }
                    }

                    testConnectionResult?.let { result ->
                        val ok = result.startsWith("OK:")
                        Surface(
                            color = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = result,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ok) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    TextButton(onClick = { showAdvancedRouting = !showAdvancedRouting }) {
                        Text(
                            text = if (showAdvancedRouting) (if (isAr) "إخفاء خيارات التوجيه والخصوصية" else "Hide routing & privacy options")
                            else (if (isAr) "خيارات Free Mode والتوجيه والخصوصية" else "Free Mode, Fallback & Privacy options"),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    if (showAdvancedRouting) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Free Model Mode (:free suffix)", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = freeModelMode, onCheckedChange = { freeModelMode = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (isAr) "طلب موافقة قبل إرسال أي ملف" else "Require consent before sending files", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = requireConsent, onCheckedChange = { requireConsent = it })
                        }
                        OutlinedTextField(
                            value = fallbackUrl,
                            onValueChange = { fallbackUrl = it },
                            label = { Text("Fallback Endpoint URL (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Text(
                        text = if (isAr) "يتم تشفير مفتاح API محلياً باستخدام Android Keystore AES-256-GCM ولا يُعرض كاملاً بعد الحفظ."
                        else "API keys are encrypted locally with Android Keystore AES-256-GCM and never shown in full after saving.",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.statusInfo
                    )
                }
            }
        }

        // Language & Theme Card
        item {
            WarmCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (isAr) "المظهر واللغة" else "Appearance & Language", style = MaterialTheme.typography.titleMedium)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = language == lang
                            Surface(
                                onClick = { onChangeLanguage(lang) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "${lang.displayName} (${if (lang.isRtl) "RTL" else "LTR"})",
                                    color = if (selected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = themeMode == mode
                            Surface(
                                onClick = { onChangeTheme(mode) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = when (mode) {
                                        ThemeMode.LIGHT -> if (isAr) "فاتح" else "Light"
                                        ThemeMode.DARK -> if (isAr) "داكن" else "Dark"
                                        ThemeMode.SYSTEM -> if (isAr) "تلقائي" else "System"
                                    },
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
