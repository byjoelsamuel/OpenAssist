"""Deterministic pattern matcher.

A pattern is a template string with typed placeholders::

    "turn {state:onoff} the {device:text}"
    "set a timer for {duration:duration}"

Placeholders compile to named regex groups. Captured text is passed to the
slot parser for its type; if any parser rejects its value, the whole pattern
fails to match. Patterns are scored so the most specific one wins: a pattern
with more literal words and fewer wildcards beats a looser one.
"""

from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass

from openassist.nlu.base import Intent, IntentMatch, NoMatch
from openassist.nlu.slots import SLOT_PATTERNS, SLOT_TYPES

__all__ = ["Pattern", "RuleMatcher", "normalise"]

_PLACEHOLDER = re.compile(r"\{(?P<name>[a-z_][a-z0-9_]*)(?::(?P<type>[a-z_]+))?\}")

# Words dropped before matching. Speech recognisers insert these inconsistently,
# and requiring them makes patterns brittle.
_FILLER = {"please", "uh", "um", "er", "like", "just", "kindly"}


def normalise(text: str) -> str:
    """Lowercase, strip punctuation and filler, and collapse whitespace."""
    text = unicodedata.normalize("NFKD", text)
    text = text.lower()
    # Apostrophes are deleted rather than replaced with a space, so "what's"
    # becomes "whats" and matches the contracted templates. Replacing them
    # with a space splits every contraction in two and breaks the voice path,
    # because speech recognisers emit apostrophes.
    text = re.sub(r"['\u2019\u02bc`]", "", text)
    text = re.sub(r"[^\w\s%]", " ", text)
    words = [w for w in text.split() if w not in _FILLER]
    return " ".join(words)


@dataclass
class Pattern:
    """One utterance template bound to an intent name."""

    template: str
    intent_name: str
    regex: re.Pattern[str]
    slot_types: dict[str, str]
    specificity: float

    @classmethod
    def compile(cls, template: str, intent_name: str) -> Pattern:
        """Compile a template into an anchored regex with named slot groups.

        The template is tokenised so that placeholders, required words and
        optional words are each handled as a unit, and separators are inserted
        between them rather than being glued onto individual words. Getting
        this wrong produces patterns that match in testing and fail on the
        first real sentence, so it is worth the explicit pass.
        """
        slot_types: dict[str, str] = {}
        parts: list[str] = []
        literal_words = 0
        # True when the previous fragment already consumed a trailing separator,
        # so the next fragment must not add another.
        separator_supplied = True

        for token in cls._tokenise(template):
            placeholder = _PLACEHOLDER.fullmatch(token)

            if placeholder is not None:
                name = placeholder.group("name")
                slot_type = placeholder.group("type") or "text"
                if slot_type not in SLOT_TYPES:
                    raise ValueError(
                        f"Pattern '{template}' uses unknown slot type '{slot_type}'. "
                        f"Known types: {', '.join(sorted(SLOT_TYPES))}"
                    )
                slot_types[name] = slot_type
                if not separator_supplied:
                    parts.append(r"\s+")
                parts.append(f"(?P<{name}>{SLOT_PATTERNS[slot_type]})")
                separator_supplied = False
                continue

            if token.startswith("(") and token.endswith(")"):
                # Optional word or alternation: "(the)", "(this|playing)".
                alternatives = "|".join(
                    re.escape(word.strip()) for word in token[1:-1].split("|") if word.strip()
                )
                if not alternatives:
                    continue
                # The separator lives inside the optional group, as a
                # LEADING one, so the group can vanish without leaving a
                # required space behind. Emitting it outside makes a trailing
                # optional group unmatchable ("what is (this|playing)" could
                # not match "what is"); emitting it as a trailing one inside
                # breaks an absent middle group ("pause (the) music" could not
                # match "pause music"). The following token still emits its
                # own separator, which is what lets the group disappear.
                if separator_supplied:
                    # At the start, or straight after another optional group:
                    # nothing precedes it, so it carries a trailing separator.
                    parts.append(f"(?:(?:{alternatives})" + r"\s+)?")
                    separator_supplied = True
                else:
                    parts.append(r"(?:\s+(?:" + alternatives + r"))?")
                    separator_supplied = False
                continue

            literal_words += 1
            if not separator_supplied:
                parts.append(r"\s+")
            parts.append(re.escape(token))
            separator_supplied = False

        regex = re.compile(r"^\s*" + "".join(parts) + r"\s*$", re.IGNORECASE)

        # More literal words and fewer slots means a more specific pattern.
        specificity = literal_words - 0.5 * len(slot_types)

        return cls(template, intent_name, regex, slot_types, specificity)

    @staticmethod
    def _tokenise(template: str) -> list[str]:
        """Split a template, keeping {placeholders} and (groups) whole."""
        return [t for t in re.findall(r"\{[^}]*\}|\([^)]*\)|[^\s]+", template) if t]

    def match(self, text: str) -> IntentMatch | None:
        """Match `text`, parsing every slot. Returns None if anything rejects."""
        m = self.regex.match(text)
        if m is None:
            return None

        slots = {}
        for name, type_name in self.slot_types.items():
            raw = m.group(name)
            if raw is None:
                return None
            value = SLOT_TYPES[type_name](raw)
            if value is None:
                return None
            slots[name] = value

        return IntentMatch(
            intent=Intent(name=self.intent_name, slots=slots, text=text, confidence=1.0),
            score=self.specificity,
            pattern=self.template,
        )


class RuleMatcher:
    """Holds every registered pattern and resolves utterances against them."""

    def __init__(self) -> None:
        self._patterns: list[Pattern] = []

    def add(self, intent_name: str, templates: list[str]) -> None:
        for template in templates:
            self._patterns.append(Pattern.compile(template, intent_name))
        # Most specific first, so the first match is the best match.
        self._patterns.sort(key=lambda p: p.specificity, reverse=True)

    @property
    def patterns(self) -> list[Pattern]:
        return list(self._patterns)

    def match(self, text: str) -> IntentMatch:
        """Resolve `text` to the best-scoring intent, or raise `NoMatch`."""
        cleaned = normalise(text)
        if not cleaned:
            raise NoMatch("Empty utterance")

        for pattern in self._patterns:
            result = pattern.match(cleaned)
            if result is not None:
                return result

        raise NoMatch(f"Nothing understood from: {text!r}")

    def explain(self, text: str) -> list[str]:
        """Every pattern that matches, best first. For `openassist explain`."""
        cleaned = normalise(text)
        return [
            f"{p.intent_name}  <-  {p.template}"
            for p in self._patterns
            if p.match(cleaned) is not None
        ]
