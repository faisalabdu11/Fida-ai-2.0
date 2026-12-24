package com.fida.carfix10.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.R
import com.fida.carfix10.data.AppConfig
import com.fida.carfix10.data.AppLanguage
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.AppThemeId
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.paletteFromCustomRgb

@Composable
fun SettingsSheet(
    state: DashboardUiState,
    onClose: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onUpdateConfig: ((AppConfig) -> AppConfig) -> Unit,
    onSetTheme: (AppThemeId) -> Unit,
    onSetCustomRgb: (Int, Int, Int) -> Unit,
    onAddKeys: (String, () -> Unit) -> Unit,
    onRemoveKey: (String) -> Unit,
    onMarkTankFull: () -> Unit,
    onResetTrip: () -> Unit,
    onSetOdoKm: (Double) -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onIgnoreBatteryOpt: () -> Unit,
    onSetHomeTheme: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    val palette = LocalFidaPalette.current
    val cfg = state.config
    val str = AppStrings.get(cfg.lang)
    val scroll = rememberScrollState()

    var keyInput by remember { mutableStateOf("") }
    var tolInput by remember(cfg.toleranceKmh) { mutableStateOf(cfg.toleranceKmh.toString()) }
    var capInput by remember(cfg.capSpeedKmh) { mutableStateOf(cfg.capSpeedKmh.toString()) }
    var calInput by remember(cfg.calibrationPct) { mutableStateOf(cfg.calibrationPct.toString()) }
    var fullInput by remember(cfg.fullTankRangeKm) { mutableStateOf(cfg.fullTankRangeKm.toInt().toString()) }
    var odoInput by remember { mutableStateOf("") }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = str.settingsTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary
            )

            // VOICE
            SectionHeader(str.sectionVoice)
            Text(str.voiceLanguage, style = MaterialTheme.typography.bodyMedium, color = palette.textMuted)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { lang ->
                    val selected = cfg.lang == lang
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.accent1.copy(alpha = 0.22f) else Color(0xFF101A38))
                            .border(1.5.dp, if (selected) palette.accent1 else palette.borderSoft, RoundedCornerShape(10.dp))
                            .clickable { onUpdateConfig { it.copy(lang = lang) } }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = lang.nativeLabel,
                            color = palette.textPrimary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            CheckRow(str.speakReplies, cfg.speak) { v -> onUpdateConfig { it.copy(speak = v) } }
            CheckRow(str.handsFree, cfg.handsFree) { v ->
                onUpdateConfig { it.copy(handsFree = v) }
            }
            CheckRow(str.wakeWordOnly, cfg.wakeWord) { v ->
                onUpdateConfig { it.copy(wakeWord = v) }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${str.speechSpeedLabel}: ${String.format(java.util.Locale.US, "%.2fx", cfg.speechRate)}",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted
            )
            Slider(
                value = cfg.speechRate,
                onValueChange = { r -> onUpdateConfig { it.copy(speechRate = r.coerceIn(0.65f, 1.5f)) } },
                valueRange = 0.65f..1.5f,
                colors = SliderDefaults.colors(thumbColor = palette.accent1, activeTrackColor = palette.accent1)
            )
            if (state.availableVoices.isNotEmpty()) {
                Text(str.voiceSelectLabel, style = MaterialTheme.typography.bodyMedium, color = palette.textMuted)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val options = listOf("" to str.voiceDefault) + state.availableVoices.take(3).map { it to it.takeLast(10) }
                    options.forEach { (voiceKey, label) ->
                        val selected = cfg.ttsVoiceName == voiceKey
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) palette.accent1.copy(alpha = 0.22f) else Color(0xFF101A38))
                                .border(1.dp, if (selected) palette.accent1 else palette.borderSoft, RoundedCornerShape(10.dp))
                                .clickable { onUpdateConfig { it.copy(ttsVoiceName = voiceKey) } }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = palette.textPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }

            // THEME / RGB DISPLAY
            SectionHeader(str.sectionTheme)
            CheckRow(str.nightModeLabel, cfg.nightMode) { v ->
                onUpdateConfig { it.copy(nightMode = v) }
            }
            val themes = AppThemeId.entries
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in themes.chunked(2)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { t ->
                            ThemeOptionCard(
                                themeId = t,
                                label = AppStrings.themeLabel(cfg.lang, t),
                                selected = cfg.themeId == t,
                                onClick = { onSetTheme(t) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            if (cfg.themeId == AppThemeId.CUSTOM) {
                Spacer(modifier = Modifier.height(10.dp))
                val preview = paletteFromCustomRgb(cfg.customR, cfg.customG, cfg.customB)
                RgbSliderRow("${str.rgbRed}: ${cfg.customR}", cfg.customR, Color(0xFFFF4D4D)) {
                    onSetCustomRgb(it, cfg.customG, cfg.customB)
                }
                RgbSliderRow("${str.rgbGreen}: ${cfg.customG}", cfg.customG, Color(0xFF4ADE80)) {
                    onSetCustomRgb(cfg.customR, it, cfg.customB)
                }
                RgbSliderRow("${str.rgbBlue}: ${cfg.customB}", cfg.customB, Color(0xFF58D6FF)) {
                    onSetCustomRgb(cfg.customR, cfg.customG, it)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.horizontalGradient(listOf(preview.accent1, preview.accent2, preview.accent3)))
                )
            }

            // DASHBOARD BAR SIZES
            SectionHeader(str.sectionPanelSizes)
            PanelSizeSliderRow(
                label = str.panelSizeAvatar,
                value = cfg.avatarSizeWeight,
                accent = palette.accent1,
                testTag = "size_slider_avatar"
            ) { v -> onUpdateConfig { it.copy(avatarSizeWeight = v) } }
            PanelSizeSliderRow(
                label = str.panelSizeSpeedo,
                value = cfg.speedoSizeWeight,
                accent = palette.accent2,
                testTag = "size_slider_speedo"
            ) { v -> onUpdateConfig { it.copy(speedoSizeWeight = v) } }
            PanelSizeSliderRow(
                label = str.panelSizeMetrics,
                value = cfg.metricsSizeWeight,
                accent = palette.accent3,
                testTag = "size_slider_metrics"
            ) { v -> onUpdateConfig { it.copy(metricsSizeWeight = v) } }
            PanelSizeSliderRow(
                label = str.panelSizeMap,
                value = cfg.mapSizeWeight,
                accent = palette.ok,
                testTag = "size_slider_map"
            ) { v -> onUpdateConfig { it.copy(mapSizeWeight = v) } }
            Spacer(modifier = Modifier.height(6.dp))
            SecondarySettingsButton(
                text = str.panelSizeReset,
                onClick = {
                    onUpdateConfig {
                        it.copy(
                            avatarSizeWeight = 1.75f,
                            metricsSizeWeight = 0.90f,
                            speedoSizeWeight = 1.42f,
                            mapSizeWeight = 0.93f
                        )
                    }
                },
                modifier = Modifier.testTag("reset_panel_sizes_button")
            )

            // GPS CHECK
            SectionHeader(str.sectionGpsCheck)
            PrimaryGradientButton(
                text = str.openGpsCheck,
                onClick = onOpenDiagnostics,
                modifier = Modifier.testTag("open_diagnostics_button")
            )

            // AI KEYS
            SectionHeader(str.sectionAiKeys)
            Text(
                text = str.aiKeysNote,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (state.aiKeys.isEmpty()) {
                Text(
                    text = str.noAiKeys,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted
                )
            } else {
                state.aiKeys.forEach { k ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.5.dp, Color(0x14FFFFFF))
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${if (k.isTemporarilyBlocked) "⚠️" else "✅"} ${k.name} · ${k.model.ifBlank { "?" }} · ${k.maskedTail}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemoveKey(k.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_remove_key),
                                tint = palette.bad,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                placeholder = { Text(str.pasteKeyHint, color = palette.textMuted) },
                minLines = 2,
                colors = settingsFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_key_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            SecondarySettingsButton(
                text = if (state.keyAddBusy) str.testing else str.addAndTest,
                enabled = !state.keyAddBusy,
                onClick = { onAddKeys(keyInput) { keyInput = "" } }
            )
            if (state.keyAddStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.keyAddStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted
                )
            }

            // SPEED ALERTS
            SectionHeader(str.sectionSpeedAlerts)
            CheckRow(str.lookupRoadLimit, cfg.lookupLimits) { v ->
                onUpdateConfig { it.copy(lookupLimits = v) }
            }
            CheckRow(str.announceNewLimit, cfg.announceLimits) { v ->
                onUpdateConfig { it.copy(announceLimits = v) }
            }
            NumberSettingRow(
                label = str.limitTolerance,
                value = tolInput,
                onValueChange = {
                    tolInput = it
                    it.toIntOrNull()?.let { n -> onUpdateConfig { c -> c.copy(toleranceKmh = n.coerceIn(0, 30)) } }
                }
            )
            NumberSettingRow(
                label = str.maxAlertSpeed,
                value = capInput,
                onValueChange = {
                    capInput = it
                    it.toIntOrNull()?.let { n -> onUpdateConfig { c -> c.copy(capSpeedKmh = n.coerceIn(60, 240)) } }
                }
            )
            NumberSettingRow(
                label = str.speedCalibration,
                value = calInput,
                onValueChange = {
                    calInput = it
                    it.toDoubleOrNull()?.let { n -> onUpdateConfig { c -> c.copy(calibrationPct = n.coerceIn(-20.0, 20.0)) } }
                }
            )
            Text(
                text = str.limitSignNote,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted,
                modifier = Modifier.padding(top = 4.dp)
            )

            // TRIP & FUEL
            SectionHeader(str.sectionTripFuel)
            NumberSettingRow(
                label = str.fullTankRange,
                value = fullInput,
                onValueChange = {
                    fullInput = it
                    it.toDoubleOrNull()?.let { n -> onUpdateConfig { c -> c.copy(fullTankRangeKm = n.coerceIn(50.0, 1500.0)) } }
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondarySettingsButton(
                    text = state.tankFeedbackText ?: str.tankFullBtn,
                    onClick = onMarkTankFull
                )
                SecondarySettingsButton(
                    text = state.tripResetFeedbackText ?: str.tripResetBtn,
                    onClick = onResetTrip
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = odoInput,
                    onValueChange = { odoInput = it },
                    label = { Text(str.odoSetLabel, color = palette.textMuted) },
                    placeholder = { Text(str.odoHint, color = palette.textMuted) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = settingsFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                SecondarySettingsButton(
                    text = str.odoSaveBtn,
                    onClick = {
                        odoInput.toDoubleOrNull()?.takeIf { it >= 0.0 }?.let {
                            onSetOdoKm(it)
                            odoInput = ""
                        }
                    }
                )
            }

            // GPS PERMISSIONS
            SectionHeader(str.sectionGpsPerms)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondarySettingsButton(
                    text = str.bgLocationBtn,
                    onClick = onRequestBackgroundLocation
                )
                SecondarySettingsButton(
                    text = str.ignoreBatteryBtn,
                    onClick = onIgnoreBatteryOpt
                )
            }

            // ALWAYS-ON HOME THEME / LAUNCHER
            SectionHeader(str.sectionAlwaysOn)
            Text(
                text = str.alwaysOnNote,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            SecondarySettingsButton(
                text = if (state.permStatus.isDefaultHome) str.homeThemeActive else str.setHomeThemeBtn,
                onClick = onSetHomeTheme,
                modifier = Modifier.testTag("set_home_theme_button")
            )

            Spacer(modifier = Modifier.height(20.dp))
            PrimaryGradientButton(
                text = str.backBtn,
                onClick = onClose,
                modifier = Modifier.testTag("settings_close_button")
            )
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    val palette = LocalFidaPalette.current
    Spacer(modifier = Modifier.height(20.dp))
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.titleSmall,
        color = palette.accent1
    )
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalFidaPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = palette.accent1,
                checkmarkColor = Color(0xFF04101E),
                uncheckedColor = palette.textMuted
            )
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textPrimary
        )
    }
}

@Composable
private fun ThemeOptionCard(
    themeId: AppThemeId,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    val swatch = when (themeId) {
        AppThemeId.NEON -> listOf(Color(0xFF58D6FF), Color(0xFF8F7BFF), Color(0xFFFF5FA8))
        AppThemeId.RGB -> listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)
        AppThemeId.PINK -> listOf(Color(0xFFFF7AC8), Color(0xFFFFB3DE), Color(0xFFFFD36B))
        AppThemeId.RED -> listOf(Color(0xFFFF4D4D), Color(0xFFFF9A3C), Color(0xFFFFD36B))
        AppThemeId.GREEN -> listOf(Color(0xFF4ADE80), Color(0xFF22D3EE), Color(0xFFA3E635))
        AppThemeId.CUSTOM -> listOf(Color(0xFFFF5500), Color(0xFFFFD36B), Color(0xFF58D6FF))
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF101A38))
            .border(2.dp, if (selected) palette.accent1 else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Brush.horizontalGradient(swatch))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = palette.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun RgbSliderRow(label: String, value: Int, color: Color, onValueChange: (Int) -> Unit) {
    val palette = LocalFidaPalette.current
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = palette.textMuted)
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt()) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color)
        )
    }
}

@Composable
private fun PanelSizeSliderRow(
    label: String,
    value: Float,
    accent: Color,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    val palette = LocalFidaPalette.current
    val pct = (value * 100f).toInt()
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
        }
        Slider(
            value = value,
            onValueChange = { onValueChange(it.coerceIn(0.55f, 2.20f)) },
            valueRange = 0.55f..2.20f,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun NumberSettingRow(label: String, value: String, onValueChange: (String) -> Unit) {
    val palette = LocalFidaPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = palette.textMuted) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = settingsFieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    )
}

@Composable
private fun settingsFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LocalFidaPalette.current.textPrimary,
    unfocusedTextColor = LocalFidaPalette.current.textPrimary,
    focusedContainerColor = Color(0xFF0E1730),
    unfocusedContainerColor = Color(0xFF0E1730),
    focusedBorderColor = LocalFidaPalette.current.accent1,
    unfocusedBorderColor = LocalFidaPalette.current.borderSoft,
    cursorColor = LocalFidaPalette.current.accent1
)

@Composable
fun PrimaryGradientButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalFidaPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(palette.accent1, palette.accent2)))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Color(0xFF04101E),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
fun SecondarySettingsButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val palette = LocalFidaPalette.current
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF16224A),
            contentColor = palette.textPrimary
        ),
        modifier = modifier.border(1.dp, palette.borderSoft, RoundedCornerShape(12.dp))
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}
