package com.yuvaranjan.foundherdesk.data

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

class BackendClient(private val context: Context) {
    val gson = Gson()

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun health(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${baseUrl.trimEnd('/')}/health").get().build()
            okHttp.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun sendTextTurn(
        baseUrl: String,
        text: String,
        language: AppLanguage,
        profile: EntrepreneurProfile,
        currentStep: Int = 1
    ): VoiceTurnResponse = withContext(Dispatchers.IO) {
        val payload = mapOf(
            "text" to text,
            "language" to language.code,
            "current_step" to currentStep,
            "profile" to profile
        )
        val body = gson.toJson(payload).toRequestBody(jsonMedia)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/intake/text-turn")
            .post(body)
            .build()
        executeJson(req, VoiceTurnResponse::class.java)
    }

    suspend fun sendVoiceTurn(
        baseUrl: String,
        wavBytes: ByteArray,
        language: AppLanguage,
        profile: EntrepreneurProfile,
        currentStep: Int = 1
    ): VoiceTurnResponse = withContext(Dispatchers.IO) {
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("language", language.code)
            .addFormDataPart("current_step", currentStep.toString())
            .addFormDataPart("profile_json", gson.toJson(profile))
            .addFormDataPart(
                "audio",
                "voice.wav",
                wavBytes.toRequestBody("audio/wav".toMediaType())
            )
            .build()

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/voice/turn")
            .post(multipart)
            .build()
        executeJson(req, VoiceTurnResponse::class.java)
    }

    suspend fun synthesizeSpeech(
        baseUrl: String,
        text: String,
        language: AppLanguage
    ): TtsResponse = withContext(Dispatchers.IO) {
        val payload = mapOf("text" to text, "language" to language.code)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/tts")
            .post(gson.toJson(payload).toRequestBody(jsonMedia))
            .build()
        executeJson(req, TtsResponse::class.java)
    }

    suspend fun mapFoodProducts(
        baseUrl: String,
        productsText: String,
        language: AppLanguage
    ): FoodMapResponse = withContext(Dispatchers.IO) {
        val payload = mapOf("products_text" to productsText, "language" to language.code)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/food-map")
            .post(gson.toJson(payload).toRequestBody(jsonMedia))
            .build()
        executeJson(req, FoodMapResponse::class.java)
    }

    suspend fun fetchTaxonomy(baseUrl: String): TaxonomyResponse = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/taxonomy")
            .get()
            .build()
        executeJson(req, TaxonomyResponse::class.java)
    }

    suspend fun checkEligibility(baseUrl: String, profile: EntrepreneurProfile): EligibilityResult =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/eligibility")
                .post(gson.toJson(profile).toRequestBody(jsonMedia))
                .build()
            executeJson(req, EligibilityResult::class.java)
        }

    suspend fun validateProfile(baseUrl: String, profile: EntrepreneurProfile): ReadinessResult =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/profile/validate")
                .post(gson.toJson(profile).toRequestBody(jsonMedia))
                .build()
            executeJson(req, ReadinessResult::class.java)
        }

    suspend fun lookupIfsc(baseUrl: String, ifsc: String): IfscResult = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/ifsc/${ifsc.trim().uppercase()}")
            .get()
            .build()
        executeJson(req, IfscResult::class.java)
    }

    suspend fun ocrDocument(
        baseUrl: String,
        documentType: String,
        imageUri: Uri
    ): OcrResult = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to read selected image.")
        val mime = context.contentResolver.getType(imageUri) ?: "image/jpeg"

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("document_type", documentType)
            .addFormDataPart("file", "document.jpg", bytes.toRequestBody(mime.toMediaType()))
            .build()

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/ocr/document")
            .post(multipart)
            .build()
        executeJson(req, OcrResult::class.java)
    }

    suspend fun generateNocPdf(baseUrl: String, profile: EntrepreneurProfile): File =
        withContext(Dispatchers.IO) {
            val payload = mapOf(
                "applicant_name" to (profile.applicantName.ifBlank { "Applicant" }),
                "business_name" to (profile.businessName.ifBlank { "Home Food Kitchen" }),
                "premises_address" to (profile.premisesAddress.ifBlank { "Residence Premises" }),
                "district" to profile.district,
                "state" to profile.state.ifBlank { "Tamil Nadu" },
                "pincode" to profile.pincode,
                "property_owner_name" to (profile.propertyOwnerName.ifBlank { "Property Owner" }),
                "owner_relationship" to profile.ownerRelationship.ifBlank { "Family Member / Landlord" }
            )
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/noc/generate")
                .post(gson.toJson(payload).toRequestBody(jsonMedia))
                .build()
            okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    throw IllegalStateException("NOC generation failed (${resp.code}): $errText")
                }
                val bytes = resp.body?.bytes() ?: throw IllegalStateException("Empty PDF response")
                val docsDir = File(context.filesDir, "docs").apply { mkdirs() }
                val outFile = File(docsDir, "home_kitchen_noc.pdf")
                outFile.writeBytes(bytes)
                outFile
            }
        }

    suspend fun requestDomFallback(
        baseUrl: String,
        pageUrl: String,
        stage: String,
        errorMessage: String,
        elementsJson: String,
        profile: EntrepreneurProfile
    ): DomFallbackAction = withContext(Dispatchers.IO) {
        val elementsList = gson.fromJson(elementsJson, List::class.java) ?: emptyList<Any>()
        val payload = mapOf(
            "page_url" to pageUrl,
            "stage" to stage,
            "error_message" to errorMessage,
            "elements" to elementsList,
            "profile" to profile
        )
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/foscos/dom-fallback")
            .post(gson.toJson(payload).toRequestBody(jsonMedia))
            .build()
        executeJson(req, DomFallbackAction::class.java)
    }

    suspend fun matchPortalOptionText(
        baseUrl: String,
        fieldLabel: String,
        userText: String,
        options: List<PortalOption>,
        language: AppLanguage
    ): MatchOptionResponse = withContext(Dispatchers.IO) {
        val payload = mapOf(
            "field_label" to fieldLabel,
            "user_text" to userText,
            "options" to options,
            "language" to language.code
        )
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/foscos/match-option")
            .post(gson.toJson(payload).toRequestBody(jsonMedia))
            .build()
        executeJson(req, MatchOptionResponse::class.java)
    }

    suspend fun matchPortalOptionAudio(
        baseUrl: String,
        fieldLabel: String,
        wavBytes: ByteArray,
        options: List<PortalOption>,
        language: AppLanguage
    ): MatchOptionResponse = withContext(Dispatchers.IO) {
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("field_label", fieldLabel)
            .addFormDataPart("language", language.code)
            .addFormDataPart("options_json", gson.toJson(options))
            .addFormDataPart("audio", "field.wav", wavBytes.toRequestBody("audio/wav".toMediaType()))
            .build()

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/foscos/match-option-audio")
            .post(multipart)
            .build()
        executeJson(req, MatchOptionResponse::class.java)
    }

    private fun <T> executeJson(request: Request, clazz: Class<T>): T {
        okHttp.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    val map = gson.fromJson(raw, Map::class.java)
                    map["detail"]?.toString()
                }.getOrNull() ?: raw.ifBlank { "HTTP ${resp.code}" }
                throw IllegalStateException(msg)
            }
            return gson.fromJson(raw, clazz)
        }
    }
}
