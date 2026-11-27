from __future__ import annotations

import re
from enum import Enum
from typing import Literal

from pydantic import BaseModel, Field, field_validator


MOBILE_RE = re.compile(r"^[6-9]\d{9}$")
PINCODE_RE = re.compile(r"^\d{6}$")
PAN_RE = re.compile(r"^[A-Z]{5}[0-9]{4}[A-Z]$")
IFSC_RE = re.compile(r"^[A-Z]{4}0[A-Z0-9]{6}$")
EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")


class AppLanguage(str, Enum):
    TAMIL = "ta"
    TANGLISH = "tanglish"
    ENGLISH = "en"


class PremisesOwnership(str, Enum):
    OWNED = "owned"
    FAMILY_OWNED = "family_owned"
    RENTED = "rented"


class FoodCategoryMatch(BaseModel):
    code: str = Field(..., description="Official FSSAI Food Category code (e.g., 04, 12, 16, 18)")
    official_name: str
    tamil_name: str = ""
    tanglish_summary: str = ""
    matched_items: list[str] = Field(default_factory=list)
    confidence: float = Field(default=1.0, ge=0.0, le=1.0)
    source: Literal["taxonomy", "groq", "gemini"] = "taxonomy"
    restricted_for_basic: bool = False


class EntrepreneurProfile(BaseModel):
    applicant_name: str = ""
    business_name: str = ""
    designation: str = "Proprietor"
    mobile: str = ""
    email: str = ""
    pan_number: str = ""
    has_pan: bool = True
    id_type: str = "PAN Card"
    id_number_masked: str = ""
    premises_address: str = ""
    state: str = "Tamil Nadu"
    district: str = ""
    sub_division: str = ""
    village_or_ward: str = ""
    landmark: str = ""
    pincode: str = ""
    correspondence_same_as_premises: bool = True
    address_confirmed_from_ocr: bool = False
    ownership: PremisesOwnership = PremisesOwnership.FAMILY_OWNED
    property_owner_name: str = ""
    owner_relationship: str = "Spouse / Family Member"
    belongs_to: str = "Self"
    contact_person_name: str = ""
    products_description: str = ""
    kob_group: str = "Manufacturer"
    kind_of_business: str = "General Manufacturing"
    manufacturer_role: Literal["Manufacturer", "Relabeller", "Repacker"] = "Manufacturer"
    food_categories: list[FoodCategoryMatch] = Field(default_factory=list)
    annual_turnover_inr: int | None = None
    daily_capacity_kg: float | None = None
    registration_years: int = 1
    water_source: str = "Public / Municipal"
    uses_electric_power: bool = False
    jurisdiction_type: str = "General"
    intended_start_date: str = ""
    ifsc_code: str = ""
    bank_name: str = ""
    bank_branch: str = ""
    has_passport_photo: bool = False
    has_id_proof: bool = False
    has_address_proof: bool = False
    has_noc_pdf: bool = False

    @field_validator("mobile", mode="before")
    @classmethod
    def clean_mobile(cls, value: str | None) -> str:
        if not value:
            return ""
        digits = re.sub(r"\D", "", str(value))
        if len(digits) == 12 and digits.startswith("91"):
            digits = digits[2:]
        return digits

    @field_validator("pincode", mode="before")
    @classmethod
    def clean_pincode(cls, value: str | None) -> str:
        if not value:
            return ""
        return re.sub(r"\D", "", str(value))[:6]

    @field_validator("pan_number", "ifsc_code", mode="before")
    @classmethod
    def upper_clean(cls, value: str | None) -> str:
        if not value:
            return ""
        return re.sub(r"\s+", "", str(value)).upper()


class EligibilityResult(BaseModel):
    tier: Literal["BASIC_REGISTRATION", "STATE_LICENSE", "CENTRAL_LICENSE"]
    form_type: str
    annual_fee_inr: int
    validity_note: str
    gst_required: bool
    gst_advice: str
    recommended_kob_group: str
    recommended_kob: str
    warnings: list[str] = Field(default_factory=list)
    summary_ta: str
    summary_tanglish: str
    summary_en: str


class ReadinessResult(BaseModel):
    ready: bool
    missing_fields: list[str] = Field(default_factory=list)
    format_errors: list[str] = Field(default_factory=list)
    warnings: list[str] = Field(default_factory=list)
    message_ta: str
    message_tanglish: str
    message_en: str


class FoodMapRequest(BaseModel):
    products_text: str
    language: AppLanguage = AppLanguage.TANGLISH


class FoodMapResponse(BaseModel):
    matches: list[FoodCategoryMatch]
    recommended_kob_group: str
    recommended_kob: str
    unmatched_terms: list[str] = Field(default_factory=list)


class NocGenerateRequest(BaseModel):
    applicant_name: str
    business_name: str
    premises_address: str
    district: str = ""
    state: str = "Tamil Nadu"
    pincode: str = ""
    property_owner_name: str
    owner_relationship: str = "Family Member / Landlord"


class VoiceTurnResponse(BaseModel):
    transcript: str
    assistant_reply: str
    spoken_reply: str = ""
    audio_base64: str | None = None
    advance_to_step: int | None = None
    requested_action: Literal["none", "scan_id_front", "scan_id_back", "scan_photo"] = "none"
    should_auto_generate_noc: bool = False
    profile: EntrepreneurProfile
    eligibility: EligibilityResult | None = None
    readiness: ReadinessResult
    next_missing_field: str | None = None


class TextTurnRequest(BaseModel):
    text: str
    language: AppLanguage = AppLanguage.TANGLISH
    current_step: int = 0
    profile: EntrepreneurProfile = Field(default_factory=EntrepreneurProfile)


class TtsRequest(BaseModel):
    text: str
    language: AppLanguage = AppLanguage.TANGLISH


class TtsResponse(BaseModel):
    audio_base64: str | None = None
    provider: Literal["sarvam", "fallback"] = "fallback"


class OcrResult(BaseModel):
    document_type: str
    extracted_name: str = ""
    id_number: str = ""
    id_number_masked: str = ""
    address: str = ""
    district: str = ""
    sub_division: str = ""
    village_or_ward: str = ""
    state: str = ""
    pincode: str = ""
    confidence_note: str = ""
    warnings: list[str] = Field(default_factory=list)


class IfscResult(BaseModel):
    ifsc: str
    valid: bool
    bank: str = ""
    branch: str = ""
    city: str = ""
    state: str = ""
    error: str = ""


class DomElementSnapshot(BaseModel):
    tag: str
    id: str = ""
    name: str = ""
    type: str = ""
    label: str = ""
    placeholder: str = ""
    text: str = ""


class DomFallbackRequest(BaseModel):
    page_url: str
    stage: str = ""
    error_message: str = ""
    elements: list[DomElementSnapshot] = Field(default_factory=list)
    profile: EntrepreneurProfile = Field(default_factory=EntrepreneurProfile)


class DomFallbackAction(BaseModel):
    action: Literal["fill", "select", "click", "pause_for_human", "noop"]
    selector: str = ""
    value: str = ""
    reason: str = ""
    human_message_ta: str = ""
    human_message_tanglish: str = ""
    human_message_en: str = ""


class PortalOption(BaseModel):
    value: str
    text: str


class MatchOptionRequest(BaseModel):
    field_label: str
    user_text: str
    options: list[PortalOption] = Field(default_factory=list)
    language: AppLanguage = AppLanguage.TANGLISH


class MatchOptionResponse(BaseModel):
    matched_value: str
    matched_label: str
    confidence: float = Field(default=1.0, ge=0.0, le=1.0)


def validate_readiness(profile: EntrepreneurProfile) -> ReadinessResult:
    """Strict Schema Gate checking all mandatory Form A fields before FoSCoS launch."""
    missing: list[str] = []
    errors: list[str] = []
    warnings: list[str] = []

    if not profile.applicant_name.strip():
        missing.append("applicant_name")
    if not profile.business_name.strip():
        missing.append("business_name")
    if not profile.mobile.strip():
        missing.append("mobile")
    elif not MOBILE_RE.match(profile.mobile):
        errors.append("mobile_invalid_10_digits")

    if profile.email.strip() and not EMAIL_RE.match(profile.email.strip()):
        errors.append("email_invalid")

    if profile.pan_number.strip() and not PAN_RE.match(profile.pan_number.strip()):
        errors.append("pan_invalid_format")

    if not profile.premises_address.strip():
        missing.append("premises_address")
    if not profile.district.strip():
        missing.append("district")
    if not profile.pincode.strip():
        missing.append("pincode")
    elif not PINCODE_RE.match(profile.pincode):
        errors.append("pincode_invalid_6_digits")

    if not profile.products_description.strip() and not profile.food_categories:
        missing.append("products_description")
    if not profile.food_categories:
        missing.append("food_categories")

    if profile.annual_turnover_inr is None:
        missing.append("annual_turnover_inr")

    if not profile.has_passport_photo:
        missing.append("passport_photo")
    if not profile.has_id_proof:
        missing.append("id_proof")
    if not profile.has_address_proof:
        missing.append("address_proof")

    if profile.ownership in (PremisesOwnership.FAMILY_OWNED, PremisesOwnership.RENTED) and not profile.has_noc_pdf:
        warnings.append("Property Owner NOC PDF is recommended for rented/family-owned premises.")

    if profile.ifsc_code.strip() and not IFSC_RE.match(profile.ifsc_code.strip()):
        errors.append("ifsc_invalid_format")

    ready = len(missing) == 0 and len(errors) == 0

    if ready:
        msg_ta = "அனைத்து விவரங்களும் தயார்! FoSCoS விண்ணப்பத்தைத் தொடங்கலாம்."
        msg_tanglish = "Ella details-um ready! Ippo FoSCoS form autofill start pannalaam."
        msg_en = "All mandatory Form A details and documents are verified. Ready for FoSCoS filing."
    else:
        joined = ", ".join(missing + errors)
        msg_ta = f"சில விவரங்கள் இன்னும் தேவை: {joined}"
        msg_tanglish = f"Indha details innum venum / check pannanum: {joined}"
        msg_en = f"Complete or fix these fields before opening FoSCoS: {joined}"

    return ReadinessResult(
        ready=ready,
        missing_fields=missing,
        format_errors=errors,
        warnings=warnings,
        message_ta=msg_ta,
        message_tanglish=msg_tanglish,
        message_en=msg_en,
    )
