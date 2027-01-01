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
        # Built from integers rather than strftime's %-I, which is a glibc
        # extension that raises ValueError on Windows.
        hour = now.hour % 12 or 12
        meridiem = "A M" if now.hour < 12 else "P M"
        return Response(
            speech=f"It's {hour}:{now.minute:02d} {meridiem}.",
            display=f"{now.hour:02d}:{now.minute:02d}",
        )

    @intent_handler("time.date")
    def _date(self, intent: Intent, context: SkillContext) -> Response:
        now = datetime.now()
        return Response(
            speech=f"It's {now.strftime('%A, %B')} {now.day}.",
            display=f"{now.strftime('%A')}, {now.day:02d} {now.strftime('%B %Y')}",
        )
