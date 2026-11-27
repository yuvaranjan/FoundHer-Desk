from __future__ import annotations

import os

import httpx

from app.schemas import AppLanguage
from app.services.groq_llm import MissingConfigError

SARVAM_STT_URL = "https://api.sarvam.ai/speech-to-text"


def _transcribe_sarvam(audio_bytes: bytes, filename: str, language: AppLanguage) -> str | None:
    """Transcribe Tamil / Tanglish / English audio using Sarvam AI Saaras STT."""
    api_key = os.getenv("SARVAM_API_KEY", "").strip()
    if not api_key:
        return None

    primary_model = os.getenv("SARVAM_STT_MODEL", "saaras:v4").strip() or "saaras:v4"
    models_to_try = [primary_model]
    if primary_model != "saaras:v3":
        models_to_try.append("saaras:v3")

    lang_code = "en-IN" if language == AppLanguage.ENGLISH else "ta-IN"
    mode = "codemix" if language == AppLanguage.TANGLISH else "transcribe"

    headers = {"api-subscription-key": api_key}
    for model in models_to_try:
        try:
            files = {"file": (filename or "voice.wav", audio_bytes, "audio/wav")}
            data = {
                "model": model,
                "language_code": lang_code,
                "mode": mode,
            }
            with httpx.Client(timeout=20.0) as client:
                resp = client.post(SARVAM_STT_URL, headers=headers, files=files, data=data)
            if resp.status_code == 200:
                tx = (resp.json().get("transcript") or "").strip()
                if tx:
                    return tx
            # If primary model returned 4xx (e.g., model name unavailable), try saaras:v3
            if 400 <= resp.status_code < 500:
                continue
            return None
        except Exception:
            continue
    return None


def _transcribe_groq_whisper(audio_bytes: bytes, filename: str, language: AppLanguage) -> str:
    groq_key = os.getenv("GROQ_API_KEY", "").strip()
    if not groq_key:
        raise MissingConfigError("Neither SARVAM_API_KEY nor GROQ_API_KEY is configured in backend/.env for STT.")

    from groq import Groq

    model_id = os.getenv("GROQ_WHISPER_MODEL", "whisper-large-v3-turbo").strip() or "whisper-large-v3-turbo"
    client = Groq(api_key=groq_key)

    kwargs: dict = {
        "file": (filename or "voice.wav", audio_bytes),
        "model": model_id,
        "prompt": (
            "Tamil, Tanglish, and English conversation about Indian home food business FSSAI registration: "
            "oorugai, idli podi, sambar podi, murukku, mixture, cake, veetu saapadu, tiffin, sathu maavu, "
            "Coimbatore, Chennai, Madurai, Trichy, Salem, lakh, crore, sari, aama, ok, confirm."
        ),
        "temperature": 0.0,
    }
    if language == AppLanguage.TAMIL:
        kwargs["language"] = "ta"
    elif language == AppLanguage.ENGLISH:
        kwargs["language"] = "en"

    result = client.audio.transcriptions.create(**kwargs)
    return (getattr(result, "text", "") or "").strip()


def transcribe_audio(audio_bytes: bytes, filename: str, language: AppLanguage) -> str:
    """Prefer Sarvam AI Saaras (ta-IN codemix/transcribe) for Tamil/Tanglish accuracy; fall back to Groq Whisper."""
    sarvam_tx = _transcribe_sarvam(audio_bytes=audio_bytes, filename=filename, language=language)
    if sarvam_tx is not None:
        return sarvam_tx
    return _transcribe_groq_whisper(audio_bytes=audio_bytes, filename=filename, language=language)
