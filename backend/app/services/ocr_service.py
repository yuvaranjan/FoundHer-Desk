from __future__ import annotations

import base64
import io
import re

import httpx
from PIL import Image, ImageOps
from pydantic import BaseModel, Field

from app.schemas import IFSC_RE, PAN_RE, PINCODE_RE, IfscResult, OcrResult
from app.services.groq_llm import MissingConfigError, groq_json_completion


class _OcrExtractionSchema(BaseModel):
    extracted_name: str = Field(default="", description="Full name visible on the document")
    id_number: str = Field(default="", description="PAN number, Aadhaar last 4 / full number, or consumer number")
    address: str = Field(default="", description="Street / house address visible on the document")
    district: str = Field(default="", description="District / city")
    sub_division: str = Field(default="", description="Taluk / Tehsil / Sub-Division if visible")
    village_or_ward: str = Field(default="", description="Village / Town / Municipal ward if visible")
    state: str = Field(default="Tamil Nadu", description="Indian state")
    pincode: str = Field(default="", description="6-digit Indian pincode if visible")
    confidence_note: str = Field(default="", description="Short note on legibility or missing details")


def compress_image_for_vision(image_bytes: bytes, max_edge: int = 1400, quality: int = 85) -> bytes:
    """Normalize EXIF orientation, downscale large camera photos, and encode as compact RGB JPEG."""
    with Image.open(io.BytesIO(image_bytes)) as img:
        img = ImageOps.exif_transpose(img)
        if img.mode != "RGB":
            img = img.convert("RGB")
        w, h = img.size
        longest = max(w, h)
        if longest > max_edge:
            scale = max_edge / float(longest)
            img = img.resize((max(1, int(w * scale)), max(1, int(h * scale))), Image.Resampling.LANCZOS)
        out = io.BytesIO()
        img.save(out, format="JPEG", quality=quality, optimize=True)
        return out.getvalue()


def _mask_aadhaar_if_needed(doc_type: str, raw_id: str) -> tuple[str, str]:
    cleaned = re.sub(r"\s+", "", raw_id).upper()
    digits_only = re.sub(r"\D", "", cleaned)
    if "aadhaar" in doc_type.lower() or (len(digits_only) == 12 and cleaned == digits_only):
        last4 = digits_only[-4:] if len(digits_only) >= 4 else digits_only
        masked = f"XXXX-XXXX-{last4}" if last4 else ""
        return "", masked  # Never return or persist raw 12-digit Aadhaar
    return cleaned, cleaned


async def extract_document_ocr(
    image_bytes: bytes,
    mime_type: str,
    document_type: str,
) -> OcrResult:
    """Extract structured identity or address fields using compressed JPEG + Groq Qwen 3.8 Vision."""
    try:
        compressed_bytes = compress_image_for_vision(image_bytes)
        safe_mime = "image/jpeg"
    except Exception:
        compressed_bytes = image_bytes
        safe_mime = mime_type or "image/jpeg"

    b64_image = base64.b64encode(compressed_bytes).decode("ascii")
    data_url = f"data:{safe_mime};base64,{b64_image}"

    prompt = (
        f"You are extracting KYC/premises details from an Indian {document_type} document for FSSAI Basic Registration.\n"
        "Extract ONLY clearly visible fields. Do not guess missing digits.\n"
        "Notes by document type:\n"
        "- aadhaar_front: Usually shows full name, DOB, gender, and 12-digit Aadhaar number (address may NOT be on front).\n"
        "- aadhaar_back: Usually shows full address (C/O, Door No, Street, Village/Town, Taluk/Sub-Division, District, State, 6-digit Pincode).\n"
        "- electricity_bill: Shows consumer/owner name, premises address, district, sub_division (taluk/tehsil), village_or_ward, state, and 6-digit pincode.\n"
        "- pan: Shows full name and 10-character PAN.\n"
        "Return ONLY valid JSON with exact keys:\n"
        '{"extracted_name": "", "id_number": "", "address": "", "district": "", "sub_division": "", "village_or_ward": "", "state": "Tamil Nadu", "pincode": "", "confidence_note": ""}'
    )

    parsed = groq_json_completion(
        messages=[
            {
                "role": "user",
                "content": [
                    {"type": "text", "text": prompt},
                    {"type": "image_url", "image_url": {"url": data_url}},
                ],
            }
        ],
        response_model=_OcrExtractionSchema,
        temperature=0.0,
    )

    warnings: list[str] = []
    safe_id, masked_id = _mask_aadhaar_if_needed(document_type, parsed.id_number)
    if document_type.lower() == "pan" and safe_id and not PAN_RE.match(safe_id):
        warnings.append("Extracted PAN did not match standard 10-character PAN format — please verify.")

    pin = re.sub(r"\D", "", parsed.pincode)[:6]
    if pin and not PINCODE_RE.match(pin):
        warnings.append("Pincode did not match 6 digits — please verify.")

    if document_type.lower() in ("aadhaar_front", "aadhaar") and not parsed.address.strip():
        warnings.append("No address found on this side — please scan Aadhaar Back or Electricity Bill.")

    return OcrResult(
        document_type=document_type,
        extracted_name=parsed.extracted_name.strip(),
        id_number=safe_id,
        id_number_masked=masked_id,
        address=parsed.address.strip(),
        district=parsed.district.strip(),
        sub_division=parsed.sub_division.strip(),
        village_or_ward=parsed.village_or_ward.strip(),
        state=parsed.state.strip() or "Tamil Nadu",
        pincode=pin,
        confidence_note=parsed.confidence_note.strip(),
        warnings=warnings,
    )


async def lookup_ifsc(ifsc: str) -> IfscResult:
    """Validate bank IFSC code live against Razorpay's public IFSC API."""
    cleaned = re.sub(r"\s+", "", ifsc).upper()
    if not IFSC_RE.match(cleaned):
        return IfscResult(ifsc=cleaned, valid=False, error="Invalid IFSC format (expected 11 characters, e.g. SBIN0001234).")

    url = f"https://ifsc.razorpay.com/{cleaned}"
    async with httpx.AsyncClient(timeout=8.0) as client:
        resp = await client.get(url)
    if resp.status_code == 404:
        return IfscResult(ifsc=cleaned, valid=False, error="IFSC code not found.")
    if resp.status_code != 200:
        return IfscResult(ifsc=cleaned, valid=False, error=f"IFSC lookup failed (HTTP {resp.status_code}).")

    data = resp.json()
    return IfscResult(
        ifsc=cleaned,
        valid=True,
        bank=str(data.get("BANK", "")),
        branch=str(data.get("BRANCH", "")),
        city=str(data.get("CITY", "")),
        state=str(data.get("STATE", "")),
    )
