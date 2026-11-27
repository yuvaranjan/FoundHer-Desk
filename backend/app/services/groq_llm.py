from __future__ import annotations

import os
import re
from typing import TypeVar

from groq import Groq
from pydantic import BaseModel

T = TypeVar("T", bound=BaseModel)

THINK_BLOCK_RE = re.compile(r"<think>.*?</think>", flags=re.DOTALL | re.IGNORECASE)
CODE_FENCE_RE = re.compile(r"^```(?:json)?\s*|\s*```$", flags=re.IGNORECASE)


class MissingConfigError(RuntimeError):
    """Raised when a required external API key is missing."""


def clean_json_text(raw: str) -> str:
    """Strip Qwen <think> blocks and markdown code fences before Pydantic validation."""
    text = THINK_BLOCK_RE.sub("", raw or "").strip()
    text = CODE_FENCE_RE.sub("", text).strip()
    if not text.startswith("{"):
        start = text.find("{")
        end = text.rfind("}")
        if start != -1 and end > start:
            text = text[start : end + 1]
    return text


def get_groq_llm_model(model_env: str = "GROQ_LLM_MODEL", default_model: str = "qwen/qwen3.8-27b") -> str:
    return os.getenv(model_env, default_model).strip() or default_model


def groq_json_completion(
    messages: list[dict],
    response_model: type[T],
    temperature: float = 0.1,
    model_env: str = "GROQ_LLM_MODEL",
    default_model: str = "qwen/qwen3.8-27b",
) -> T:
    """Call Groq chat completions in JSON mode and validate against a Pydantic model."""
    api_key = os.getenv("GROQ_API_KEY", "").strip()
    if not api_key:
        raise MissingConfigError("GROQ_API_KEY is not configured in backend/.env.")

    model_id = get_groq_llm_model(model_env=model_env, default_model=default_model)
    client = Groq(api_key=api_key)
    completion = client.chat.completions.create(
        model=model_id,
        messages=messages,
        response_format={"type": "json_object"},
        temperature=temperature,
    )
    raw_content = (completion.choices[0].message.content or "").strip()
    cleaned = clean_json_text(raw_content)
    return response_model.model_validate_json(cleaned)
