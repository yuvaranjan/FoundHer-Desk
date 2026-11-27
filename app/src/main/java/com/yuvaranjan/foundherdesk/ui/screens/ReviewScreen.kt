package com.yuvaranjan.foundherdesk.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuvaranjan.foundherdesk.data.AppLanguage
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(viewModel: AppViewModel, state: AppUiState) {
    val scroll = rememberScrollState()
    val p = state.profile
    val elig = state.eligibility
    val readiness = state.readiness
    var showQuickEdit by remember { mutableStateOf(false) }
    var foodInput by remember(p.productsDescription) { mutableStateOf(p.productsDescription) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = LocalizedStrings.reviewTitle(state.language),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = SlateDark,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = viewModel::readSummaryAloud,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(LocalizedStrings.readAloudLabel(state.language), fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = viewModel::toggleMic,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                        contentDescription = "Voice Confirm",
                        tint = if (state.isListening) CheckpointAmber else DeepTeal,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Eligibility Verdict Card
        val isBasic = elig?.tier == "BASIC_REGISTRATION" || elig == null
        Surface(
            color = if (isBasic) VerifiedGreenTint else CheckpointAmberTint,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, (if (isBasic) VerifiedGreen else CheckpointAmber).copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = elig?.formType ?: "Form A (FSSAI Basic Registration — ₹100/yr)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isBasic) VerifiedGreen else CheckpointAmber
                )
                Text(
                    text = when (state.language) {
                        AppLanguage.TAMIL -> elig?.summaryTa ?: "ஆண்டு வருமானம் ₹1.5 கோடிக்குள் இருப்பதால் ₹100 அடிப்படைப் பதிவு போதும்."
                        AppLanguage.TANGLISH -> elig?.summaryTanglish ?: "Rs.1.5 Crore limit-kulla irukkuradhaala Rs.100 Basic Registration podhum."
                        AppLanguage.ENGLISH -> elig?.summaryEn ?: "You qualify for FSSAI Basic Registration (Rs. 100/year)."
                    },
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = SlateDark
                )
                if (!elig?.gstAdvice.isNullOrBlank()) {
                    Text(elig?.gstAdvice.orEmpty(), fontSize = 11.sp, color = SlateMuted)
                }
            }
        }

        // Schema Gate Banner
        val ready = readiness?.ready == true
        Surface(
            color = if (ready) VerifiedGreenTint else CheckpointAmberTint,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, (if (ready) VerifiedGreen else CheckpointAmber).copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = if (ready) VerifiedGreen else CheckpointAmber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when (state.language) {
                        AppLanguage.TAMIL -> readiness?.messageTa ?: "விவரங்கள் சரிபார்க்கப்படுகின்றன..."
                        AppLanguage.TANGLISH -> readiness?.messageTanglish ?: "Details check pannudhu..."
                        AppLanguage.ENGLISH -> readiness?.messageEn ?: "Checking mandatory fields..."
                    },
                    fontSize = 13.sp,
                    color = SlateDark
                )
            }
        }

        // Complete Form A Summary Card
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryLine("Jurisdiction", p.jurisdictionType)
                SummaryLine("Applicant Name", p.applicantName)
                SummaryLine("Business Name", p.businessName)
                SummaryLine("Kind of Business", "${p.kobGroup} • ${p.kindOfBusiness}")
                SummaryLine("Food Codes", p.foodCategories.joinToString(", ") { "${it.code} (${it.officialName.take(22)})" })
                SummaryLine("Turnover / Years", "${p.annualTurnoverInr?.let { "₹%,d".format(it) } ?: "—"} • ${p.registrationYears} yr")
                SummaryLine(
                    "Premises",
                    listOf(p.premisesAddress, p.villageOrWard, p.subDivision, p.district, p.state, p.pincode)
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                )
                SummaryLine("Correspondence", if (p.correspondenceSameAsPremises) "Same as Premises" else "Separate")
                SummaryLine("Water / Power", "${p.waterSource} • Electric: ${if (p.usesElectricPower) "Yes" else "No"}")
                SummaryLine("Mobile", p.mobile)
                SummaryLine("Documents", buildString {
                    append(if (p.hasPassportPhoto) "Photo ✓  " else "Photo ✗  ")
                    append(if (p.hasIdProof) "ID ✓  " else "ID ✗  ")
                    append(if (p.hasAddressProof) "Address ✓  " else "Address ✗  ")
                    if (p.hasNocPdf) append("NOC PDF ✓")
                })
            }
        }

        // Editable Food Codes Card
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Food Items & Codes", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateDark)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = foodInput,
                        onValueChange = { foodInput = it },
                        placeholder = { Text("e.g., oorugai, idli podi, murukku", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { viewModel.mapProductsAndUpdate(foodInput) },
                        enabled = !state.isBusy && foodInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Map", fontSize = 12.sp) }
                }
                val selectedCodes = p.foodCategories.map { it.code }.toSet()
                if (state.taxonomy.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.taxonomy.forEach { cat ->
                            val selected = cat.code in selectedCodes
                            Surface(
                                color = if (selected) SoftTealTint else Color(0xFFF9FAFB),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (selected) DeepTeal else SubtleBorder),
                                modifier = Modifier.clickable { viewModel.toggleFoodCategory(cat) }
                            ) {
                                val shortLabel = when (state.language) {
                                    AppLanguage.TAMIL -> "${cat.code} • ${cat.tamilName.take(20)}"
                                    AppLanguage.TANGLISH -> "${cat.code} • ${cat.tanglishSummary.take(22)}"
                                    AppLanguage.ENGLISH -> "${cat.code} • ${cat.officialName.take(22)}"
                                }
                                Text(
                                    text = shortLabel,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) DeepTeal else SlateMuted,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { showQuickEdit = !showQuickEdit },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (showQuickEdit) "Hide Quick Edit" else "Edit Any Field Manually")
        }

        if (showQuickEdit) {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = p.applicantName,
                        onValueChange = { v -> viewModel.updateProfileField { it.copy(applicantName = v) } },
                        label = { Text("Applicant Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = p.businessName,
                        onValueChange = { v -> viewModel.updateProfileField { it.copy(businessName = v) } },
                        label = { Text("Business Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = p.mobile,
                        onValueChange = { v -> viewModel.updateProfileField { it.copy(mobile = v) } },
                        label = { Text("10-Digit Mobile") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = p.premisesAddress,
                        onValueChange = { v -> viewModel.updateProfileField { it.copy(premisesAddress = v) } },
                        label = { Text("Premises Address") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = p.district,
                            onValueChange = { v -> viewModel.updateProfileField { it.copy(district = v) } },
                            label = { Text("District") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = p.subDivision,
                            onValueChange = { v -> viewModel.updateProfileField { it.copy(subDivision = v) } },
                            label = { Text("Sub-Division / Taluk") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = p.villageOrWard,
                            onValueChange = { v -> viewModel.updateProfileField { it.copy(villageOrWard = v) } },
                            label = { Text("Village / Ward") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = p.pincode,
                            onValueChange = { v -> viewModel.updateProfileField { it.copy(pincode = v) } },
                            label = { Text("Pincode") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = p.annualTurnoverInr?.toString().orEmpty(),
                        onValueChange = { v ->
                            val num = v.filter { it.isDigit() }.toLongOrNull()
                            viewModel.updateProfileField { it.copy(annualTurnoverInr = num) }
                        },
                        label = { Text("Annual Turnover (INR)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.refreshEligibility()
                            viewModel.validateReadiness()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save & Re-Check") }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { viewModel.goToStep(0) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(50.dp)
            ) {
                Text(LocalizedStrings.backLabel(state.language))
            }
            Button(
                onClick = { viewModel.goToStep(2) },
                enabled = ready,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(2f).height(50.dp)
            ) {
                Text(LocalizedStrings.openFoscosLabel(state.language), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 12.sp, color = SlateMuted, modifier = Modifier.width(120.dp))
        Text(
            text = value.ifBlank { "—" },
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (value.isBlank()) CheckpointAmber else SlateDark,
            modifier = Modifier.weight(1f)
        )
    }
}
