from __future__ import annotations

import os

import httpx

from app.schemas import AppLanguage

SARVAM_TTS_URL = "https://api.sarvam.ai/text-to-speech"


def synthesize_speech_sarvam(text: str, language: AppLanguage) -> str | None:
    """Synthesize natural Tamil / Tanglish / English speech via Sarvam AI Bulbul v3.

    Returns a base64-encoded WAV audio string, or None when SARVAM_API_KEY is unset
    or the upstream call fails (so the Android app can seamlessly fall back).
    """
    api_key = os.getenv("SARVAM_API_KEY", "").strip()
    clean_text = (text or "").strip()
    if not api_key or not clean_text:
        return None

    # Sarvam bulbul:v3 limit per request is compact; keep voice responses concise
    if len(clean_text) > 500:
        clean_text = clean_text[:497].rstrip() + "..."

    model = os.getenv("SARVAM_TTS_MODEL", "bulbul:v3").strip() or "bulbul:v3"
    speaker = os.getenv("SARVAM_TTS_SPEAKER", "kavitha").strip() or "kavitha"
    lang_code = "en-IN" if language == AppLanguage.ENGLISH else "ta-IN"

    payload = {
        "text": clean_text,
        "language_code": lang_code,
        "model": model,
        "speaker": speaker,
        "pace": 1.0,
        "speech_sample_rate": 22050,
        "enable_preprocessing": True,
    }
    headers = {
        "api-subscription-key": api_key,
        "Content-Type": "application/json",
    }

    try:
        with httpx.Client(timeout=15.0) as client:
            resp = client.post(SARVAM_TTS_URL, json=payload, headers=headers)
        if resp.status_code != 200:
            return None
        data = resp.json()
        audios = data.get("audios") or []
        return str(audios[0]) if audios else None
    except Exception:
        return None
