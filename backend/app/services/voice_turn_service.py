from __future__ import annotations

from typing import Literal

from pydantic import BaseModel, Field

from app.schemas import (
    AppLanguage,
    EntrepreneurProfile,
    PremisesOwnership,
    VoiceTurnResponse,
    validate_readiness,
)
from app.services.food_mapper import map_food_products
from app.services.groq_llm import groq_json_completion
from app.services.rules_engine import evaluate_eligibility
from app.services.stt_service import transcribe_audio
from app.services.tts_service import synthesize_speech_sarvam


AFFIRMATIVE_TOKENS = (
    "yes", "ok", "okay", "sure", "confirm", "proceed", "go ahead", "next", "open",
    "sari", "seri", "aama", "ama", "same", "onnu thaan", "po", "pogalam", "pogalaam", "pannu", "pannunga",
    "சரி", "ஆமா", "ஆமாம்", "ஒன்னு தான்", "போகலாம்", "பண்ணுங்க", "தொடரலாம்",
)


class _ProfilePatch(BaseModel):
    applicant_name: str | None = Field(default=None, description="Full legal name of the woman entrepreneur")
    business_name: str | None = Field(default=None, description="Shop, kitchen, or brand name")
    mobile: str | None = Field(default=None, description="10-digit Indian mobile number")
    email: str | None = Field(default=None, description="Email address")
    premises_address: str | None = Field(default=None, description="Door no, street, area of the kitchen/shop")
    district: str | None = Field(default=None, description="District or city (e.g., Coimbatore, Chennai, Madurai)")
    sub_division: str | None = Field(default=None, description="Taluk / Tehsil / Sub-Division")
    village_or_ward: str | None = Field(default=None, description="Village / Town / Municipal ward")
    state: str | None = Field(default=None, description="State name, default Tamil Nadu")
    pincode: str | None = Field(default=None, description="6-digit pincode")
    correspondence_same_as_premises: bool | None = None
    address_confirmed_from_ocr: bool | None = None
    ownership: Literal["owned", "family_owned", "rented"] | None = None
    property_owner_name: str | None = Field(default=None, description="Owner name if family-owned or rented")
    products_description: str | None = Field(default=None, description="Foods she cooks, prepares, or sells")
    annual_turnover_inr: int | None = Field(default=None, description="Expected annual revenue in INR (convert lakhs/crores)")
    daily_capacity_kg: float | None = Field(default=None, description="Estimated daily quantity in kg or litres")
    water_source: str | None = Field(default=None, description="e.g., Public / Municipal, Borewell, Packaged")
    uses_electric_power: bool | None = None
    registration_years: int | None = None


class _IntakeTurnOutput(BaseModel):
    patch: _ProfilePatch = Field(default_factory=_ProfilePatch)
    assistant_reply: str = Field(
        ...,
        description="Warm, concise 1-2 sentence reply acknowledging what was captured and asking ONLY the next missing item.",
    )
    spoken_reply: str = Field(
        default="",
        description="Natural Tamil-script + English speech version for Sarvam ta-IN TTS (if Tanglish mode) or same as assistant_reply.",
    )
    next_missing_field: str | None = Field(default=None)
    user_confirmed_advance: bool = Field(
        default=False,
        description="True ONLY if the user just confirmed moving to the next step / opening FoSCoS.",
    )


def _language_instruction(language: AppLanguage) -> str:
    if language == AppLanguage.TAMIL:
        return (
            "Reply strictly in simple, warm, respectful Tamil script (தமிழ்) for BOTH assistant_reply and spoken_reply. "
            "Keep sentences short (max 2 sentences). Ask only one missing detail at a time."
        )
    if language == AppLanguage.TANGLISH:
        return (
            "For `assistant_reply`, reply in friendly, natural Tanglish (conversational Tamil in English letters, e.g., "
            "'Super akka! Unga oorugai & podi details eduthukitten. Ippo unga business name-um mobile number-um sollunga.'). "
            "For `spoken_reply`, write the EXACT same message in natural Tamil script with English loanwords "
            "(e.g., 'சூப்பர் அக்கா! உங்கள் ஊறுகாய் மற்றும் பொடி details எடுத்தாச்சு. இப்போ உங்கள் business name-உம் mobile number-உம் சொல்லுங்க.') "
            "so our Tamil voice speaker (Sarvam AI) pronounces every word naturally. Keep it short (max 2 sentences)."
        )
    return (
        "Reply in simple, warm, clear English suitable for a first-time small business owner for BOTH assistant_reply and spoken_reply. "
        "Keep it short (max 2 sentences). Ask only one missing detail at a time."
    )


def _is_affirmative(text: str) -> bool:
    norm = (text or "").strip().lower()
    if not norm:
        return False
    return any(tok in norm for tok in AFFIRMATIVE_TOKENS)


def merge_profile_patch(profile: EntrepreneurProfile, patch: _ProfilePatch) -> EntrepreneurProfile:
    updated = profile.model_copy(deep=True)
    for field_name in (
        "applicant_name",
        "business_name",
        "mobile",
        "email",
        "premises_address",
        "district",
        "sub_division",
        "village_or_ward",
        "state",
        "pincode",
        "property_owner_name",
        "water_source",
    ):
        val = getattr(patch, field_name)
        if isinstance(val, str) and val.strip():
            # Never overwrite an already-scanned OCR address with vague voice text
            if field_name in ("premises_address", "district", "pincode") and getattr(updated, field_name).strip():
                continue
            setattr(updated, field_name, val.strip())

    if patch.correspondence_same_as_premises is not None:
        updated.correspondence_same_as_premises = patch.correspondence_same_as_premises
    if patch.address_confirmed_from_ocr is not None:
        updated.address_confirmed_from_ocr = patch.address_confirmed_from_ocr
    if patch.uses_electric_power is not None:
        updated.uses_electric_power = patch.uses_electric_power
    if patch.registration_years is not None and 1 <= patch.registration_years <= 5:
        updated.registration_years = patch.registration_years

    if patch.ownership is not None:
        updated.ownership = PremisesOwnership(patch.ownership)

    if patch.products_description and patch.products_description.strip():
        new_prod = patch.products_description.strip()
        if updated.products_description.strip():
            if new_prod.lower() not in updated.products_description.lower():
                updated.products_description = f"{updated.products_description}, {new_prod}"
        else:
            updated.products_description = new_prod

    if patch.annual_turnover_inr is not None and patch.annual_turnover_inr >= 0:
        updated.annual_turnover_inr = patch.annual_turnover_inr
    if patch.daily_capacity_kg is not None and patch.daily_capacity_kg > 0:
        updated.daily_capacity_kg = patch.daily_capacity_kg

    return EntrepreneurProfile.model_validate(updated.model_dump())


def compute_requested_action(profile: EntrepreneurProfile) -> Literal["none", "scan_id_front", "scan_id_back", "scan_photo"]:
    """Determine if the Voice Assistant should display an inline Camera/Gallery scan card next."""
    has_basics = bool(profile.food_categories) and bool(profile.business_name.strip()) and bool(profile.mobile.strip()) and (profile.annual_turnover_inr is not None)
    if not has_basics:
        return "none"
    if not profile.has_id_proof:
        return "scan_id_front"
    if not profile.premises_address.strip() or not profile.has_address_proof:
        return "scan_id_back"
    if not profile.has_passport_photo:
        return "scan_photo"
    return "none"


def _spoken_prompt_for_action(
    action: Literal["none", "scan_id_front", "scan_id_back", "scan_photo"],
    language: AppLanguage,
    profile: EntrepreneurProfile,
) -> tuple[str, str]:
    if action == "scan_id_front":
        return {
            AppLanguage.TAMIL: (
                "சூப்பர்! இப்போது கீழே உள்ள பட்டனை அழுத்தி உங்கள் ஆதார் அல்லது பான் அட்டை முன் பக்கத்தைப் படம் எடுக்கவும்.",
                "சூப்பர்! இப்போது கீழே உள்ள பட்டனை அழுத்தி உங்கள் ஆதார் அல்லது பான் அட்டை முன் பக்கத்தைப் படம் எடுக்கவும்.",
            ),
            AppLanguage.TANGLISH: (
                "Super! Ippo keela irukura button press panni unga Aadhaar front (illa PAN card) photo edunga — spelling mistake illama name eduthukuren.",
                "சூப்பர்! இப்போ கீழ இருக்குற button press பண்ணி உங்கள் Aadhaar front அல்லது PAN card photo எடுங்க.",
            ),
            AppLanguage.ENGLISH: (
                "Great! Now tap the card below to scan your Aadhaar front or PAN card so I get your exact name.",
                "Great! Now tap the card below to scan your Aadhaar front or PAN card so I get your exact name.",
            ),
        }[language]
    if action == "scan_id_back":
        return {
            AppLanguage.TAMIL: (
                f"நன்றி {profile.applicant_name}! முகவரிக்காக இப்போது ஆதார் பின் பக்கம் அல்லது மின்சார பில்லை ஸ்கேன் செய்யவும்.",
                f"நன்றி {profile.applicant_name}! முகவரிக்காக இப்போது ஆதார் பின் பக்கம் அல்லது மின்சார பில்லை ஸ்கேன் செய்யவும்.",
            ),
            AppLanguage.TANGLISH: (
                f"Nandri {profile.applicant_name}! Address eduka ippo Aadhaar back side (illa EB bill) scan pannunga.",
                f"நன்றி {profile.applicant_name}! Address எடுக்க இப்போ Aadhaar back side அல்லது EB bill scan பண்ணுங்க.",
            ),
            AppLanguage.ENGLISH: (
                f"Thanks {profile.applicant_name}! Now scan the back of your Aadhaar or Electricity Bill so I can read your exact address.",
                f"Thanks {profile.applicant_name}! Now scan the back of your Aadhaar or Electricity Bill so I can read your exact address.",
            ),
        }[language]
    if action == "scan_photo":
        return {
            AppLanguage.TAMIL: (
                "முகவரி சரி! கடைசியாக உங்கள் பாஸ்போர்ட் அளவு புகைப்படத்தைக் கீழே பதிவேற்றவும்.",
                "முகவரி சரி! கடைசியாக உங்கள் பாஸ்போர்ட் அளவு புகைப்படத்தைக் கீழே பதிவேற்றவும்.",
            ),
            AppLanguage.TANGLISH: (
                "Address confirmed! Kadaisiya keela unga passport photo upload pannunga.",
                "Address confirm ஆயிடுச்சு! கடைசியா கீழ உங்கள் passport photo upload பண்ணுங்க.",
            ),
            AppLanguage.ENGLISH: (
                "Address confirmed! Finally, tap below to upload or snap your passport-size photo.",
                "Address confirmed! Finally, tap below to upload or snap your passport-size photo.",
            ),
        }[language]
    return ("", "")


def process_text_turn(
    text: str,
    profile: EntrepreneurProfile,
    language: AppLanguage,
    current_step: int = 0,
) -> VoiceTurnResponse:
    """Extract Form A fields via Groq Qwen 3.8, guide inline document scans, and synthesize Sarvam speech."""
    readiness_before = validate_readiness(profile)

    # Step 1 (Review screen): quick voice confirmation -> Step 2 (FoSCoS WebView)
    if current_step == 1 and _is_affirmative(text) and readiness_before.ready:
        reply_map = {
            AppLanguage.TAMIL: ("சரி, FoSCoS இணையதளத்தைத் திறந்து தானாக நிரப்புகிறேன்.", "சரி, FoSCoS இணையதளத்தைத் திறந்து தானாக நிரப்புகிறேன்."),
            AppLanguage.TANGLISH: ("Super! Ippo FoSCoS portal open panni form-a auto-fill panren.", "சூப்பர்! இப்போ FoSCoS portal open பண்ணி form-அ auto-fill பண்றேன்."),
            AppLanguage.ENGLISH: ("Great! Opening FoSCoS now to auto-fill your Form A.", "Great! Opening FoSCoS now to auto-fill your Form A."),
        }
        disp, spoken = reply_map[language]
        return VoiceTurnResponse(
            transcript=text,
            assistant_reply=disp,
            spoken_reply=spoken,
            audio_base64=synthesize_speech_sarvam(spoken, language),
            advance_to_step=2,
            requested_action="none",
            should_auto_generate_noc=False,
            profile=profile,
            eligibility=evaluate_eligibility(profile),
            readiness=readiness_before,
            next_missing_field=None,
        )

    # Build strict linear next-goal hint so the LLM stays focused and never loops
    missing_voice = []
    if not profile.food_categories:
        missing_voice.append("products_description (what food items she sells)")
    if not profile.business_name.strip():
        missing_voice.append("business_name (shop/kitchen brand name)")
    if profile.annual_turnover_inr is None:
        missing_voice.append("annual_turnover_inr (expected yearly sales)")
    if not profile.mobile.strip():
        missing_voice.append("mobile (10-digit phone number)")
    if not profile.email.strip():
        missing_voice.append("email (optional for FoSCoS login OTP, or skip)")

    ocr_hint = ""
    if profile.premises_address.strip() and not profile.address_confirmed_from_ocr:
        ocr_hint = (
            f"OCR ALREADY READ HER ADDRESS: '{profile.premises_address}, {profile.district} {profile.pincode}'. "
            "Ask ONLY 1 yes/no question: whether her kitchen/business is at this same scanned address. "
            "If she agrees (yes/aama/sari/same), set address_confirmed_from_ocr=true."
        )
    elif not profile.premises_address.strip():
        ocr_hint = (
            "IMPORTANT: NEVER ask her to speak or spell her full street address, taluk, or pincode by voice! "
            "We will scan Aadhaar/EB bill for address right after getting her food items, business name, turnover, and mobile."
        )

    system_prompt = (
        "You are FoundHer Desk, a warm voice assistant helping women in Tamil Nadu apply for FSSAI Basic Registration (Form A).\n"
        f"{_language_instruction(language)}\n"
        f"{ocr_hint}\n"
        "RULES:\n"
        "1. Extract ONLY fields the user explicitly stated. Convert Indian amounts: '3 lakh' -> 300000, '12 lakh' -> 1200000.\n"
        "2. Do NOT ask for address or Aadhaar/PAN numbers by voice.\n"
        "3. Ask ONLY ONE missing item from `missing_voice_fields` at a time.\n"
        "4. If all fields & docs are already ready and user confirms (yes/ok/sari/po), set user_confirmed_advance=true.\n"
        "5. Respond ONLY with valid JSON matching:\n"
        '{"patch": {"applicant_name": null, "business_name": null, "mobile": null, "email": null, '
        '"ownership": null, "property_owner_name": null, "products_description": null, '
        '"annual_turnover_inr": null, "daily_capacity_kg": null, "address_confirmed_from_ocr": null, '
        '"water_source": null, "uses_electric_power": null, "registration_years": null}, '
        '"assistant_reply": "...", "spoken_reply": "...", "next_missing_field": null, "user_confirmed_advance": false}'
    )

    user_prompt = (
        f"Current step: {current_step}\n"
        f"Missing voice fields: {missing_voice}\n"
        f"Current profile JSON: {profile.model_dump_json()}\n"
        f'User just said: "{text}"'
    )

    parsed = groq_json_completion(
        messages=[
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": user_prompt},
        ],
        response_model=_IntakeTurnOutput,
        temperature=0.15,
    )

    updated = merge_profile_patch(profile, parsed.patch)

    if updated.premises_address.strip() and not updated.address_confirmed_from_ocr and _is_affirmative(text):
        updated.address_confirmed_from_ocr = True

    if updated.products_description.strip():
        mapped = map_food_products(updated.products_description, use_llm_fallback=True)
        if mapped.matches:
            updated.food_categories = mapped.matches
            updated.kob_group = mapped.recommended_kob_group
            updated.kind_of_business = mapped.recommended_kob

    eligibility = evaluate_eligibility(updated) if updated.annual_turnover_inr is not None or updated.food_categories else None
    readiness_after = validate_readiness(updated)

    requested_action = compute_requested_action(updated)
    disp_reply = parsed.assistant_reply.strip()
    spoken_reply = (parsed.spoken_reply or disp_reply).strip()

    # Override reply cleanly whenever we transition to an inline document scan or Review step
    if requested_action != "none" and (
        not updated.premises_address.strip() or updated.address_confirmed_from_ocr
    ):
        act_disp, act_spoken = _spoken_prompt_for_action(requested_action, language, updated)
        if act_disp:
            disp_reply = act_disp
            spoken_reply = act_spoken

    advance_to_step: int | None = None
    if current_step == 0 and readiness_after.ready:
        if parsed.user_confirmed_advance or (_is_affirmative(text) and requested_action == "none"):
            advance_to_step = 1
        else:
            if language == AppLanguage.TAMIL:
                disp_reply = "அனைத்து விவரங்களும் தயார்! சரிபார்க்க அடுத்த படிக்குப் போகலாமா? 'சரி' என்று சொல்லுங்கள்."
                spoken_reply = disp_reply
            elif language == AppLanguage.TANGLISH:
                disp_reply = "Super! Ella details-um ready. Review screen-ku pogalama? 'Sari' or 'OK' sollunga."
                spoken_reply = "சூப்பர்! எல்லா details-உம் ready. Review screen-க்கு போகலாமா? 'சரி' அல்லது 'OK' சொல்லுங்க."
            else:
                disp_reply = "All details and documents are ready! Shall we open the Review screen? Say 'Yes' or 'OK'."
                spoken_reply = disp_reply

    should_auto_noc = (
        updated.ownership in (PremisesOwnership.FAMILY_OWNED, PremisesOwnership.RENTED)
        and not updated.has_noc_pdf
        and bool(updated.premises_address.strip())
        and bool(updated.applicant_name.strip())
    )

    audio_b64 = synthesize_speech_sarvam(spoken_reply, language)

    return VoiceTurnResponse(
        transcript=text,
        assistant_reply=disp_reply,
        spoken_reply=spoken_reply,
        audio_base64=audio_b64,
        advance_to_step=advance_to_step,
        requested_action=requested_action,
        should_auto_generate_noc=should_auto_noc,
        profile=updated,
        eligibility=eligibility,
        readiness=readiness_after,
        next_missing_field=parsed.next_missing_field or (readiness_after.missing_fields[0] if readiness_after.missing_fields else None),
    )


def process_audio_turn(
    audio_bytes: bytes,
    filename: str,
    profile: EntrepreneurProfile,
    language: AppLanguage,
    current_step: int = 0,
) -> VoiceTurnResponse:
    transcript = transcribe_audio(audio_bytes=audio_bytes, filename=filename, language=language)
    if not transcript:
        readiness = validate_readiness(profile)
        empty_disp, empty_spoken = {
            AppLanguage.TAMIL: (
                "குரல் தெளிவாகக் கேட்கவில்லை. தயவுசெய்து மீண்டும் பேசவும்.",
                "குரல் தெளிவாகக் கேட்கவில்லை. தயவுசெய்து மீண்டும் பேசவும்.",
            ),
            AppLanguage.TANGLISH: (
                "Voice clear-a kekkala. Konjam satham-a thirumba sollunga.",
                "Voice clear-ஆ கேக்கல. கொஞ்சம் சத்தமா திரும்ப சொல்லுங்க.",
            ),
            AppLanguage.ENGLISH: (
                "I couldn't hear that clearly. Please try speaking again.",
                "I couldn't hear that clearly. Please try speaking again.",
            ),
        }[language]
        return VoiceTurnResponse(
            transcript="",
            assistant_reply=empty_disp,
            spoken_reply=empty_spoken,
            audio_base64=synthesize_speech_sarvam(empty_spoken, language),
            advance_to_step=None,
            requested_action=compute_requested_action(profile),
            should_auto_generate_noc=False,
            profile=profile,
            eligibility=evaluate_eligibility(profile) if profile.annual_turnover_inr is not None else None,
            readiness=readiness,
            next_missing_field=readiness.missing_fields[0] if readiness.missing_fields else None,
        )
    return process_text_turn(text=transcript, profile=profile, language=language, current_step=current_step)
