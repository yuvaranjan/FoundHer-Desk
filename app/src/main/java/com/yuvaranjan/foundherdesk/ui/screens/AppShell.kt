package com.yuvaranjan.foundherdesk.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuvaranjan.foundherdesk.data.AppLanguage
import com.yuvaranjan.foundherdesk.data.AppViewModel
import com.yuvaranjan.foundherdesk.data.LocalizedStrings
import com.yuvaranjan.foundherdesk.ui.theme.DeepTeal
import com.yuvaranjan.foundherdesk.ui.theme.ErrorRed
import com.yuvaranjan.foundherdesk.ui.theme.ErrorRedTint
import com.yuvaranjan.foundherdesk.ui.theme.SlateDark
import com.yuvaranjan.foundherdesk.ui.theme.SlateMuted
import com.yuvaranjan.foundherdesk.ui.theme.SoftTealTint
import com.yuvaranjan.foundherdesk.ui.theme.SubtleBorder
import com.yuvaranjan.foundherdesk.ui.theme.VerifiedGreen
import com.yuvaranjan.foundherdesk.ui.theme.WarmBackground

@Composable
fun AppShell(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsState()
    var showSettings by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = WarmBackground,
        topBar = {
            Surface(color = Color.White, shadowElevation = 1.dp) {
                Column(modifier = Modifier.statusBarsPadding().fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (state.backendOnline) {
                                            true -> VerifiedGreen
                                            false -> ErrorRed
                                            null -> SlateMuted
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "FoundHer Desk",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = SlateDark
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LanguageTogglePill(
                                selected = state.language,
                                onSelect = viewModel::setLanguage
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = "Server Settings",
                                    tint = SlateMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Clean 5-step progress strip
                    val steps = LocalizedStrings.stepNames(state.language)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        steps.forEachIndexed { index, title ->
                            val isActive = index == state.step
                            val isDone = index < state.step
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.goToStep(index) }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            when {
                                                isActive -> DeepTeal
                                                isDone -> VerifiedGreen
                                                else -> SubtleBorder
                                            }
                                        )
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = title,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isActive) DeepTeal else SlateMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!state.errorBanner.isNullOrBlank()) {
                Surface(
                    color = ErrorRedTint,
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.errorBanner.orEmpty(),
                            color = ErrorRed,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::clearError, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Dismiss", tint = ErrorRed, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (state.step) {
                    0 -> IntakeScreen(viewModel = viewModel, state = state)
                    1 -> ReviewScreen(viewModel = viewModel, state = state)
                    2 -> FoSCoSWebViewScreen(viewModel = viewModel, state = state)
                }
            }
        }
    }

    if (showSettings) {
        BackendSettingsDialog(
            currentUrl = state.backendUrl,
            isOnline = state.backendOnline,
            onDismiss = { showSettings = false },
            onSave = { newUrl ->
                viewModel.setBackendUrl(newUrl)
                showSettings = false
            }
        )
    }
}

@Composable
private fun LanguageTogglePill(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    Surface(
        color = Color(0xFFF3F4F6),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, SubtleBorder)
    ) {
        Row(modifier = Modifier.padding(2.dp)) {
            AppLanguage.entries.forEach { lang ->
                val active = lang == selected
                Surface(
                    color = if (active) Color.White else Color.Transparent,
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = if (active) 1.dp else 0.dp,
                    modifier = Modifier.clickable { onSelect(lang) }
                ) {
                    Text(
                        text = lang.label,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) DeepTeal else SlateMuted,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BackendSettingsDialog(
    currentUrl: String,
    isOnline: Boolean?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var draftUrl by remember { mutableStateOf(currentUrl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Backend Connection", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Status: " + when (isOnline) {
                        true -> "Connected"
                        false -> "Unreachable (start uvicorn & run adb reverse tcp:8000 tcp:8000)"
                        null -> "Checking..."
                    },
                    fontSize = 13.sp,
                    color = if (isOnline == true) VerifiedGreen else SlateMuted
                )
                OutlinedTextField(
                    value = draftUrl,
                    onValueChange = { draftUrl = it },
                    label = { Text("FastAPI URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { draftUrl = "http://127.0.0.1:8000" },
                        modifier = Modifier.weight(1f)
                    ) { Text("USB (adb)", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { draftUrl = "http://10.0.2.2:8000" },
                        modifier = Modifier.weight(1f)
                    ) { Text("Emulator", fontSize = 12.sp) }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draftUrl) }) { Text("Save & Test") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
