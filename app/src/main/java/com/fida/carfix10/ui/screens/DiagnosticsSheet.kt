package com.fida.carfix10.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.ui.theme.LocalFidaPalette

private data class CheckItem(
    val id: String,
    val label: String,
    val required: Boolean,
    val ok: Boolean,
    val onFix: () -> Unit
)

@Composable
fun DiagnosticsSheet(
    state: DashboardUiState,
    onClose: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onStartTripService: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onIgnoreBatteryOpt: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestContacts: () -> Unit = {},
    onSetHomeTheme: () -> Unit = {},
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    val palette = LocalFidaPalette.current
    val str = AppStrings.get(state.config.lang)
    val perms = state.permStatus
    val taps = remember { mutableStateMapOf<String, Int>() }

    fun tapWithFallback(id: String, first: () -> Unit) {
        val count = (taps[id] ?: 0) + 1
        taps[id] = count
        if (count == 1) first() else onOpenAppSettings()
    }

    val items = listOf(
        CheckItem(
            id = "fine",
            label = str.diagFineLoc,
            required = true,
            ok = perms.fineLocation,
            onFix = { tapWithFallback("fine", onRequestLocation) }
        ),
        CheckItem(
            id = "gpsOn",
            label = str.diagGpsSwitch,
            required = true,
            ok = perms.gpsEnabled,
            onFix = onOpenLocationSettings
        ),
        CheckItem(
            id = "svc",
            label = str.diagTripService,
            required = true,
            ok = perms.serviceRunning,
            onFix = onStartTripService
        ),
        CheckItem(
            id = "bg",
            label = str.diagBgLoc,
            required = false,
            ok = perms.backgroundLocation,
            onFix = { tapWithFallback("bg", onRequestBackgroundLocation) }
        ),
        CheckItem(
            id = "batt",
            label = str.diagBattery,
            required = false,
            ok = perms.ignoringBatteryOpt,
            onFix = onIgnoreBatteryOpt
        ),
        CheckItem(
            id = "mic",
            label = str.diagMic,
            required = false,
            ok = perms.microphone,
            onFix = { tapWithFallback("mic", onRequestMic) }
        ),
        CheckItem(
            id = "contacts",
            label = str.diagContacts,
            required = false,
            ok = perms.contacts,
            onFix = { tapWithFallback("contacts", onRequestContacts) }
        ),
        CheckItem(
            id = "homeTheme",
            label = str.diagHomeTheme,
            required = false,
            ok = perms.isDefaultHome,
            onFix = onSetHomeTheme
        )
    )

    val allRequiredOk = items.filter { it.required }.all { it.ok }
    val summary = when {
        allRequiredOk && state.gpsState == 3 -> str.diagReady
        allRequiredOk -> str.diagSearching
        else -> str.diagMissing
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = str.diagTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textMuted
            )
            Spacer(modifier = Modifier.height(14.dp))

            items.forEach { item ->
                val prefix = when {
                    item.ok -> "✅ "
                    item.required -> "❌ "
                    else -> "⚠️ "
                }
                val textColor = when {
                    item.ok -> palette.textPrimary
                    item.required -> Color(0xFFFFB3C0)
                    else -> Color(0xFFFFE2A6)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, Color(0x14FFFFFF))
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = prefix + item.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor,
                        modifier = Modifier.weight(1f)
                    )
                    if (!item.ok) {
                        SecondarySettingsButton(
                            text = str.diagFixBtn,
                            onClick = item.onFix
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondarySettingsButton(
                    text = str.diagOpenAppSettings,
                    onClick = onOpenAppSettings
                )
                PrimaryGradientButton(
                    text = str.backBtn,
                    onClick = onClose,
                    modifier = Modifier.testTag("diagnostics_close_button")
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = str.diagHeader,
                style = MaterialTheme.typography.titleSmall,
                color = palette.accent1
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0E1730))
                    .border(1.dp, palette.borderSoft, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = state.diagnosticsText,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
