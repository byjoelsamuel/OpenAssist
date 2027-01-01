"""Easter eggs.

Google Assistant and Siri both answer the big unanswerable questions with a
joke, and people genuinely enjoy finding them. This is that, kept small and
honest about being a joke.

Quotes are short, widely circulated lines used for humorous reference and
attributed to their source. No lyrics, scripts, or extended dialogue.
"""

from __future__ import annotations

import random

from openassist.nlu.base import Intent
from openassist.skills.base import BaseSkill, Response, SkillContext, intent_handler

__all__ = ["EasterEggSkill"]

# (line, who said it). Kept to one short line each.
_MEANING_OF_LIFE: list[tuple[str, str]] = [
    ("It's not who I am underneath, but what I do that defines me.", "Batman"),
    ("Why do we fall? So we can learn to pick ourselves up.", "Batman Begins"),
    ("You either die a hero, or you live long enough to see yourself become the villain.",
     "The Dark Knight"),
    ("It's not about money. It's about sending a message.", "The Dark Knight"),
    ("A hero can be anyone.", "The Dark Knight Rises"),
    ("Ogres are like onions. Onions have layers. Ogres have layers.", "Shrek"),
    ("Better out than in, I always say.", "Shrek"),
    ("This is the part where you run away.", "Shrek"),
    ("Some of you may die, but that is a sacrifice I am willing to make.",
     "Lord Farquaad, Shrek"),
    ("What are you doing in my swamp?", "Shrek"),
]


class EasterEggSkill(BaseSkill):
    name = "easter_eggs"

    def __init__(self, seed: int | None = None) -> None:
        # An injectable seed keeps the test deterministic without freezing the
        # behaviour users actually get.
        self._random = random.Random(seed)

    def intents(self) -> dict[str, list[str]]:
        return {
            "fun.meaning_of_life": [
                "what is the meaning of life",
                "whats the meaning of life",
                "what is the making of life",
                "whats the making of life",
                "what is the point of life",
                "why are we here",
                "what is my purpose",
                "tell me the meaning of life",
                # Speech recognisers routinely clip the leading "what's" from
                # this phrase, so the bare form has to match as well.
                "the meaning of life",
                "meaning of life",
            ],
        }

    @intent_handler("fun.meaning_of_life")
    def _meaning_of_life(self, intent: Intent, context: SkillContext) -> Response:
        line, source = self._random.choice(_MEANING_OF_LIFE)
        return Response(
            speech=f"{line} That's {source}, but I think it holds up.",
            display=f'"{line}"\n  — {source}',
            data={"source": source},
        )
