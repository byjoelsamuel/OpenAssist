"""Slot value parsers.

A slot type turns a captured string into a typed Python value, or returns None
to reject the match. Rejecting is how the matcher discriminates between
patterns that look alike: "set a timer for five minutes" parses as a duration,
"set a timer for the oven" does not, so the latter never reaches the timer
handler with nonsense in it.
"""

from __future__ import annotations

import re
from collections.abc import Callable, Iterable
from typing import Any

__all__ = [
    "SLOT_PATTERNS",
    "SLOT_TYPES",
    "parse_duration",
    "parse_number",
    "parse_onoff",
    "parse_percent",
]

_NUMBER_WORDS: dict[str, int] = {
    "zero": 0, "one": 1, "two": 2, "three": 3, "four": 4, "five": 5,
    "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10,
    "eleven": 11, "twelve": 12, "thirteen": 13, "fourteen": 14, "fifteen": 15,
    "sixteen": 16, "seventeen": 17, "eighteen": 18, "nineteen": 19, "twenty": 20,
    "thirty": 30, "forty": 40, "fifty": 50, "sixty": 60, "seventy": 70,
    "eighty": 80, "ninety": 90, "hundred": 100,
    "a": 1, "an": 1, "half": 0,
}

_UNIT_SECONDS: dict[str, int] = {
    "second": 1, "seconds": 1, "sec": 1, "secs": 1,
    "minute": 60, "minutes": 60, "min": 60, "mins": 60,
    "hour": 3600, "hours": 3600, "hr": 3600, "hrs": 3600,
    "day": 86400, "days": 86400,
}

_ON_WORDS = {"on", "up", "open", "start", "enable", "activate", "unlock"}
_OFF_WORDS = {"off", "down", "close", "stop", "disable", "deactivate", "lock"}


def parse_number(text: str) -> int | None:
    """Parse '7', 'seven', or 'twenty five' into an int."""
    text = text.strip().lower()
    if not text:
        return None
    if text.isdigit():
        return int(text)

    words = re.split(r"[\s-]+", text)
    if not all(w in _NUMBER_WORDS for w in words):
        return None

    # Handles "twenty five" (25) and "one hundred" (100).
    total = 0
    current = 0
    for word in words:
        value = _NUMBER_WORDS[word]
        if value == 100:
            current = max(current, 1) * 100
        else:
            current += value
    total += current
    return total


def parse_duration(text: str) -> int | None:
    """Parse 'five minutes', '90 seconds', '1 hour 30 minutes' into seconds."""
    text = text.strip().lower()
    if not text:
        return None

    # "half an hour" / "an hour and a half" are common enough to special-case.
    if re.fullmatch(r"(a |an )?half (an? )?hour", text):
        return 1800
    if re.fullmatch(r"(an? )?hour and a half", text):
        return 5400

    total = 0
    found = False
    pattern = re.compile(
        r"([0-9]+|[a-z]+(?:[\s-][a-z]+)?)\s*(" + "|".join(_UNIT_SECONDS) + r")\b"
    )
    for amount_text, unit in pattern.findall(text):
        amount = parse_number(amount_text)
        if amount is None:
            continue
        total += amount * _UNIT_SECONDS[unit]
        found = True

    if not found or total <= 0:
        return None
    return total


def parse_onoff(text: str) -> str | None:
    """Normalise an on/off word to 'on' or 'off'."""
    word = text.strip().lower()
    if word in _ON_WORDS:
        return "on"
    if word in _OFF_WORDS:
        return "off"
    return None


def parse_percent(text: str) -> int | None:
    """Parse '40', '40 percent', or 'forty percent' into 0-100."""
    cleaned = re.sub(r"\s*(percent|%)\s*", "", text.strip().lower())
    value = parse_number(cleaned)
    if value is None or not 0 <= value <= 100:
        return None
    return value


def parse_text(text: str) -> str | None:
    """Accept any non-empty free text."""
    cleaned = text.strip()
    return cleaned or None


SLOT_TYPES: dict[str, Callable[[str], Any]] = {
    "number": parse_number,
    "duration": parse_duration,
    "onoff": parse_onoff,
    "percent": parse_percent,
    "text": parse_text,
}

# --- Regex fragments per slot type -------------------------------------------
#
# A slot captured as a bare ".+?" makes the regex engine pick the shortest
# possible value, which the parser then rejects, and the whole pattern fails
# without the engine ever trying a longer split. Constraining each type in the
# regex itself means the capture is already plausible before the parser sees it.
# The parser still validates and converts; this only narrows what is offered.

def _alternation(words: Iterable[str]) -> str:
    """Longest first, so 'twenty' cannot shadow 'twentyfive'."""
    ordered = sorted({w for w in words}, key=len, reverse=True)
    return "|".join(re.escape(w) for w in ordered)


_NUMBER_WORD_RE = _alternation(_NUMBER_WORDS)
# Allows "twenty five" and "twenty-five" as one value.
_NUMBER_RE = rf"(?:\d+|(?:{_NUMBER_WORD_RE})(?:[\s-](?:{_NUMBER_WORD_RE}))?)"
_UNIT_RE = _alternation(_UNIT_SECONDS)

SLOT_PATTERNS: dict[str, str] = {
    "number": _NUMBER_RE,
    "percent": rf"{_NUMBER_RE}(?:\s*(?:percent|%))?",
    "onoff": _alternation(_ON_WORDS | _OFF_WORDS),
    "duration": (
        rf"(?:(?:{_NUMBER_RE}\s*(?:{_UNIT_RE})\b[\s,]*)+"
        rf"|(?:an?\s+)?half\s+(?:an?\s+)?hour"
        rf"|(?:an?\s+)?hour\s+and\s+a\s+half)"
    ),
    "text": r".+?",
}
