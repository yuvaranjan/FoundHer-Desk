package com.yuvaranjan.foundherdesk.data

import com.google.gson.annotations.SerializedName

enum class AppLanguage(val code: String, val label: String) {
    TAMIL("ta", "தமிழ்"),
    TANGLISH("tanglish", "Tanglish"),
    ENGLISH("en", "EN")
}

enum class VoiceMode(val label: String) {
    TURN_BASED("Turn Voice"),
    GEMINI_LIVE("Live Voice")
}

enum class PremisesOwnership(val wire: String, val labelEn: String, val labelTa: String, val labelTanglish: String) {
    OWNED("owned", "Self-Owned", "சொந்த வீடு", "Sondha Veedu"),
    FAMILY_OWNED("family_owned", "Family-Owned", "குடும்ப வீடு", "Family Veedu"),
    RENTED("rented", "Rented", "வாடகை வீடு", "Vaadagai Veedu")
}

data class FoodCategoryMatch(
    val code: String = "",
    @SerializedName("official_name") val officialName: String = "",
    @SerializedName("tamil_name") val tamilName: String = "",
    @SerializedName("tanglish_summary") val tanglishSummary: String = "",
    @SerializedName("matched_items") val matchedItems: List<String> = emptyList(),
    val confidence: Double = 1.0,
    val source: String = "taxonomy",
    @SerializedName("restricted_for_basic") val restrictedForBasic: Boolean = false
)

data class EntrepreneurProfile(
    @SerializedName("applicant_name") val applicantName: String = "",
    @SerializedName("business_name") val businessName: String = "",
    val designation: String = "Proprietor",
    val mobile: String = "",
    val email: String = "",
    @SerializedName("pan_number") val panNumber: String = "",
    @SerializedName("has_pan") val hasPan: Boolean = true,
    @SerializedName("id_type") val idType: String = "Aadhaar Card",
    @SerializedName("id_number_masked") val idNumberMasked: String = "",
    @SerializedName("premises_address") val premisesAddress: String = "",
    val state: String = "Tamil Nadu",
    val district: String = "",
    @SerializedName("sub_division") val subDivision: String = "",
    @SerializedName("village_or_ward") val villageOrWard: String = "",
    val landmark: String = "",
    val pincode: String = "",
    @SerializedName("correspondence_same_as_premises") val correspondenceSameAsPremises: Boolean = true,
    @SerializedName("address_confirmed_from_ocr") val addressConfirmedFromOcr: Boolean = false,
    val ownership: String = "family_owned",
    @SerializedName("property_owner_name") val propertyOwnerName: String = "",
    @SerializedName("owner_relationship") val ownerRelationship: String = "Spouse / Family Member",
    @SerializedName("belongs_to") val belongsTo: String = "Self",
    @SerializedName("contact_person_name") val contactPersonName: String = "",
    @SerializedName("products_description") val productsDescription: String = "",
    @SerializedName("kob_group") val kobGroup: String = "Manufacturer",
    @SerializedName("kind_of_business") val kindOfBusiness: String = "General Manufacturing",
    @SerializedName("manufacturer_role") val manufacturerRole: String = "Manufacturer",
    @SerializedName("food_categories") val foodCategories: List<FoodCategoryMatch> = emptyList(),
    @SerializedName("annual_turnover_inr") val annualTurnoverInr: Long? = null,
    @SerializedName("daily_capacity_kg") val dailyCapacityKg: Double? = null,
    @SerializedName("registration_years") val registrationYears: Int = 1,
    @SerializedName("water_source") val waterSource: String = "Public / Municipal",
    @SerializedName("uses_electric_power") val usesElectricPower: Boolean = false,
    @SerializedName("jurisdiction_type") val jurisdictionType: String = "General",
    @SerializedName("intended_start_date") val intendedStartDate: String = "",
    @SerializedName("ifsc_code") val ifscCode: String = "",
    @SerializedName("bank_name") val bankName: String = "",
    @SerializedName("bank_branch") val bankBranch: String = "",
    @SerializedName("has_passport_photo") val hasPassportPhoto: Boolean = false,
    @SerializedName("has_id_proof") val hasIdProof: Boolean = false,
    @SerializedName("has_address_proof") val hasAddressProof: Boolean = false,
    @SerializedName("has_noc_pdf") val hasNocPdf: Boolean = false
)

data class EligibilityResult(
    val tier: String = "BASIC_REGISTRATION",
    @SerializedName("form_type") val formType: String = "Form A (Basic Registration)",
    @SerializedName("annual_fee_inr") val annualFeeInr: Int = 100,
    @SerializedName("validity_note") val validityNote: String = "",
    @SerializedName("gst_required") val gstRequired: Boolean = false,
    @SerializedName("gst_advice") val gstAdvice: String = "",
    @SerializedName("recommended_kob_group") val recommendedKobGroup: String = "",
    @SerializedName("recommended_kob") val recommendedKob: String = "",
    val warnings: List<String> = emptyList(),
    @SerializedName("summary_ta") val summaryTa: String = "",
    @SerializedName("summary_tanglish") val summaryTanglish: String = "",
    @SerializedName("summary_en") val summaryEn: String = ""
)

data class ReadinessResult(
    val ready: Boolean = false,
    @SerializedName("missing_fields") val missingFields: List<String> = emptyList(),
    @SerializedName("format_errors") val formatErrors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    @SerializedName("message_ta") val messageTa: String = "",
    @SerializedName("message_tanglish") val messageTanglish: String = "",
    @SerializedName("message_en") val messageEn: String = ""
)

data class VoiceTurnResponse(
    val transcript: String = "",
    @SerializedName("assistant_reply") val assistantReply: String = "",
    @SerializedName("spoken_reply") val spokenReply: String = "",
    @SerializedName("audio_base64") val audioBase64: String? = null,
    @SerializedName("advance_to_step") val advanceToStep: Int? = null,
    @SerializedName("requested_action") val requestedAction: String = "none",
    @SerializedName("should_auto_generate_noc") val shouldAutoGenerateNoc: Boolean = false,
    val profile: EntrepreneurProfile = EntrepreneurProfile(),
    val eligibility: EligibilityResult? = null,
    val readiness: ReadinessResult = ReadinessResult(),
    @SerializedName("next_missing_field") val nextMissingField: String? = null
)

data class TtsResponse(
    @SerializedName("audio_base64") val audioBase64: String? = null,
    val provider: String = "fallback"
)

data class FoodMapResponse(
    val matches: List<FoodCategoryMatch> = emptyList(),
    @SerializedName("recommended_kob_group") val recommendedKobGroup: String = "Manufacturer",
    @SerializedName("recommended_kob") val recommendedKob: String = "Petty Manufacturer",
    @SerializedName("unmatched_terms") val unmatchedTerms: List<String> = emptyList()
)

data class OcrResult(
    @SerializedName("document_type") val documentType: String = "",
    @SerializedName("extracted_name") val extractedName: String = "",
    @SerializedName("id_number") val idNumber: String = "",
    @SerializedName("id_number_masked") val idNumberMasked: String = "",
    val address: String = "",
    val district: String = "",
    @SerializedName("sub_division") val subDivision: String = "",
    @SerializedName("village_or_ward") val villageOrWard: String = "",
    val state: String = "",
    val pincode: String = "",
    @SerializedName("confidence_note") val confidenceNote: String = "",
    val warnings: List<String> = emptyList()
)

data class IfscResult(
    val ifsc: String = "",
    val valid: Boolean = false,
    val bank: String = "",
    val branch: String = "",
    val city: String = "",
    val state: String = "",
    val error: String = ""
)

data class TaxonomyCategory(
    val code: String = "",
    @SerializedName("official_name") val officialName: String = "",
    @SerializedName("tamil_name") val tamilName: String = "",
    @SerializedName("tanglish_summary") val tanglishSummary: String = "",
    @SerializedName("default_kob_group") val defaultKobGroup: String = "Manufacturer",
    @SerializedName("default_kob") val defaultKob: String = "Petty Manufacturer",
    @SerializedName("restricted_for_basic") val restrictedForBasic: Boolean = false
)

data class TaxonomyResponse(
    val categories: List<TaxonomyCategory> = emptyList()
)

data class DomFallbackAction(
    val action: String = "noop",
    val selector: String = "",
    val value: String = "",
    val reason: String = "",
    @SerializedName("human_message_ta") val humanMessageTa: String = "",
    @SerializedName("human_message_tanglish") val humanMessageTanglish: String = "",
    @SerializedName("human_message_en") val humanMessageEn: String = ""
)

data class CheckpointState(
    val active: Boolean = false,
    val type: String = "",
    val message: String = ""
)

data class PortalOption(
    val value: String = "",
    val text: String = ""
)

data class MatchOptionResponse(
    @SerializedName("matched_value") val matchedValue: String = "",
    @SerializedName("matched_label") val matchedLabel: String = "",
    val confidence: Double = 1.0
)

data class MissingFieldState(
    val active: Boolean = false,
    val selector: String = "",
    val label: String = "",
    val fieldType: String = "text",
    val options: List<PortalOption> = emptyList()
)
