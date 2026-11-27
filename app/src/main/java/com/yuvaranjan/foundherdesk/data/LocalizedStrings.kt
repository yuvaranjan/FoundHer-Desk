package com.yuvaranjan.foundherdesk.data

object LocalizedStrings {
    fun stepNames(lang: AppLanguage): List<String> = when (lang) {
        AppLanguage.TAMIL -> listOf("உதவியாளர்", "சரிபார்ப்பு", "FoSCoS")
        AppLanguage.TANGLISH -> listOf("Assistant", "Review", "FoSCoS")
        AppLanguage.ENGLISH -> listOf("Assistant", "Review", "FoSCoS")
    }

    fun initialGreeting(lang: AppLanguage, profile: EntrepreneurProfile = EntrepreneurProfile()): String {
        val hasOcrAddress = profile.premisesAddress.isNotBlank() && !profile.addressConfirmedFromOcr
        if (hasOcrAddress) {
            val addr = listOf(profile.premisesAddress, profile.district, profile.pincode)
                .filter { it.isNotBlank() }
                .joinToString(", ")
            return when (lang) {
                AppLanguage.TAMIL -> "உங்கள் முகவரி $addr என்று படித்தேன். சமையலறை முகவரியும் இதுவே தானா? 'ஆமா' என்று சொல்லுங்கள்."
                AppLanguage.TANGLISH -> "Unga address $addr-nu eduthukitten. Kitchen address-um idhuve thaana? 'Aama' sollunga."
                AppLanguage.ENGLISH -> "I scanned your address as $addr. Is your kitchen at this same address? Say 'Yes'."
            }
        }
        return when (lang) {
            AppLanguage.TAMIL -> "வணக்கம்! நான் FoundHer Desk. நீங்கள் வீட்டில் என்ன உணவு தயாரிக்கிறீர்கள், கடை பெயர் என்ன என்று சொல்லுங்கள்."
            AppLanguage.TANGLISH -> "Vanakkam! Naan FoundHer Desk. Neenga enna food items seireenga, business name enna-nu sollunga."
            AppLanguage.ENGLISH -> "Hello! I am FoundHer Desk. Tell me what food items you make or sell, and your business name."
        }
    }

    fun initialSpokenGreeting(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "வணக்கம்! நான் FoundHer Desk. நீங்கள் வீட்டில் என்ன உணவு தயாரிக்கிறீர்கள், கடை பெயர் என்ன என்று சொல்லுங்கள்."
        AppLanguage.TANGLISH -> "வணக்கம்! நான் FoundHer Desk. நீங்க என்ன food items செய்றீங்க, business name என்னன்னு சொல்லுங்க."
        AppLanguage.ENGLISH -> "Hello! I am FoundHer Desk. Tell me what food items you make or sell, and your business name."
    }

    fun tapToSpeak(lang: AppLanguage, listening: Boolean, speaking: Boolean): String = when {
        speaking && lang == AppLanguage.TAMIL -> "பேசுகிறேன்..."
        speaking && lang == AppLanguage.TANGLISH -> "Pesikittu irukken..."
        speaking -> "Speaking..."
        listening && lang == AppLanguage.TAMIL -> "கேட்கிறேன்... முடிந்ததும் அழுத்தவும்"
        listening && lang == AppLanguage.TANGLISH -> "Kekuren... Mudinjadhum Stop tap pannunga"
        listening -> "Listening... Tap to Stop"
        lang == AppLanguage.TAMIL -> "பேச அழுத்தவும்"
        lang == AppLanguage.TANGLISH -> "Pesa Tap Pannunga"
        else -> "Tap to Speak"
    }

    fun typeHint(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "அல்லது இங்கே தட்டச்சு செய்யவும்..."
        AppLanguage.TANGLISH -> "Illana inga type pannunga..."
        AppLanguage.ENGLISH -> "Or type your details here..."
    }

    fun nextLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "அடுத்தது"
        AppLanguage.TANGLISH -> "Aduthu Po"
        AppLanguage.ENGLISH -> "Next Step"
    }

    fun backLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "பின்செல்"
        AppLanguage.TANGLISH -> "Back"
        AppLanguage.ENGLISH -> "Back"
    }

    fun reviewTitle(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "தகுதி மற்றும் விவரங்களைச் சரிபார்க்கவும்"
        AppLanguage.TANGLISH -> "Eligibility & Details Check Pannunga"
        AppLanguage.ENGLISH -> "Eligibility & Form A Review"
    }

    fun readAloudLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "உரக்கப் படி"
        AppLanguage.TANGLISH -> "Read Aloud"
        AppLanguage.ENGLISH -> "Read Aloud"
    }

    fun openFoscosLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "உறுதிப்படுத்தி FoSCoS திறக்கவும்"
        AppLanguage.TANGLISH -> "Confirm & FoSCoS Open Pannu"
        AppLanguage.ENGLISH -> "Confirm & Open FoSCoS"
    }

    fun checkpointDoneLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.TAMIL -> "முடிந்தது — தொடரவும்"
        AppLanguage.TANGLISH -> "Mudinjiduchu — Continue"
        AppLanguage.ENGLISH -> "Done — Continue"
    }
}
