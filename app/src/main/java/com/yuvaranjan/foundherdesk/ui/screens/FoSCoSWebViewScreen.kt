package com.yuvaranjan.foundherdesk.ui.screens

import android.net.Uri
import android.webkit.ValueCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.yuvaranjan.foundherdesk.data.AppUiState
import com.yuvaranjan.foundherdesk.data.AppViewModel
import com.yuvaranjan.foundherdesk.data.LocalizedStrings
import com.yuvaranjan.foundherdesk.ui.theme.CheckpointAmber
import com.yuvaranjan.foundherdesk.ui.theme.CheckpointAmberTint
import com.yuvaranjan.foundherdesk.ui.theme.DeepTeal
import com.yuvaranjan.foundherdesk.ui.theme.SlateDark
import com.yuvaranjan.foundherdesk.ui.theme.SlateMuted
import com.yuvaranjan.foundherdesk.ui.theme.SoftTealTint
import com.yuvaranjan.foundherdesk.ui.theme.SubtleBorder
import com.yuvaranjan.foundherdesk.ui.theme.VerifiedGreen
import com.yuvaranjan.foundherdesk.ui.theme.VerifiedGreenTint
import com.yuvaranjan.foundherdesk.webview.FoSCoSWebViewController

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoSCoSWebViewScreen(viewModel: AppViewModel, state: AppUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        pendingFileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else emptyArray())
        pendingFileCallback = null
    }

    val controller = remember(context) {
        FoSCoSWebViewController(
            context = context,
            viewModel = viewModel,
            scope = scope,
            onLaunchFallbackPicker = { callback ->
                pendingFileCallback = callback
                filePickerLauncher.launch("*/*")
            }
        )
    }

    DisposableEffect(controller) {
        onDispose { controller.destroy() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Slim Co-Pilot Control Bar
        Surface(
            color = SoftTealTint,
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = if (state.autoPilotEnabled) VerifiedGreenTint else Color.White,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (state.autoPilotEnabled) VerifiedGreen else SubtleBorder),
                    modifier = Modifier.clickable { viewModel.setAutoPilotEnabled(!state.autoPilotEnabled) }
                ) {
                    Text(
                        text = if (state.autoPilotEnabled) "Auto: ON" else "Auto: OFF",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (state.autoPilotEnabled) VerifiedGreen else SlateMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Text(
                    text = state.foscosStatus,
                    fontSize = 11.sp,
                    color = SlateDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(onClick = controller::reloadHome, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Reload FoSCoS", tint = SlateMuted, modifier = Modifier.size(18.dp))
                }

                Button(
                    onClick = controller::runAutofillPass,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Fill", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Live Government Portal WebView
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { controller.createWebView() },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Live In-WebView Voice Ask-Back Sheet (for Ward / Sub-Division / any unfilled portal field)
        if (state.missingField.active) {
            val mf = state.missingField
            var answerQuery by remember(mf.selector) { mutableStateOf("") }
            Surface(
                color = Color.White,
                border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.45f)),
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Portal needs: ${mf.label}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::clearMissingField, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Dismiss", tint = SlateMuted, modifier = Modifier.size(18.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                viewModel.toggleMissingFieldMic { sel, value, type ->
                                    controller.fillSingleFieldAndResume(sel, value, type)
                                }
                            },
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isListening) CheckpointAmber else DeepTeal
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (state.isBusy) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = if (state.isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                    contentDescription = "Speak Answer",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (state.isListening) "Stop" else "Speak", fontSize = 12.sp)
                        }

                        OutlinedTextField(
                            value = answerQuery,
                            onValueChange = { answerQuery = it },
                            placeholder = { Text(if (mf.options.isNotEmpty()) "Filter / type..." else "Type ${mf.label}...", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )

                        IconButton(
                            onClick = {
                                val txt = answerQuery
                                answerQuery = ""
                                viewModel.resolveMissingFieldByText(txt) { sel, value, type ->
                                    controller.fillSingleFieldAndResume(sel, value, type)
                                }
                            },
                            enabled = !state.isBusy && answerQuery.isNotBlank()
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Apply", tint = DeepTeal)
                        }
                    }

                    if (mf.options.isNotEmpty()) {
                        val filtered = remember(mf.options, answerQuery) {
                            val q = answerQuery.trim().lowercase()
                            if (q.isBlank()) mf.options.take(18)
                            else mf.options.filter { it.text.lowercase().contains(q) }.take(18)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 120.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                filtered.forEach { opt ->
                                    Surface(
                                        color = SoftTealTint,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.3f)),
                                        modifier = Modifier.clickable {
                                            viewModel.clearMissingField()
                                            controller.fillSingleFieldAndResume(mf.selector, opt.value, mf.fieldType)
                                        }
                                    ) {
                                        Text(
                                            text = opt.text,
                                            fontSize = 11.sp,
                                            color = DeepTeal,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Human-in-the-Loop Checkpoint Banner (OTP / CAPTCHA / Payment / Form A Review)
        if (state.checkpoint.active) {
            Surface(
                color = CheckpointAmberTint,
                border = BorderStroke(1.dp, CheckpointAmber.copy(alpha = 0.45f)),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PanTool, contentDescription = null, tint = CheckpointAmber, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Human Checkpoint: ${state.checkpoint.type}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = CheckpointAmber
                        )
                    }
                    Text(
                        text = state.checkpoint.message,
                        fontSize = 13.sp,
                        color = SlateDark
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.clearCheckpoint() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Hide", fontSize = 12.sp)
                        }
                        Button(
                            onClick = controller::runAutofillPass,
                            colors = ButtonDefaults.buttonColors(containerColor = CheckpointAmber),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.5f)
                        ) {
                            Text(LocalizedStrings.checkpointDoneLabel(state.language), fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
