from __future__ import annotations

from app.schemas import EligibilityResult, EntrepreneurProfile

# Official FSSAI 2026 threshold (effective April 1, 2026): Basic Registration up to Rs. 1.5 Crore/year.
BASIC_TURNOVER_LIMIT_INR = 1_50_00_000
STATE_TURNOVER_LIMIT_INR = 50_00_00_000
BASIC_DAILY_CAPACITY_KG = 100.0
GST_GOODS_THRESHOLD_INR = 40_00_000


def evaluate_eligibility(profile: EntrepreneurProfile) -> EligibilityResult:
    """Deterministic 2026 FSSAI & GST eligibility rules engine (never delegated to an LLM)."""
    turnover = profile.annual_turnover_inr or 0
    capacity = profile.daily_capacity_kg
    is_manufacturer = "manufacturer" in profile.kob_group.lower() or "manufacturer" in profile.kind_of_business.lower()
    restricted_cats = [c for c in profile.food_categories if c.restricted_for_basic or c.code == "13"]

    warnings: list[str] = []

    if restricted_cats:
        tier = "CENTRAL_LICENSE"
        form_type = "Form B (Central License Review)"
        fee = 7500
        warnings.append(
            "Category 13 (Nutritional / Infant / Supplement products) usually requires State or Central License review rather than Basic Registration."
        )
    elif turnover > STATE_TURNOVER_LIMIT_INR:
        tier = "CENTRAL_LICENSE"
        form_type = "Form B (Central License)"
        fee = 7500
        warnings.append("Annual turnover exceeds Rs. 50 Crore — Central FSSAI License is required.")
    elif turnover > BASIC_TURNOVER_LIMIT_INR:
        tier = "STATE_LICENSE"
        form_type = "Form B (State License)"
        fee = 2000
        warnings.append("Annual turnover exceeds Rs. 1.5 Crore — State FSSAI License is required.")
    elif is_manufacturer and capacity is not None and capacity > BASIC_DAILY_CAPACITY_KG:
        tier = "STATE_LICENSE"
        form_type = "Form B (State License)"
        fee = 2000
        warnings.append("Manufacturing capacity exceeds 100 kg/litres per day — State License is required.")
    else:
        tier = "BASIC_REGISTRATION"
        form_type = "Form A (Basic Registration)"
        fee = 100

    gst_required = turnover > GST_GOODS_THRESHOLD_INR
    if gst_required:
        gst_advice = (
            "Annual turnover is above Rs. 40 Lakh — consult a CA for regular GSTIN registration."
        )
    else:
        gst_advice = (
            "You do NOT need regular GST registration right now (turnover <= Rs. 40 Lakh). "
            "Avoid registering for regular GST unnecessarily to skip monthly filing burdens."
        )

    validity_note = (
        "Perpetual validity under 2026 FSSAI rules (subject to compliance); Rs. 100/year government fee."
        if tier == "BASIC_REGISTRATION"
        else "Annual license fee applies on FoSCoS."
    )

    if tier == "BASIC_REGISTRATION":
        summary_ta = (
            "உங்களுக்கு FSSAI அடிப்படைப் பதிவு (Form A - ₹100/ஆண்டு) மட்டுமே போதும். "
            "ஆண்டு வருமானம் ₹1.5 கோடிக்குள் இருப்பதால் இதுவே சரியான சான்றிதழ். இப்போது GST தேவையில்லை."
        )
        summary_tanglish = (
            "Ungalukku FSSAI Basic Registration (Form A - Rs.100/year) mattum podhum! "
            "2026 rule-padi Rs.1.5 Crore varaikkum Basic Registration eligible. Ippo GST thevai illai."
        )
        summary_en = (
            "You qualify for FSSAI Basic Registration (Form A, Rs. 100/year) under the 2026 Rs. 1.5 Crore limit. "
            "You do NOT need regular GST registration right now."
        )
    elif tier == "STATE_LICENSE":
        summary_ta = (
            "உங்கள் வணிக அளவு / வருமானம் காரணமாக FSSAI மாநில உரிமம் (State License - Form B) தேவைப்படுகிறது."
        )
        summary_tanglish = (
            "Unga turnover alladhu daily capacity adhigama irukkuradhaala FSSAI State License (Form B) thevai."
        )
        summary_en = (
            "Based on turnover (> Rs. 1.5 Cr) or production capacity (> 100 kg/day), you require an FSSAI State License (Form B)."
        )
    else:
        summary_ta = (
            "உங்கள் உணவு வகை அல்லது வருமானம் காரணமாக மத்திய உரிமம் (Central License) சரிபார்ப்பு தேவை."
        )
        summary_tanglish = (
            "Food category 13 alladhu turnover adhigama irukkuradhaala Central License review thevai."
        )
        summary_en = (
            "Central FSSAI License review is required due to turnover (> Rs. 50 Cr) or Category 13 nutritional products."
        )

    return EligibilityResult(
        tier=tier,
        form_type=form_type,
        annual_fee_inr=fee,
        validity_note=validity_note,
        gst_required=gst_required,
        gst_advice=gst_advice,
        recommended_kob_group=profile.kob_group,
        recommended_kob=profile.kind_of_business,
        warnings=warnings,
        summary_ta=summary_ta,
        summary_tanglish=summary_tanglish,
        summary_en=summary_en,
    )
