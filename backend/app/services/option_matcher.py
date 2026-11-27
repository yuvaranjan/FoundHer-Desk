from __future__ import annotations

import os
import re

from pydantic import BaseModel, Field

from app.schemas import AppLanguage, MatchOptionResponse, PortalOption
from app.services.groq_llm import groq_json_completion


class _OptionChoice(BaseModel):
    matched_value: str = Field(default="")
    matched_label: str = Field(default="")
    confidence: float = Field(default=0.8)


def _normalize(text: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"[^a-z0-9\s]", " ", (text or "").lower())).strip()


def match_portal_option(
    field_label: str,
    user_text: str,
    options: list[PortalOption],
    language: AppLanguage = AppLanguage.TANGLISH,
) -> MatchOptionResponse:
    """Match a spoken/typed answer to either a free-text input or an exact FoSCoS dropdown option."""
    cleaned_input = (user_text or "").strip()
    if not options:
        return MatchOptionResponse(
            matched_value=cleaned_input,
            matched_label=cleaned_input,
            confidence=1.0 if cleaned_input else 0.0,
        )

    valid_opts = [
        o for o in options
        if o.value and o.value.lower() not in ("null", "undefined", "") and not o.text.lower().startswith("select")
    ]
    if not valid_opts:
        valid_opts = options

    norm_user = _normalize(cleaned_input)
    user_nums = re.findall(r"\d+", norm_user)
    user_tokens = [t for t in norm_user.split() if len(t) >= 2]

    # 1. Exact or substring match
    for opt in valid_opts:
        norm_opt = _normalize(opt.text)
        if norm_user and (norm_user == norm_opt or norm_user in norm_opt):
            return MatchOptionResponse(matched_value=opt.value, matched_label=opt.text, confidence=1.0)

    # 2. Exact number match (e.g., "ward 13" or "13" -> "Coimbatore Corporation Ward-13")
    if user_nums:
        target_num = user_nums[-1]
        num_hits = [
            o for o in valid_opts
            if re.search(rf"(?<!\d){re.escape(target_num)}(?!\d)", o.text)
        ]
        if len(num_hits) == 1:
            return MatchOptionResponse(matched_value=num_hits[0].value, matched_label=num_hits[0].text, confidence=0.95)

    # 3. Token overlap scoring
    best_opt = None
    best_score = 0.0
    for opt in valid_opts:
        opt_tokens = set(_normalize(opt.text).split())
        if not user_tokens or not opt_tokens:
            continue
        overlap = sum(1 for t in user_tokens if t in opt_tokens)
        score = overlap / max(len(user_tokens), 1)
        if score > best_score:
            best_score = score
            best_opt = opt

    if best_opt is not None and best_score >= 0.5:
        return MatchOptionResponse(matched_value=best_opt.value, matched_label=best_opt.text, confidence=best_score)

    # 4. Groq Qwen constrained fallback if configured
    if os.getenv("GROQ_API_KEY", "").strip():
        try:
            opt_lines = "\n".join(f'- value="{o.value}" | label="{o.text}"' for o in valid_opts[:80])
            prompt = (
                f"Field: {field_label}\n"
                f"User said ({language.value}): {cleaned_input}\n"
                f"Available portal options:\n{opt_lines}\n\n"
                'Pick the closest matching option. Respond ONLY with JSON: {"matched_value": "...", "matched_label": "...", "confidence": 0.9}'
            )
            chosen = groq_json_completion(
                messages=[{"role": "user", "content": prompt}],
                response_model=_OptionChoice,
                temperature=0.0,
            )
            by_val = {o.value: o for o in valid_opts}
            if chosen.matched_value in by_val:
                o = by_val[chosen.matched_value]
                return MatchOptionResponse(matched_value=o.value, matched_label=o.text, confidence=chosen.confidence)
        except Exception:
            pass

    fallback = best_opt or valid_opts[0]
    return MatchOptionResponse(matched_value=fallback.value, matched_label=fallback.text, confidence=0.3)
