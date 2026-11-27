package com.yuvaranjan.foundherdesk.data

import android.app.Application
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yuvaranjan.foundherdesk.voice.GeminiLiveVoiceEngine
import com.yuvaranjan.foundherdesk.voice.TurnBasedVoiceEngine
import com.yuvaranjan.foundherdesk.voice.VoiceEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class AppUiState(
    val step: Int = 0, // 0: Voice Assistant (+ inline doc scan), 1: Review & Eligibility, 2: FoSCoS
    val language: AppLanguage = AppLanguage.TANGLISH,
    val voiceMode: VoiceMode = VoiceMode.TURN_BASED,
    val autoReopenMic: Boolean = false,
    val backendUrl: String = "http://127.0.0.1:8000",
    val backendOnline: Boolean? = null,
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isBusy: Boolean = false,
    val assistantMessage: String = LocalizedStrings.initialGreeting(AppLanguage.TANGLISH),
    val lastUserTranscript: String = "",
    val requestedAction: String = "none", // none | scan_id_front | scan_id_back | scan_photo
    val errorBanner: String? = null,
    val profile: EntrepreneurProfile = EntrepreneurProfile(),
    val eligibility: EligibilityResult? = null,
    val readiness: ReadinessResult? = null,
    val taxonomy: List<TaxonomyCategory> = emptyList(),
    val documentUris: Map<String, Uri> = emptyMap(),
    val nocFile: File? = null,
    val activeUploadSlot: String? = null,
    val ifscResult: IfscResult? = null,
    val checkpoint: CheckpointState = CheckpointState(),
    val missingField: MissingFieldState = MissingFieldState(),
    val autoPilotEnabled: Boolean = true,
    val foscosStatus: String = "Ready to open FoSCoS",
    val autofillRunning: Boolean = false
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val backendClient = BackendClient(application)
    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()
    private var hasGreetedOnLaunch = false

    private val turnEngine = TurnBasedVoiceEngine(
        context = application,
        backendClient = backendClient,
        scope = viewModelScope,
        baseUrlProvider = { _uiState.value.backendUrl },
        languageProvider = { _uiState.value.language },
        profileProvider = { _uiState.value.profile },
        currentStepProvider = { _uiState.value.step },
        autoReopenMicProvider = { _uiState.value.autoReopenMic },
        onListeningChanged = { listening -> _uiState.update { it.copy(isListening = listening) } },
        onSpeakingChanged = { speaking -> _uiState.update { it.copy(isSpeaking = speaking) } },
        onBusyChanged = { busy -> _uiState.update { it.copy(isBusy = busy) } },
        onTurnSuccess = { resp, playAudio ->
            handleTurnResponse(resp, playAudio)
        },
        onError = { err -> _uiState.update { it.copy(errorBanner = err, isBusy = false, isListening = false) } }
    )

    private val liveEngine = GeminiLiveVoiceEngine(
        backendClient = backendClient,
        scope = viewModelScope,
        baseUrlProvider = { _uiState.value.backendUrl },
        languageProvider = { _uiState.value.language },
        profileProvider = { _uiState.value.profile },
        onListeningChanged = { listening -> _uiState.update { it.copy(isListening = listening) } },
        onTranscript = { role, text ->
            _uiState.update { state ->
                if (role == "user") state.copy(lastUserTranscript = text, errorBanner = null)
                else state.copy(assistantMessage = text, errorBanner = null)
            }
        },
        onProfileUpdate = { prof, elig, ready ->
            _uiState.update {
                it.copy(
                    profile = prof,
                    eligibility = elig ?: it.eligibility,
                    readiness = ready,
                    errorBanner = null
                )
            }
        },
        onError = { err -> _uiState.update { it.copy(errorBanner = err, isListening = false) } }
    )

    init {
        checkBackendHealth()
        loadTaxonomy()
    }

    private fun currentEngine(): VoiceEngine =
        if (_uiState.value.voiceMode == VoiceMode.TURN_BASED) turnEngine else liveEngine

    private fun handleTurnResponse(resp: VoiceTurnResponse, playAudio: (() -> Unit)? = null) {
        _uiState.update {
            it.copy(
                profile = resp.profile,
                eligibility = resp.eligibility ?: it.eligibility,
                readiness = resp.readiness,
                lastUserTranscript = resp.transcript,
                assistantMessage = resp.assistantReply,
                requestedAction = resp.requestedAction,
                errorBanner = null
            )
        }
        if (resp.shouldAutoGenerateNoc) {
            generateNocPdf(silent = true)
        }
        val nextStep = resp.advanceToStep
        if (playAudio != null) {
            if (nextStep != null) {
                val spoken = resp.spokenReply.ifBlank { resp.assistantReply }
                turnEngine.playAudioOrFallback(resp.audioBase64, spoken, _uiState.value.language) {
                    viewModelScope.launch { goToStep(nextStep) }
                }
            } else {
                playAudio()
            }
        } else {
            val spoken = resp.spokenReply.ifBlank { resp.assistantReply }
            turnEngine.playAudioOrFallback(resp.audioBase64, spoken, _uiState.value.language) {
                if (nextStep != null) {
                    viewModelScope.launch { goToStep(nextStep) }
                }
            }
        }
    }

    fun setLanguage(lang: AppLanguage) {
        _uiState.update { state ->
            val updatedGreeting = if (state.lastUserTranscript.isBlank()) {
                LocalizedStrings.initialGreeting(lang, state.profile)
            } else {
                state.assistantMessage
            }
            state.copy(language = lang, assistantMessage = updatedGreeting)
        }
    }

    fun setVoiceMode(mode: VoiceMode) {
        if (_uiState.value.voiceMode == mode) return
        currentEngine().stopListening()
        currentEngine().stopSpeaking()
        _uiState.update { it.copy(voiceMode = mode, isListening = false, isSpeaking = false, errorBanner = null) }
    }

    fun setAutoReopenMic(enabled: Boolean) {
        _uiState.update { it.copy(autoReopenMic = enabled) }
    }

    fun setRequestedAction(action: String) {
        _uiState.update { it.copy(requestedAction = action) }
    }

    fun setBackendUrl(url: String) {
        _uiState.update { it.copy(backendUrl = url.trim().trimEnd('/')) }
        checkBackendHealth()
        loadTaxonomy()
    }

    fun checkBackendHealth() {
        viewModelScope.launch {
            val ok = backendClient.health(_uiState.value.backendUrl)
            _uiState.update { it.copy(backendOnline = ok) }
            if (ok && !hasGreetedOnLaunch && _uiState.value.step == 0 && _uiState.value.lastUserTranscript.isBlank()) {
                hasGreetedOnLaunch = true
                turnEngine.speakWithSarvam(LocalizedStrings.initialSpokenGreeting(_uiState.value.language), _uiState.value.language) {}
            }
        }
    }

    private fun loadTaxonomy() {
        viewModelScope.launch {
            runCatching { backendClient.fetchTaxonomy(_uiState.value.backendUrl) }
                .onSuccess { tax -> _uiState.update { it.copy(taxonomy = tax.categories) } }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun goToStep(step: Int) {
        val clamped = step.coerceIn(0, 2)
        currentEngine().stopListening()
        _uiState.update { it.copy(step = clamped, errorBanner = null) }
        if (clamped == 1) {
            refreshEligibility()
            validateReadiness()
        }
    }

    fun toggleMic() {
        val engine = currentEngine()
        if (_uiState.value.isListening) {
            engine.stopListening()
        } else {
            _uiState.update { it.copy(errorBanner = null) }
            engine.startListening()
        }
    }

    fun speakAssistantMessage() {
        val msg = _uiState.value.assistantMessage
        turnEngine.speakWithSarvam(msg, _uiState.value.language) {}
    }

    fun speakText(text: String) {
        turnEngine.speakWithSarvam(text, _uiState.value.language) {}
    }

    fun submitTextTurn(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        _uiState.update { it.copy(isBusy = true, errorBanner = null, lastUserTranscript = trimmed) }
        viewModelScope.launch {
            try {
                val resp = backendClient.sendTextTurn(
                    baseUrl = _uiState.value.backendUrl,
                    text = trimmed,
                    language = _uiState.value.language,
                    profile = _uiState.value.profile,
                    currentStep = _uiState.value.step
                )
                _uiState.update { it.copy(isBusy = false) }
                handleTurnResponse(resp)
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Failed to process message") }
            }
        }
    }

    fun mapProductsAndUpdate(productsText: String) {
        val trimmed = productsText.trim()
        if (trimmed.isBlank()) return
        _uiState.update { it.copy(isBusy = true, errorBanner = null) }
        viewModelScope.launch {
            try {
                val mapped = backendClient.mapFoodProducts(_uiState.value.backendUrl, trimmed, _uiState.value.language)
                _uiState.update { state ->
                    val updated = state.profile.copy(
                        productsDescription = trimmed,
                        foodCategories = mapped.matches,
                        kobGroup = mapped.recommendedKobGroup,
                        kindOfBusiness = mapped.recommendedKob
                    )
                    state.copy(profile = updated, isBusy = false)
                }
                refreshEligibility()
                validateReadiness()
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Could not map products") }
            }
        }
    }

    fun toggleFoodCategory(cat: TaxonomyCategory) {
        _uiState.update { state ->
            val current = state.profile.foodCategories.toMutableList()
            val existingIdx = current.indexOfFirst { it.code == cat.code }
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
            } else {
                current.add(
                    FoodCategoryMatch(
                        code = cat.code,
                        officialName = cat.officialName,
                        tamilName = cat.tamilName,
                        tanglishSummary = cat.tanglishSummary,
                        matchedItems = listOf("Selected"),
                        confidence = 1.0,
                        source = "taxonomy",
                        restrictedForBasic = cat.restrictedForBasic
                    )
                )
            }
            state.copy(profile = state.profile.copy(foodCategories = current))
        }
        refreshEligibility()
        validateReadiness()
    }

    fun updateProfileField(transform: (EntrepreneurProfile) -> EntrepreneurProfile) {
        _uiState.update { it.copy(profile = transform(it.profile)) }
    }

    /**
     * Handle inline scan or document upload:
     * slot: "passport_photo", "id_proof", "address_proof"
     * docTypeOverride: "aadhaar_front", "aadhaar_back", "pan", "electricity_bill"
     */
    fun handleDocumentSelected(slot: String, uri: Uri, runOcr: Boolean, docTypeOverride: String? = null) {
        _uiState.update { state ->
            val updatedUris = state.documentUris + (slot to uri)
            val updatedProfile = when (slot) {
                "passport_photo" -> state.profile.copy(hasPassportPhoto = true)
                "id_proof" -> state.profile.copy(hasIdProof = true)
                "address_proof" -> state.profile.copy(hasAddressProof = true)
                "noc_pdf" -> state.profile.copy(hasNocPdf = true)
                else -> state.profile
            }
            state.copy(documentUris = updatedUris, profile = updatedProfile, errorBanner = null)
        }

        if (!runOcr) {
            announceAfterDocAction()
            return
        }

        val docType = docTypeOverride ?: when (slot) {
            "id_proof" -> if (_uiState.value.profile.idType.contains("PAN", ignoreCase = true)) "pan" else "aadhaar_front"
            "address_proof" -> "aadhaar_back"
            else -> return
        }

        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                val ocr = backendClient.ocrDocument(_uiState.value.backendUrl, docType, uri)
                _uiState.update { state ->
                    val p = state.profile
                    val extractedAddr = ocr.address.trim()
                    val updated = p.copy(
                        applicantName = ocr.extractedName.ifBlank { p.applicantName },
                        contactPersonName = ocr.extractedName.ifBlank { p.contactPersonName },
                        panNumber = if (docType == "pan" && ocr.idNumber.isNotBlank()) ocr.idNumber else p.panNumber,
                        idNumberMasked = ocr.idNumberMasked.ifBlank { p.idNumberMasked },
                        premisesAddress = extractedAddr.ifBlank { p.premisesAddress },
                        district = ocr.district.ifBlank { p.district },
                        subDivision = ocr.subDivision.ifBlank { p.subDivision },
                        villageOrWard = ocr.villageOrWard.ifBlank { p.villageOrWard },
                        state = ocr.state.ifBlank { p.state },
                        pincode = ocr.pincode.ifBlank { p.pincode },
                        hasAddressProof = p.hasAddressProof || extractedAddr.isNotBlank()
                    )
                    val newUris = if (!state.documentUris.containsKey("address_proof") && extractedAddr.isNotBlank()) {
                        state.documentUris + ("address_proof" to uri)
                    } else state.documentUris

                    state.copy(
                        profile = updated,
                        documentUris = newUris,
                        isBusy = false,
                        errorBanner = null
                    )
                }
                announceAfterDocAction()
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, errorBanner = "OCR error: ${e.message}") }
            }
        }
    }

    private fun announceAfterDocAction() {
        val state = _uiState.value
        val p = state.profile
        val lang = state.language

        val (nextAction, dispMsg, spokenMsg) = when {
            p.premisesAddress.isBlank() -> {
                val namePart = if (p.applicantName.isNotBlank()) p.applicantName else ""
                val msg = when (lang) {
                    AppLanguage.TAMIL -> "நன்றி $namePart! இப்போது முகவரிக்காக ஆதார் பின் பக்கம் அல்லது மின்சார பில்லை ஸ்கேன் செய்யவும்." to
                        "நன்றி $namePart! இப்போது முகவரிக்காக ஆதார் பின் பக்கம் அல்லது மின்சார பில்லை ஸ்கேன் செய்யவும்."
                    AppLanguage.TANGLISH -> "Super $namePart! Ippo address eduka Aadhaar back side illa EB bill scan pannunga." to
                        "சூப்பர் $namePart! இப்போ address எடுக்க Aadhaar back side இல்ல EB bill scan பண்ணுங்க."
                    AppLanguage.ENGLISH -> "Got your name $namePart! Now scan the back of your Aadhaar or Electricity Bill for your exact address." to
                        "Got your name $namePart! Now scan the back of your Aadhaar or Electricity Bill for your exact address."
                }
                Triple("scan_id_back", msg.first, msg.second)
            }
            !p.addressConfirmedFromOcr -> {
                val addr = listOf(p.premisesAddress, p.district, p.pincode).filter { it.isNotBlank() }.joinToString(", ")
                val nextAct = if (!p.hasPassportPhoto) "scan_photo" else "none"
                val msg = when (lang) {
                    AppLanguage.TAMIL -> "முகவரி $addr என்று படித்தேன். இதுவே உங்கள் சமையலறை முகவரியா? 'ஆமா' என்று சொல்லுங்கள்." to
                        "முகவரி $addr என்று படித்தேன். இதுவே உங்கள் சமையலறை முகவரியா? 'ஆமா' என்று சொல்லுங்கள்."
                    AppLanguage.TANGLISH -> "Address '$addr' eduthukitten! Idhuve unga kitchen address-a? 'Aama' sollunga." to
                        "Address '$addr' எடுத்தாச்சு! இதுவே உங்கள் kitchen address-ஆ? 'ஆமா' சொல்லுங்க."
                    AppLanguage.ENGLISH -> "I read your address as $addr. Is this your kitchen address? Just say Yes." to
                        "I read your address as $addr. Is this your kitchen address? Just say Yes."
                }
                Triple(nextAct, msg.first, msg.second)
            }
            !p.hasPassportPhoto -> {
                val msg = when (lang) {
                    AppLanguage.TAMIL -> "அடுத்து உங்கள் பாஸ்போர்ட் அளவு புகைப்படத்தைக் கீழே பதிவேற்றவும்." to
                        "அடுத்து உங்கள் பாஸ்போர்ட் அளவு புகைப்படத்தைக் கீழே பதிவேற்றவும்."
                    AppLanguage.TANGLISH -> "Aduthu keela unga passport photo upload pannunga." to
                        "அடுத்து கீழ உங்கள் passport photo upload பண்ணுங்க."
                    AppLanguage.ENGLISH -> "Next, please upload or take your passport-size photo below." to
                        "Next, please upload or take your passport-size photo below."
                }
                Triple("scan_photo", msg.first, msg.second)
            }
            else -> {
                val msg = when (lang) {
                    AppLanguage.TAMIL -> "அனைத்து ஆவணங்களும் தயார்! சரிபார்ப்புப் பக்கத்திற்குப் போகலாமா? 'சரி' என்று சொல்லுங்கள்." to
                        "அனைத்து ஆவணங்களும் தயார்! சரிபார்ப்புப் பக்கத்திற்குப் போகலாமா? 'சரி' என்று சொல்லுங்கள்."
                    AppLanguage.TANGLISH -> "Ella details & documents ready! Review screen-ku pogalama? 'Sari' or 'OK' sollunga." to
                        "எல்லா details மற்றும் documents ready! Review screen-க்கு போகலாமா? 'சரி' அல்லது 'OK' சொல்லுங்க."
                    AppLanguage.ENGLISH -> "All details and documents are ready! Shall we open Review? Say Yes or OK." to
                        "All details and documents are ready! Shall we open Review? Say Yes or OK."
                }
                Triple("none", msg.first, msg.second)
            }
        }

        _uiState.update { it.copy(requestedAction = nextAction, assistantMessage = dispMsg) }
        turnEngine.speakWithSarvam(spokenMsg, lang) {}
        validateReadiness()
    }

    fun generateNocPdf(silent: Boolean = false) {
        if (!silent) _uiState.update { it.copy(isBusy = true, errorBanner = null) }
        viewModelScope.launch {
            try {
                val file = backendClient.generateNocPdf(_uiState.value.backendUrl, _uiState.value.profile)
                val app = getApplication<Application>()
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                _uiState.update { state ->
                    state.copy(
                        nocFile = file,
                        documentUris = state.documentUris + ("noc_pdf" to uri),
                        profile = state.profile.copy(hasNocPdf = true),
                        isBusy = false
                    )
                }
            } catch (e: Exception) {
                if (!silent) {
                    _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "NOC generation failed") }
                }
            }
        }
    }

    fun refreshEligibility() {
        viewModelScope.launch {
            runCatching { backendClient.checkEligibility(_uiState.value.backendUrl, _uiState.value.profile) }
                .onSuccess { res -> _uiState.update { it.copy(eligibility = res) } }
        }
    }

    fun validateReadiness() {
        viewModelScope.launch {
            runCatching { backendClient.validateProfile(_uiState.value.backendUrl, _uiState.value.profile) }
                .onSuccess { res -> _uiState.update { it.copy(readiness = res) } }
        }
    }

    fun readSummaryAloud() {
        val state = _uiState.value
        val p = state.profile
        val codes = p.foodCategories.joinToString(", ") { "${it.code} ${it.officialName}" }
        val text = when (state.language) {
            AppLanguage.TAMIL ->
                "பெயர் ${p.applicantName}. கடை பெயர் ${p.businessName}. ஊர் ${p.district} ${p.pincode}. உணவு வகைகள் $codes. கைபேசி ${p.mobile}. சரி என்றால் சரி என்று சொல்லுங்கள்."
            AppLanguage.TANGLISH ->
                "பெயர் ${p.applicantName}. Business ${p.businessName}. Address ${p.premisesAddress}, ${p.district} ${p.pincode}. Food codes $codes. Mobile ${p.mobile}. எல்லாம் correct-னா சரி என்று சொல்லுங்க."
            AppLanguage.ENGLISH ->
                "Applicant ${p.applicantName}. Business ${p.businessName}. Premises ${p.premisesAddress}, ${p.district} ${p.pincode}. Food categories $codes. Mobile ${p.mobile}. Say OK to open FoSCoS."
        }
        turnEngine.speakWithSarvam(text, state.language) {}
    }

    fun setActiveUploadSlot(slot: String?) {
        _uiState.update { it.copy(activeUploadSlot = slot) }
    }

    fun getUriForUploadSlot(slot: String?): Uri? {
        if (slot == null) return null
        return _uiState.value.documentUris[slot]
    }

    fun setFoscosStatus(status: String, running: Boolean? = null) {
        _uiState.update {
            it.copy(
                foscosStatus = status,
                autofillRunning = running ?: it.autofillRunning
            )
        }
    }

    fun triggerCheckpoint(type: String, message: String) {
        _uiState.update {
            it.copy(
                checkpoint = CheckpointState(active = true, type = type, message = message),
                autofillRunning = false,
                foscosStatus = message
            )
        }
        turnEngine.speakWithSarvam(message, _uiState.value.language) {}
    }

    fun clearCheckpoint() {
        _uiState.update { it.copy(checkpoint = CheckpointState()) }
    }

    fun setAutoPilotEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoPilotEnabled = enabled) }
    }

    fun onMissingFieldDetected(selector: String, label: String, fieldType: String, options: List<PortalOption>) {
        _uiState.update {
            it.copy(
                missingField = MissingFieldState(
                    active = true,
                    selector = selector,
                    label = label,
                    fieldType = fieldType,
                    options = options
                ),
                autofillRunning = false,
                foscosStatus = "Need input: $label"
            )
        }
        val prompt = when (_uiState.value.language) {
            AppLanguage.TAMIL -> "FoSCoS படிவத்தில் '$label' தேர்வு செய்ய வேண்டும் — சொல்லுங்கள் அல்லது கீழே அழுத்துங்கள்."
            AppLanguage.TANGLISH -> "FoSCoS form-ல '$label' select பண்ணனும் — சொல்லுங்க, இல்ல கீழ tap பண்ணுங்க."
            AppLanguage.ENGLISH -> "FoSCoS needs '$label'. Please speak your answer or tap an option below."
        }
        turnEngine.speakWithSarvam(prompt, _uiState.value.language) {}
    }

    fun clearMissingField() {
        turnEngine.customWavHandler = null
        _uiState.update { it.copy(missingField = MissingFieldState()) }
    }

    fun toggleMissingFieldMic(onMatched: (selector: String, value: String, fieldType: String) -> Unit) {
        val mf = _uiState.value.missingField
        if (!mf.active) return
        if (_uiState.value.isListening) {
            turnEngine.stopListening()
            return
        }
        turnEngine.customWavHandler = { wavBytes ->
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            viewModelScope.launch {
                try {
                    val res = backendClient.matchPortalOptionAudio(
                        baseUrl = _uiState.value.backendUrl,
                        fieldLabel = mf.label,
                        wavBytes = wavBytes,
                        options = mf.options,
                        language = _uiState.value.language
                    )
                    _uiState.update { it.copy(isBusy = false, missingField = MissingFieldState()) }
                    if (res.matchedValue.isNotBlank()) {
                        onMatched(mf.selector, res.matchedValue, mf.fieldType)
                    } else {
                        _uiState.update { it.copy(errorBanner = "Could not match '${mf.label}' — please tap an option or try again.") }
                    }
                } catch (e: Exception) {
                    _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Voice match failed") }
                }
            }
        }
        turnEngine.startListening()
    }

    fun resolveMissingFieldByText(text: String, onMatched: (selector: String, value: String, fieldType: String) -> Unit) {
        val mf = _uiState.value.missingField
        if (!mf.active || text.isBlank()) return
        _uiState.update { it.copy(isBusy = true, errorBanner = null) }
        viewModelScope.launch {
            try {
                val res = backendClient.matchPortalOptionText(
                    baseUrl = _uiState.value.backendUrl,
                    fieldLabel = mf.label,
                    userText = text.trim(),
                    options = mf.options,
                    language = _uiState.value.language
                )
                _uiState.update { it.copy(isBusy = false, missingField = MissingFieldState()) }
                if (res.matchedValue.isNotBlank()) {
                    onMatched(mf.selector, res.matchedValue, mf.fieldType)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, errorBanner = e.message) }
            }
        }
    }

    suspend fun requestDomFallback(pageUrl: String, stage: String, error: String, elementsJson: String): DomFallbackAction {
        return backendClient.requestDomFallback(
            baseUrl = _uiState.value.backendUrl,
            pageUrl = pageUrl,
            stage = stage,
            errorMessage = error,
            elementsJson = elementsJson,
            profile = _uiState.value.profile
        )
    }

    fun profileJsonForWeb(): String = backendClient.gson.toJson(_uiState.value.profile)

    override fun onCleared() {
        super.onCleared()
        turnEngine.close()
        liveEngine.close()
    }
}
