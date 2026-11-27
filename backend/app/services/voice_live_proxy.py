from __future__ import annotations

import asyncio
import base64
import json
import os

from fastapi import WebSocket, WebSocketDisconnect

from app.schemas import AppLanguage, EntrepreneurProfile, validate_readiness
from app.services.food_mapper import map_food_products
from app.services.rules_engine import evaluate_eligibility
from app.services.voice_turn_service import _ProfilePatch, merge_profile_patch


def _live_system_instruction(language: AppLanguage) -> str:
    lang_line = {
        AppLanguage.TAMIL: "Speak in warm, simple Tamil (தமிழ்). Keep replies short (1-2 sentences).",
        AppLanguage.TANGLISH: "Speak in friendly, simple Tanglish (Tamil + English mix naturally). Keep replies short (1-2 sentences).",
        AppLanguage.ENGLISH: "Speak in simple, warm, clear English. Keep replies short (1-2 sentences).",
    }[language]
    return (
        "You are FoundHer Desk, a voice co-pilot helping women in Tamil Nadu apply for FSSAI Basic Registration (Form A).\n"
        f"{lang_line}\n"
        "Collect these details naturally, one or two at a time:\n"
        "- applicant_name, business_name\n"
        "- products_description (what foods she cooks/makes/sells)\n"
        "- annual_turnover_inr (convert lakhs/crores to integer INR)\n"
        "- premises_address, district, pincode, ownership (owned/family_owned/rented)\n"
        "- mobile (10 digits)\n"
        "RULE: Whenever the user gives any detail, IMMEDIATELY call the `update_profile` tool with those fields. "
        "NEVER ask her to speak Aadhaar or PAN numbers aloud — tell her she can scan IDs on the next Documents screen."
    )


async def handle_gemini_live_websocket(websocket: WebSocket, language: AppLanguage) -> None:
    """Bidirectional WebSocket proxy between Android audio (16kHz PCM in / 24kHz PCM out) and Gemini Live API."""
    await websocket.accept()
    api_key = os.getenv("GEMINI_API_KEY", "").strip()
    if not api_key:
        await websocket.send_json({
            "type": "error",
            "message": "GEMINI_API_KEY is not configured in backend/.env for Gemini Live mode.",
        })
        await websocket.close(code=1008)
        return

    from google import genai
    from google.genai import types

    live_model = os.getenv("GEMINI_LIVE_MODEL", "gemini-2.5-flash-native-audio-preview").strip()
    client = genai.Client(api_key=api_key)

    profile = EntrepreneurProfile()

    update_profile_tool = types.FunctionDeclaration(
        name="update_profile",
        description="Save newly provided entrepreneur business, food product, turnover, or address details into the Form A profile.",
        parameters=types.Schema(
            type=types.Type.OBJECT,
            properties={
                "applicant_name": types.Schema(type=types.Type.STRING),
                "business_name": types.Schema(type=types.Type.STRING),
                "mobile": types.Schema(type=types.Type.STRING),
                "email": types.Schema(type=types.Type.STRING),
                "premises_address": types.Schema(type=types.Type.STRING),
                "district": types.Schema(type=types.Type.STRING),
                "pincode": types.Schema(type=types.Type.STRING),
                "ownership": types.Schema(type=types.Type.STRING, enum=["owned", "family_owned", "rented"]),
                "property_owner_name": types.Schema(type=types.Type.STRING),
                "products_description": types.Schema(type=types.Type.STRING),
                "annual_turnover_inr": types.Schema(type=types.Type.INTEGER),
                "daily_capacity_kg": types.Schema(type=types.Type.NUMBER),
            },
        ),
    )

    config = types.LiveConnectConfig(
        response_modalities=[types.Modality.AUDIO],
        system_instruction=types.Content(parts=[types.Part.from_text(text=_live_system_instruction(language))]),
        tools=[types.Tool(function_declarations=[update_profile_tool])],
    )

    try:
        async with client.aio.live.connect(model=live_model, config=config) as session:
            await websocket.send_json({"type": "ready", "model": live_model})

            async def client_to_gemini() -> None:
                nonlocal profile
                try:
                    while True:
                        raw = await websocket.receive_text()
                        msg = json.loads(raw)
                        msg_type = msg.get("type")
                        if msg_type == "audio" and msg.get("data"):
                            pcm_bytes = base64.b64decode(msg["data"])
                            await session.send_realtime_input(
                                audio=types.Blob(data=pcm_bytes, mime_type="audio/pcm;rate=16000")
                            )
                        elif msg_type == "text" and msg.get("text"):
                            await session.send_client_content(
                                turns=types.Content(
                                    role="user",
                                    parts=[types.Part.from_text(text=msg["text"])],
                                ),
                                turn_complete=True,
                            )
                        elif msg_type == "sync_profile" and isinstance(msg.get("profile"), dict):
                            profile = EntrepreneurProfile.model_validate(msg["profile"])
                except WebSocketDisconnect:
                    return

            async def gemini_to_client() -> None:
                nonlocal profile
                async for response in session.receive():
                    server_content = getattr(response, "server_content", None)
                    if server_content is not None:
                        model_turn = getattr(server_content, "model_turn", None)
                        if model_turn and getattr(model_turn, "parts", None):
                            for part in model_turn.parts:
                                inline = getattr(part, "inline_data", None)
                                if inline and getattr(inline, "data", None):
                                    b64 = base64.b64encode(inline.data).decode("ascii")
                                    await websocket.send_json({"type": "audio", "data": b64})
                                text_part = getattr(part, "text", None)
                                if text_part:
                                    await websocket.send_json({"type": "transcript", "role": "assistant", "text": text_part})

                        input_tx = getattr(server_content, "input_transcription", None)
                        if input_tx and getattr(input_tx, "text", None):
                            await websocket.send_json({"type": "transcript", "role": "user", "text": input_tx.text})

                        output_tx = getattr(server_content, "output_transcription", None)
                        if output_tx and getattr(output_tx, "text", None):
                            await websocket.send_json({"type": "transcript", "role": "assistant", "text": output_tx.text})

                    tool_call = getattr(response, "tool_call", None)
                    if tool_call and getattr(tool_call, "function_calls", None):
                        fn_responses = []
                        for fc in tool_call.function_calls:
                            if fc.name == "update_profile":
                                args = dict(fc.args or {})
                                patch = _ProfilePatch.model_validate(args)
                                profile = merge_profile_patch(profile, patch)
                                if profile.products_description.strip():
                                    mapped = map_food_products(profile.products_description, use_llm_fallback=True)
                                    if mapped.matches:
                                        profile.food_categories = mapped.matches
                                        profile.kob_group = mapped.recommended_kob_group
                                        profile.kind_of_business = mapped.recommended_kob

                                eligibility = (
                                    evaluate_eligibility(profile)
                                    if profile.annual_turnover_inr is not None or profile.food_categories
                                    else None
                                )
                                readiness = validate_readiness(profile)
                                await websocket.send_json({
                                    "type": "profile_update",
                                    "profile": profile.model_dump(mode="json"),
                                    "eligibility": eligibility.model_dump(mode="json") if eligibility else None,
                                    "readiness": readiness.model_dump(mode="json"),
                                })
                                fn_responses.append(
                                    types.FunctionResponse(
                                        id=fc.id,
                                        name=fc.name,
                                        response={
                                            "saved": True,
                                            "missing_fields": readiness.missing_fields,
                                            "mapped_codes": [m.code for m in profile.food_categories],
                                        },
                                    )
                                )
                        if fn_responses:
                            await session.send_tool_response(function_responses=fn_responses)

            sender_task = asyncio.create_task(client_to_gemini())
            receiver_task = asyncio.create_task(gemini_to_client())
            done, pending = await asyncio.wait(
                [sender_task, receiver_task],
                return_when=asyncio.FIRST_COMPLETED,
            )
            for t in pending:
                t.cancel()
            for t in done:
                exc = t.exception()
                if exc and not isinstance(exc, WebSocketDisconnect):
                    raise exc
    except WebSocketDisconnect:
        return
    except Exception as exc:
        try:
            await websocket.send_json({"type": "error", "message": f"Gemini Live session error: {exc}"})
            await websocket.close(code=1011)
        except Exception:
            pass
