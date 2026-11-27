from __future__ import annotations

from app.schemas import DomFallbackAction, DomFallbackRequest
from app.services.groq_llm import groq_json_completion


def resolve_dom_fallback(req: DomFallbackRequest) -> DomFallbackAction:
    """Use Groq Qwen 3.8 on a pruned, PII-safe DOM snapshot when deterministic FoSCoS selectors fail."""
    # Safety check: if CAPTCHA/OTP/Payment is visible in element labels, pause for human immediately
    joined_text = " ".join(f"{e.label} {e.placeholder} {e.text} {e.id} {e.name}".lower() for e in req.elements)
    if any(k in joined_text for k in ("captcha", "otp", "enter otp", "verify otp")):
        return DomFallbackAction(
            action="pause_for_human",
            reason="OTP or CAPTCHA checkpoint detected on page.",
            human_message_ta="திரையில் உள்ள CAPTCHA அல்லது OTP-ஐ நீங்களே உள்ளிடவும்.",
            human_message_tanglish="Screen-la irukura CAPTCHA illa OTP-a neengale enter pannunga.",
            human_message_en="Please enter the CAPTCHA or OTP directly on screen.",
        )
    if any(k in joined_text for k in ("pay now", "make payment", "upi", "netbanking", "final submit")):
        return DomFallbackAction(
            action="pause_for_human",
            reason="Payment or final submit detected — never auto-clicked.",
            human_message_ta="₹100 கட்டணம் மற்றும் இறுதி சமர்ப்பிப்பை நீங்களே சரிபார்த்து உறுதிப்படுத்தவும்.",
            human_message_tanglish="Rs.100 payment-um final submit-um neengale check panni confirm pannunga.",
            human_message_en="Please review and confirm the Rs. 100 payment and final submission yourself.",
        )

    # Send only non-sensitive profile hints needed for form mapping
    safe_profile = {
        "applicant_name": req.profile.applicant_name,
        "business_name": req.profile.business_name,
        "state": req.profile.state,
        "district": req.profile.district,
        "pincode": req.profile.pincode,
        "premises_address": req.profile.premises_address,
        "kob_group": req.profile.kob_group,
        "kind_of_business": req.profile.kind_of_business,
        "food_category_codes": [c.code for c in req.profile.food_categories],
        "annual_turnover_inr": req.profile.annual_turnover_inr,
    }

    prompt = (
        "You are a web form recovery assistant for India's FSSAI FoSCoS portal.\n"
        "Given the current stage, error, and pruned interactive DOM elements, pick the safest CSS selector and action.\n"
        "NEVER choose 'click' on any payment, UPI, or final submit button — return 'pause_for_human' instead.\n"
        "Respond ONLY with valid JSON matching:\n"
        '{"action": "fill|select|click|pause_for_human|noop", "selector": "", "value": "", "reason": "", '
        '"human_message_ta": "", "human_message_tanglish": "", "human_message_en": ""}\n\n'
        f"URL: {req.page_url}\nStage: {req.stage}\nError: {req.error_message}\n"
        f"Safe Profile: {safe_profile}\n"
        f"Elements: {[e.model_dump() for e in req.elements[:60]]}"
    )

    return groq_json_completion(
        messages=[{"role": "user", "content": prompt}],
        response_model=DomFallbackAction,
        temperature=0.0,
    )
