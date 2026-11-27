package com.yuvaranjan.foundherdesk.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.yuvaranjan.foundherdesk.data.AppLanguage
import com.yuvaranjan.foundherdesk.data.AppUiState
import com.yuvaranjan.foundherdesk.data.AppViewModel
import com.yuvaranjan.foundherdesk.data.LocalizedStrings
import com.yuvaranjan.foundherdesk.data.VoiceMode
import com.yuvaranjan.foundherdesk.ui.theme.CheckpointAmber
import com.yuvaranjan.foundherdesk.ui.theme.CheckpointAmberTint
import com.yuvaranjan.foundherdesk.ui.theme.DeepTeal
import com.yuvaranjan.foundherdesk.ui.theme.SlateDark
import com.yuvaranjan.foundherdesk.ui.theme.SlateMuted
import com.yuvaranjan.foundherdesk.ui.theme.SoftTealTint
import com.yuvaranjan.foundherdesk.ui.theme.SubtleBorder
import com.yuvaranjan.foundherdesk.ui.theme.VerifiedGreen
import com.yuvaranjan.foundherdesk.ui.theme.VerifiedGreenTint
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntakeScreen(viewModel: AppViewModel, state: AppUiState) {
    val context = LocalContext.current
    var typedInput by remember { mutableStateOf("") }
    var pendingSlot by remember { mutableStateOf("id_proof") }
    var pendingDocType by remember { mutableStateOf<String?>("aadhaar_front") }
    var pendingOcr by remember { mutableStateOf(true) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val scroll = rememberScrollState()

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.handleDocumentSelected(pendingSlot, uri, pendingOcr, pendingDocType)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.handleDocumentSelected(pendingSlot, uri, pendingOcr, pendingDocType)
        }
    }

    fun launchCamera(slot: String, docType: String?, runOcr: Boolean) {
        pendingSlot = slot
        pendingDocType = docType
        pendingOcr = runOcr
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(dir, "${slot}_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    fun launchGallery(slot: String, docType: String?, runOcr: Boolean) {
        pendingSlot = slot
        pendingDocType = docType
        pendingOcr = runOcr
        galleryLauncher.launch("image/*")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Chips: Auto-Listen toggle + Turn/Live mode
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (state.autoReopenMic) VerifiedGreenTint else Color(0xFFF3F4F6),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, if (state.autoReopenMic) VerifiedGreen.copy(alpha = 0.3f) else SubtleBorder),
                modifier = Modifier.clickable { viewModel.setAutoReopenMic(!state.autoReopenMic) }
            ) {
                Text(
                    text = if (state.autoReopenMic) "Auto-Listen: ON" else "Tap Mic Mode",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.autoReopenMic) VerifiedGreen else SlateMuted,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            Surface(
                color = Color(0xFFF3F4F6),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SubtleBorder)
            ) {
                Row(modifier = Modifier.padding(2.dp)) {
                    VoiceMode.entries.forEach { mode ->
                        val active = state.voiceMode == mode
                        Surface(
                            color = if (active) DeepTeal else Color.Transparent,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.clickable { viewModel.setVoiceMode(mode) }
                        ) {
                            Text(
                                text = if (mode == VoiceMode.TURN_BASED) "Turn" else "Live",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (active) Color.White else SlateMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bot Greeting / Question Bubble
        Surface(
            color = SoftTealTint,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = state.assistantMessage,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = SlateDark,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = viewModel::speakAssistantMessage,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = "Speak",
                        tint = DeepTeal
                    )
                }
            }
        }

        if (state.lastUserTranscript.isNotBlank()) {
            Text(
                text = "“${state.lastUserTranscript}”",
                fontSize = 13.sp,
                color = SlateMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // Prominent Mic Button (Tap to Start, Tap to Stop — no clipping!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val circleColor = when {
                state.isListening -> CheckpointAmber
                state.isSpeaking -> VerifiedGreen
                else -> DeepTeal
            }
            Box(
                modifier = Modifier
                    .size(86.dp)
                    .clip(CircleShape)
                    .background(circleColor)
                    .clickable(enabled = !state.isBusy) { viewModel.toggleMic() },
                contentAlignment = Alignment.Center
            ) {
                when {
                    state.isBusy -> CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                    state.isSpeaking -> Icon(Icons.Outlined.GraphicEq, contentDescription = "Speaking", tint = Color.White, modifier = Modifier.size(36.dp))
                    state.isListening -> Icon(Icons.Outlined.Stop, contentDescription = "Listening", tint = Color.White, modifier = Modifier.size(36.dp))
                    else -> Icon(Icons.Outlined.Mic, contentDescription = "Microphone", tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = LocalizedStrings.tapToSpeak(state.language, state.isListening, state.isSpeaking),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = circleColor,
                textAlign = TextAlign.Center
            )
        }

        // Inline Document Scan Card (appears when bot asks for Aadhaar Front / Back / Photo)
        if (state.requestedAction != "none") {
            val (scanTitle, scanSubtitle, slot, docType, runOcr) = when (state.requestedAction) {
                "scan_id_front" -> ScanCardConfig(
                    title = when (state.language) {
                        AppLanguage.TAMIL -> "ஆதார் முன் பக்கம் / பான் அட்டை"
                        AppLanguage.TANGLISH -> "Aadhaar Front / PAN Card Scan"
                        AppLanguage.ENGLISH -> "Scan Aadhaar Front or PAN Card"
                    },
                    subtitle = "Reads your exact Name safely",
                    slot = "id_proof",
                    docType = "aadhaar_front",
                    runOcr = true
                )
                "scan_id_back" -> ScanCardConfig(
                    title = when (state.language) {
                        AppLanguage.TAMIL -> "ஆதார் பின் பக்கம் / மின்சார பில்"
                        AppLanguage.TANGLISH -> "Aadhaar Back / Electricity Bill Scan"
                        AppLanguage.ENGLISH -> "Scan Aadhaar Back or EB Bill"
                    },
                    subtitle = "Reads exact Address, Taluk & Pincode (no spelling mistakes)",
                    slot = "address_proof",
                    docType = "aadhaar_back",
                    runOcr = true
                )
                else -> ScanCardConfig(
                    title = when (state.language) {
                        AppLanguage.TAMIL -> "பாஸ்போர்ட் அளவு புகைப்படம்"
                        AppLanguage.TANGLISH -> "Passport Size Photo"
                        AppLanguage.ENGLISH -> "Upload Passport-Size Photo"
                    },
                    subtitle = "Selfie or passport photo (JPG)",
                    slot = "passport_photo",
                    docType = null,
                    runOcr = false
                )
            }

            Surface(
                color = CheckpointAmberTint,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, CheckpointAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(scanTitle, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = CheckpointAmber)
                    Text(scanSubtitle, fontSize = 12.sp, color = SlateDark)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { launchCamera(slot, docType, runOcr) },
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Camera", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { launchGallery(slot, docType, runOcr) },
                            enabled = !state.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gallery", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Simple Text Fallback Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = typedInput,
                onValueChange = { typedInput = it },
                placeholder = { Text(LocalizedStrings.typeHint(state.language), fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            Surface(
                color = DeepTeal,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .size(50.dp)
                    .clickable(enabled = !state.isBusy && typedInput.isNotBlank()) {
                        val toSend = typedInput
                        typedInput = ""
                        viewModel.submitTextTurn(toSend)
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send", tint = Color.White)
                }
            }
        }

        // Clean Live Checklist Card
        val p = state.profile
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (state.language) {
                            AppLanguage.TAMIL -> "சேகரிக்கப்பட்ட விவரங்கள்"
                            AppLanguage.TANGLISH -> "Collected Details"
                            AppLanguage.ENGLISH -> "Collected Details"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SlateDark
                    )
                    if (state.requestedAction == "none") {
                        Text(
                            text = "+ Scan ID",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DeepTeal,
                            modifier = Modifier.clickable { viewModel.setRequestedAction("scan_id_front") }
                        )
                    }
                }

                ChecklistRow("Name / பெயர்", p.applicantName)
                ChecklistRow("Business / கடை", p.businessName)
                ChecklistRow("Foods / உணவுகள்", p.productsDescription)
                ChecklistRow(
                    "Turnover / வருமானம்",
                    p.annualTurnoverInr?.let { "₹%,d / yr".format(it) }.orEmpty()
                )
                ChecklistRow(
                    "Address / முகவரி",
                    listOf(p.premisesAddress, p.district, p.pincode).filter { it.isNotBlank() }.joinToString(", ")
                )
                ChecklistRow("Mobile / கைபேசி", p.mobile)
                ChecklistRow(
                    "Docs / ஆவணங்கள்",
                    buildString {
                        if (p.hasIdProof) append("ID ✓ ")
                        if (p.hasAddressProof) append("Addr ✓ ")
                        if (p.hasPassportPhoto) append("Photo ✓")
                    }.trim()
                )

                if (p.foodCategories.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        p.foodCategories.forEach { cat ->
                            Surface(
                                color = VerifiedGreenTint,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, VerifiedGreen.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    text = "${cat.code} • ${cat.officialName.take(28)}",
                                    fontSize = 11.sp,
                                    color = VerifiedGreen,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = { viewModel.goToStep(1) },
            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text(LocalizedStrings.nextLabel(state.language), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private data class ScanCardConfig(
    val title: String,
    val subtitle: String,
    val slot: String,
    val docType: String?,
    val runOcr: Boolean
)

@Composable
private fun ChecklistRow(label: String, value: String) {
    val filled = value.isNotBlank()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (filled) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (filled) VerifiedGreen else SubtleBorder,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = SlateMuted,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = if (filled) value else "—",
            fontSize = 13.sp,
            fontWeight = if (filled) FontWeight.Medium else FontWeight.Normal,
            color = if (filled) SlateDark else SlateMuted,
            modifier = Modifier.weight(1f)
        )
    }
}
