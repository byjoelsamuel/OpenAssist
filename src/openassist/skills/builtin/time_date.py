"""Clock and calendar answers. Works with no network and no configuration."""

from __future__ import annotations

from datetime import datetime

from openassist.nlu.base import Intent
from openassist.skills.base import BaseSkill, Response, SkillContext, intent_handler

__all__ = ["TimeDateSkill"]


class TimeDateSkill(BaseSkill):
    name = "time_date"

    def intents(self) -> dict[str, list[str]]:
        return {
            "time.now": [
                "what time is it",
                "what is the time",
                "whats the time",
                "tell me the time",
                "do you have the time",
            ],
            "time.date": [
                "what is (the) date",
                "whats the date",
                "what day is it",
                "what is today",
                "what day of the week is it",
            ],
        }

    @intent_handler("time.now")
    def _now(self, intent: Intent, context: SkillContext) -> Response:
        now = datetime.now()
        # Spoken form avoids "oh" ambiguity: "nine oh five" reads badly.
        spoken = now.strftime("%-I:%M %p").lower().replace("am", "A M").replace("pm", "P M")
        return Response(speech=f"It's {spoken}.", display=now.strftime("%H:%M"))

    @intent_handler("time.date")
    def _date(self, intent: Intent, context: SkillContext) -> Response:
        now = datetime.now()
        return Response(
            speech=f"It's {now.strftime('%A, %B %-d')}.",
            display=now.strftime("%A, %d %B %Y"),
        )
