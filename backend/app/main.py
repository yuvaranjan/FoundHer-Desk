from __future__ import annotations

import os
from pathlib import Path

from dotenv import load_dotenv
from fastapi import FastAPI, File, Form, HTTPException, Query, UploadFile, WebSocket
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import Response

from app.schemas import (
    AppLanguage,
    DomFallbackAction,
    DomFallbackRequest,
    EligibilityResult,
    EntrepreneurProfile,
    FoodMapRequest,
    FoodMapResponse,
    IfscResult,
    MatchOptionRequest,
    MatchOptionResponse,
    NocGenerateRequest,
    OcrResult,
    PortalOption,
    ReadinessResult,
    TextTurnRequest,
    TtsRequest,
    TtsResponse,
    VoiceTurnResponse,
    validate_readiness,
)
from app.services.dom_fallback import resolve_dom_fallback
from app.services.food_mapper import load_taxonomy, map_food_products
from app.services.groq_llm import MissingConfigError, get_groq_llm_model
from app.services.noc_generator import generate_noc_pdf
from app.services.ocr_service import extract_document_ocr, lookup_ifsc
from app.services.option_matcher import match_portal_option
from app.services.rules_engine import evaluate_eligibility
from app.services.stt_service import transcribe_audio
from app.services.tts_service import synthesize_speech_sarvam
from app.services.voice_live_proxy import handle_gemini_live_websocket
from app.services.voice_turn_service import process_audio_turn, process_text_turn

# Load backend/.env if present
load_dotenv(Path(__file__).resolve().parent.parent / ".env")

app = FastAPI(
    title="FoundHer Desk API",
    version="0.1.0",
    description="Phone-first FSSAI Basic Registration Co-Pilot Backend",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/health")
def health() -> dict:
    return {
        "status": "ok",
        "groq_configured": bool(os.getenv("GROQ_API_KEY", "").strip()),
        "groq_llm_model": get_groq_llm_model(),
        "sarvam_configured": bool(os.getenv("SARVAM_API_KEY", "").strip()),
        "gemini_configured": bool(os.getenv("GEMINI_API_KEY", "").strip()),
    }


@app.post("/api/tts", response_model=TtsResponse)
def text_to_speech(req: TtsRequest) -> TtsResponse:
    audio_b64 = synthesize_speech_sarvam(req.text, req.language)
    return TtsResponse(
        audio_base64=audio_b64,
        provider="sarvam" if audio_b64 else "fallback",
    )


@app.get("/api/taxonomy")
def get_taxonomy() -> dict:
    return load_taxonomy()


@app.post("/api/food-map", response_model=FoodMapResponse)
def food_map(req: FoodMapRequest) -> FoodMapResponse:
    return map_food_products(req.products_text, use_llm_fallback=True)


@app.post("/api/eligibility", response_model=EligibilityResult)
def eligibility(profile: EntrepreneurProfile) -> EligibilityResult:
    return evaluate_eligibility(profile)


@app.post("/api/profile/validate", response_model=ReadinessResult)
def validate_profile(profile: EntrepreneurProfile) -> ReadinessResult:
    return validate_readiness(profile)


@app.post("/api/noc/generate")
def noc_generate(req: NocGenerateRequest) -> Response:
    pdf_bytes = generate_noc_pdf(req)
    return Response(
        content=pdf_bytes,
        media_type="application/pdf",
        headers={"Content-Disposition": 'attachment; filename="home_kitchen_noc.pdf"'},
    )


@app.get("/api/ifsc/{ifsc}", response_model=IfscResult)
async def ifsc_check(ifsc: str) -> IfscResult:
    return await lookup_ifsc(ifsc)


@app.post("/api/ocr/document", response_model=OcrResult)
async def ocr_document(
    document_type: str = Form("id_card"),
    file: UploadFile = File(...),
) -> OcrResult:
    try:
        content = await file.read()
        return await extract_document_ocr(
            image_bytes=content,
            mime_type=file.content_type or "image/jpeg",
            document_type=document_type,
        )
    except MissingConfigError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"OCR processing error: {exc}") from exc


@app.post("/api/voice/turn", response_model=VoiceTurnResponse)
async def voice_turn(
    language: AppLanguage = Form(AppLanguage.TANGLISH),
    current_step: int = Form(0),
    profile_json: str = Form("{}"),
    audio: UploadFile = File(...),
) -> VoiceTurnResponse:
    try:
        profile = EntrepreneurProfile.model_validate_json(profile_json or "{}")
        audio_bytes = await audio.read()
        return process_audio_turn(
            audio_bytes=audio_bytes,
            filename=audio.filename or "voice.wav",
            profile=profile,
            language=language,
            current_step=current_step,
        )
    except MissingConfigError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"Voice turn error: {exc}") from exc


@app.post("/api/intake/text-turn", response_model=VoiceTurnResponse)
def text_turn(req: TextTurnRequest) -> VoiceTurnResponse:
    try:
        return process_text_turn(
            text=req.text,
            profile=req.profile,
            language=req.language,
            current_step=req.current_step,
        )
    except MissingConfigError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"Text intake error: {exc}") from exc


@app.post("/api/foscos/dom-fallback", response_model=DomFallbackAction)
def dom_fallback(req: DomFallbackRequest) -> DomFallbackAction:
    try:
        return resolve_dom_fallback(req)
    except MissingConfigError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"DOM fallback error: {exc}") from exc


@app.post("/api/foscos/match-option", response_model=MatchOptionResponse)
def foscos_match_option(req: MatchOptionRequest) -> MatchOptionResponse:
    return match_portal_option(
        field_label=req.field_label,
        user_text=req.user_text,
        options=req.options,
        language=req.language,
    )


@app.post("/api/foscos/match-option-audio", response_model=MatchOptionResponse)
async def foscos_match_option_audio(
    field_label: str = Form(""),
    language: AppLanguage = Form(AppLanguage.TANGLISH),
    options_json: str = Form("[]"),
    audio: UploadFile = File(...),
) -> MatchOptionResponse:
    import json

    try:
        audio_bytes = await audio.read()
        transcript = transcribe_audio(
            audio_bytes=audio_bytes,
            filename=audio.filename or "field.wav",
            language=language,
        )
        raw_opts = json.loads(options_json or "[]")
        options = [PortalOption.model_validate(o) for o in raw_opts]
        return match_portal_option(
            field_label=field_label,
            user_text=transcript,
            options=options,
            language=language,
        )
    except MissingConfigError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"Option match error: {exc}") from exc


@app.websocket("/ws/voice/live")
async def voice_live_ws(
    websocket: WebSocket,
    language: AppLanguage = Query(AppLanguage.TANGLISH),
) -> None:
    await handle_gemini_live_websocket(websocket=websocket, language=language)
