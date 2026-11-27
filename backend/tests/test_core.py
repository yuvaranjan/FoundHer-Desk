from __future__ import annotations

from app.schemas import (
    AppLanguage,
    DomElementSnapshot,
    DomFallbackRequest,
    EntrepreneurProfile,
    FoodCategoryMatch,
    NocGenerateRequest,
    PortalOption,
    PremisesOwnership,
    validate_readiness,
)
from app.services.dom_fallback import resolve_dom_fallback
from app.services.food_mapper import map_food_products
from app.services.groq_llm import clean_json_text
from app.services.noc_generator import generate_noc_pdf
from app.services.ocr_service import compress_image_for_vision
from app.services.option_matcher import match_portal_option
from app.services.rules_engine import evaluate_eligibility
from app.services.tts_service import synthesize_speech_sarvam
from app.services.voice_turn_service import compute_requested_action


def test_2026_fssai_turnover_rules() -> None:
    # Rs. 3 Lakh -> Basic Registration
    p_3l = EntrepreneurProfile(annual_turnover_inr=3_00_000, kob_group="Manufacturer", kind_of_business="Petty Manufacturer")
    res_3l = evaluate_eligibility(p_3l)
    assert res_3l.tier == "BASIC_REGISTRATION"
    assert res_3l.annual_fee_inr == 100
    assert res_3l.gst_required is False

    # Rs. 12 Lakh -> Still Basic Registration under 2026 Rs. 1.5 Cr rule
    p_12l = EntrepreneurProfile(annual_turnover_inr=12_00_000)
    res_12l = evaluate_eligibility(p_12l)
    assert res_12l.tier == "BASIC_REGISTRATION"
    assert res_12l.gst_required is False

    # Rs. 1.2 Crore -> Basic Registration (under Rs. 1.5 Cr) & GST required (> 40L)
    p_12cr = EntrepreneurProfile(annual_turnover_inr=1_20_00_000)
    res_12cr = evaluate_eligibility(p_12cr)
    assert res_12cr.tier == "BASIC_REGISTRATION"
    assert res_12cr.gst_required is True

    # Rs. 2 Crore -> State License
    p_2cr = EntrepreneurProfile(annual_turnover_inr=2_00_00_000)
    assert evaluate_eligibility(p_2cr).tier == "STATE_LICENSE"

    # Rs. 60 Crore -> Central License
    p_60cr = EntrepreneurProfile(annual_turnover_inr=60_00_00_000)
    assert evaluate_eligibility(p_60cr).tier == "CENTRAL_LICENSE"

    # > 100 kg/day manufacturer -> State License even with small turnover
    p_cap = EntrepreneurProfile(
        annual_turnover_inr=5_00_000,
        kob_group="Manufacturer",
        kind_of_business="Petty Manufacturer",
        daily_capacity_kg=150.0,
    )
    assert evaluate_eligibility(p_cap).tier == "STATE_LICENSE"

    # Category 13 (Nutritional / Baby food) -> Central License review
    p_cat13 = EntrepreneurProfile(
        annual_turnover_inr=3_00_000,
        food_categories=[FoodCategoryMatch(code="13", official_name="Nutritional", restricted_for_basic=True)],
    )
    assert evaluate_eligibility(p_cat13).tier == "CENTRAL_LICENSE"


def test_tamil_tanglish_english_food_mapping() -> None:
    res_tanglish = map_food_products(
        "Naan Coimbatore-la veetla manga oorugai, idli podi, murukku, brownie panni vikren",
        use_llm_fallback=False,
    )
    codes = {m.code for m in res_tanglish.matches}
    assert codes == {"04", "07", "12", "18"}
    assert res_tanglish.recommended_kob_group == "Manufacturer"
    assert res_tanglish.recommended_kob == "General Manufacturing"

    # Sweta's Cloud Kitchen selling brownies -> Food Services / Food Vending Establishment + Code 07
    res_sweta = map_food_products("selling homemade brownies on cloud kitchen Swiggy Zomato", use_llm_fallback=False)
    assert any(m.code == "07" for m in res_sweta.matches)
    assert res_sweta.recommended_kob_group == "Food Services"
    assert res_sweta.recommended_kob == "Food Vending Establishment"

    res_tamil = map_food_products("வீட்டு சாப்பாடு, டிபன், பிரியாணி", use_llm_fallback=False)
    assert any(m.code == "16" for m in res_tamil.matches)
    assert res_tamil.recommended_kob == "Food Vending Establishment"

    res_batter = map_food_products("idli maavu and sathu maavu", use_llm_fallback=False)
    assert {m.code for m in res_batter.matches} == {"06"}


def test_noc_pdf_generation() -> None:
    req = NocGenerateRequest(
        applicant_name="Lakshmi Sundaram",
        business_name="Lakshmi Home Kitchen",
        premises_address="14 Gandhi Nagar, RS Puram",
        district="Coimbatore",
        state="Tamil Nadu",
        pincode="641002",
        property_owner_name="Sundaram Pillai",
        owner_relationship="Husband",
    )
    pdf_bytes = generate_noc_pdf(req)
    assert pdf_bytes.startswith(b"%PDF-")
    assert len(pdf_bytes) > 1500


def test_schema_gate_readiness() -> None:
    incomplete = EntrepreneurProfile(applicant_name="Meena", mobile="12345")
    r1 = validate_readiness(incomplete)
    assert r1.ready is False
    assert "business_name" in r1.missing_fields
    assert "mobile_invalid_10_digits" in r1.format_errors

    complete = EntrepreneurProfile(
        applicant_name="Meena Devi",
        business_name="Meena Pickles",
        mobile="9876543210",
        email="meena@example.com",
        premises_address="22 Anna Salai",
        district="Madurai",
        pincode="625001",
        ownership=PremisesOwnership.FAMILY_OWNED,
        products_description="Mango pickle",
        food_categories=[FoodCategoryMatch(code="04", official_name="Fruits and vegetables")],
        annual_turnover_inr=4_00_000,
        has_passport_photo=True,
        has_id_proof=True,
        has_address_proof=True,
        has_noc_pdf=True,
    )
    r2 = validate_readiness(complete)
    assert r2.ready is True
    assert r2.missing_fields == []
    assert r2.format_errors == []


def test_dom_fallback_always_pauses_for_otp_captcha_and_payment() -> None:
    req_otp = DomFallbackRequest(
        page_url="https://foscos.fssai.gov.in",
        elements=[DomElementSnapshot(tag="input", id="otpInput", label="Enter Mobile OTP")],
    )
    act_otp = resolve_dom_fallback(req_otp)
    assert act_otp.action == "pause_for_human"

    req_pay = DomFallbackRequest(
        page_url="https://foscos.fssai.gov.in",
        elements=[DomElementSnapshot(tag="button", text="Pay Now Rs. 100")],
    )
    act_pay = resolve_dom_fallback(req_pay)
    assert act_pay.action == "pause_for_human"


def test_qwen_json_cleanup_strips_think_and_fences() -> None:
    raw = """<think>Let me analyze the user's speech...</think>
```json
{"codes": ["04", "18"], "recommended_kob": "Petty Manufacturer"}
```"""
    cleaned = clean_json_text(raw)
    assert cleaned == '{"codes": ["04", "18"], "recommended_kob": "Petty Manufacturer"}'


def test_form_a_extended_defaults_and_sarvam_graceful_fallback(monkeypatch) -> None:
    p = EntrepreneurProfile(sub_division="Coimbatore North", village_or_ward="RS Puram")
    assert p.jurisdiction_type == "General"
    assert p.correspondence_same_as_premises is True
    assert p.registration_years == 1
    assert p.belongs_to == "Self"

    monkeypatch.delenv("SARVAM_API_KEY", raising=False)
    assert synthesize_speech_sarvam("வணக்கம்", AppLanguage.TAMIL) is None


def test_compress_image_for_vision_and_inline_scan_progression() -> None:
    import io
    from PIL import Image

    buf = io.BytesIO()
    Image.new("RGBA", (3000, 2000), color=(255, 120, 80, 255)).save(buf, format="PNG")
    compressed = compress_image_for_vision(buf.getvalue())
    with Image.open(io.BytesIO(compressed)) as out_img:
        assert max(out_img.size) == 1400
        assert out_img.format == "JPEG"

    p = EntrepreneurProfile(
        business_name="Anitha Pickles",
        mobile="9876543210",
        annual_turnover_inr=400000,
        food_categories=[FoodCategoryMatch(code="04", official_name="Fruits and vegetables")],
    )
    assert compute_requested_action(p) == "scan_id_front"
    p.has_id_proof = True
    assert compute_requested_action(p) == "scan_id_back"
    p.premises_address = "12 Gandhi Nagar"
    p.has_address_proof = True
    assert compute_requested_action(p) == "scan_photo"
    p.has_passport_photo = True
    assert compute_requested_action(p) == "none"


def test_portal_option_matcher_fuzzy_and_ward_numbers() -> None:
    opts = [
        PortalOption(value="9290", text="Anaimalai block"),
        PortalOption(value="9291", text="Annur block"),
        PortalOption(value="9332", text="Coimbatore Corporation Ward-13"),
        PortalOption(value="9333", text="Coimbatore Corporation Ward-14"),
    ]
    m1 = match_portal_option("Sub-Division", "ward 13", opts)
    assert m1.matched_value == "9332"
    m2 = match_portal_option("Sub-Division", "annur", opts)
    assert m2.matched_value == "9291"
    m3 = match_portal_option("Email", "sweta@example.com", [])
    assert m3.matched_value == "sweta@example.com"
