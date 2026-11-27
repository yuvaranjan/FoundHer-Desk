from __future__ import annotations

import json
import os
import re
from functools import lru_cache
from pathlib import Path

from pydantic import BaseModel, Field

from app.schemas import FoodCategoryMatch, FoodMapResponse
from app.services.groq_llm import groq_json_completion

TAXONOMY_PATH = Path(__file__).resolve().parent.parent / "data" / "fssai_taxonomy.json"


@lru_cache(maxsize=1)
def load_taxonomy() -> dict:
    with TAXONOMY_PATH.open("r", encoding="utf-8") as fh:
        return json.load(fh)


class _GroqFoodCodeSelection(BaseModel):
    codes: list[str] = Field(default_factory=list, description="List of matching FSSAI category codes from taxonomy")
    recommended_kob: str = Field(default="General Manufacturing")


def _normalize(text: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"[,/|;]+", " ", text.lower())).strip()


def _keyword_matches(normalized_text: str, keyword: str) -> list[tuple[int, int]]:
    kw = keyword.lower().strip()
    if not kw:
        return []
    # For ASCII words, match on word boundaries so e.g. 'oil' doesn't match 'boiled'
    if kw.isascii():
        pattern = r"(?<![a-z0-9])" + re.escape(kw) + r"(?![a-z0-9])"
        return [(m.start(), m.end()) for m in re.finditer(pattern, normalized_text)]
    idx = normalized_text.find(kw)
    if idx >= 0:
        return [(idx, idx + len(kw))]
    return []


def _infer_kob(text_norm: str, matches: list[FoodCategoryMatch], taxonomy: dict) -> tuple[str, str]:
    # Strong operational channel cues override product-word counts:
    # e.g. "Sweta selling brownies on cloud kitchen" -> Food Services / Food Vending Establishment
    cloud_cues = ("cloud kitchen", "swiggy", "zomato", "online delivery", "tiffin", "dabba", "home kitchen", "canteen")
    if any(_keyword_matches(text_norm, c) for c in cloud_cues):
        return "Food Services", "Food Vending Establishment"

    best_group = "Manufacturer"
    best_kob = "General Manufacturing"
    best_hits = 0

    for kob_entry in taxonomy.get("kobs", []):
        hits = sum(1 for kw in kob_entry.get("keywords", []) if _keyword_matches(text_norm, kw))
        if hits > best_hits:
            best_hits = hits
            best_group = kob_entry["kob_group"]
            best_kob = kob_entry["kind_of_business"]

    if best_hits == 0 and matches:
        codes = {m.code for m in matches}
        if codes == {"16"}:
            return "Food Services", "Food Vending Establishment"
        first_code = matches[0].code
        for cat in taxonomy.get("categories", []):
            if cat["code"] == first_code:
                return cat["default_kob_group"], cat["default_kob"]

    return best_group, best_kob


def _groq_fallback_map(products_text: str, taxonomy: dict) -> list[str]:
    api_key = os.getenv("GROQ_API_KEY", "").strip()
    if not api_key:
        return []
    try:
        summary_lines = [
            f"{c['code']}: {c['official_name']} ({c['tanglish_summary']})"
            for c in taxonomy.get("categories", [])
        ]
        prompt = (
            "Map this Indian home/small food seller's products to the exact FSSAI Food Category codes.\n"
            "Respond ONLY with valid JSON matching: {\"codes\": [\"04\", ...], \"recommended_kob\": \"Petty Manufacturer\"}.\n"
            f"Products described: {products_text}\n\n"
            "Valid FSSAI codes:\n" + "\n".join(summary_lines)
        )
        parsed = groq_json_completion(
            messages=[{"role": "user", "content": prompt}],
            response_model=_GroqFoodCodeSelection,
            temperature=0.0,
        )
        valid_codes = {c["code"] for c in taxonomy.get("categories", [])}
        return [c for c in parsed.codes if c in valid_codes]
    except Exception:
        return []


def map_food_products(products_text: str, use_llm_fallback: bool = True) -> FoodMapResponse:
    """Map Tamil, Tanglish, or English product descriptions to official FoSCoS Food Category codes."""
    taxonomy = load_taxonomy()
    text_norm = _normalize(products_text)
    if not text_norm:
        return FoodMapResponse(
            matches=[],
            recommended_kob_group="Manufacturer",
            recommended_kob="Petty Manufacturer",
            unmatched_terms=[],
        )

    matches_by_code: dict[str, list[str]] = {}
    matched_tokens: set[str] = set()
    occupied_spans: list[tuple[int, int]] = []

    # Match longest synonyms first so phrases like "idli podi" or "idli maavu"
    # claim their span and don't falsely trigger standalone "idli" (Category 16).
    all_synonyms: list[tuple[str, dict]] = []
    for cat in taxonomy.get("categories", []):
        for syn in cat.get("synonyms", []):
            all_synonyms.append((syn, cat))
    all_synonyms.sort(key=lambda item: len(item[0]), reverse=True)

    def _overlaps(span: tuple[int, int]) -> bool:
        return any(not (span[1] <= s or span[0] >= e) for s, e in occupied_spans)

    for syn, cat in all_synonyms:
        spans = _keyword_matches(text_norm, syn)
        free_spans = [sp for sp in spans if not _overlaps(sp)]
        if free_spans:
            occupied_spans.extend(free_spans)
            matches_by_code.setdefault(cat["code"], []).append(syn)
            for part in _normalize(syn).split():
                matched_tokens.add(part)

    cat_by_code = {c["code"]: c for c in taxonomy.get("categories", [])}
    matches: list[FoodCategoryMatch] = []
    for code, hits in matches_by_code.items():
        cat = cat_by_code[code]
        matches.append(
            FoodCategoryMatch(
                code=code,
                official_name=cat["official_name"],
                tamil_name=cat.get("tamil_name", ""),
                tanglish_summary=cat.get("tanglish_summary", ""),
                matched_items=sorted(set(hits)),
                confidence=1.0,
                source="taxonomy",
                restricted_for_basic=bool(cat.get("restricted_for_basic", False)),
            )
        )

    # Identify unmatched meaningful words (>3 chars, not common filler words)
    filler = {
        "home", "made", "homemade", "sell", "selling", "make", "making", "veetla", "naan",
        "panni", "vikren", "seiren", "food", "items", "products", "and", "with", "from", "the",
        "for", "per", "day", "year", "small", "business", "kitchen",
    }
    raw_words = [w for w in text_norm.split() if len(w) > 3 and w not in filler]
    unmatched = [w for w in raw_words if w not in matched_tokens]

    # Use Groq Qwen fallback only if nothing matched deterministically (or major unknown terms remain)
    if use_llm_fallback and (not matches or len(unmatched) >= 2):
        ai_codes = _groq_fallback_map(products_text, taxonomy)
        existing_codes = {m.code for m in matches}
        for code in ai_codes:
            if code not in existing_codes and code in cat_by_code:
                cat = cat_by_code[code]
                matches.append(
                    FoodCategoryMatch(
                        code=cat["code"],
                        official_name=cat["official_name"],
                        tamil_name=cat.get("tamil_name", ""),
                        tanglish_summary=cat.get("tanglish_summary", ""),
                        matched_items=[products_text.strip()[:40]],
                        confidence=0.85,
                        source="groq",
                        restricted_for_basic=bool(cat.get("restricted_for_basic", False)),
                    )
                )

    kob_group, kob = _infer_kob(text_norm, matches, taxonomy)
    matches.sort(key=lambda m: m.code)

    return FoodMapResponse(
        matches=matches,
        recommended_kob_group=kob_group,
        recommended_kob=kob,
        unmatched_terms=unmatched[:10],
    )
