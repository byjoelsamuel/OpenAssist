"""Self-description: what this assistant can do and what it heard.

Google Assistant answers "what can you do" with a marketing page. This answers
it from the live registry, so it can never drift from what is actually loaded.
"""

from __future__ import annotations

from openassist.nlu.base import Intent
from openassist.skills.base import BaseSkill, Response, SkillContext, intent_handler

__all__ = ["HelpSkill"]


class HelpSkill(BaseSkill):
    name = "help"

    def __init__(self, registry: object | None = None) -> None:
        self._registry = registry

    def intents(self) -> dict[str, list[str]]:
        return {
            "help.capabilities": [
                "what can you do",
                "help",
                "what do you understand",
                "list (your) skills",
                "what are your skills",
            ],
            "help.privacy": [
                "do you record me",
                "are you listening",
                "where does my data go",
                "do you send anything to the cloud",
            ],
        }

    @intent_handler("help.capabilities")
    def _capabilities(self, intent: Intent, context: SkillContext) -> Response:
        names: list[str] = []
        if self._registry is not None and hasattr(self._registry, "skills"):
            names = sorted(self._registry.skills.keys())  # type: ignore[attr-defined]

        if not names:
            return Response(speech="No skills are loaded.")

        spoken = ", ".join(n.replace("_", " ") for n in names)
        return Response(
            speech=(
                f"I can help with {spoken}. "
                "Ask me what devices you have, or what timers are running."
            ),
            display="Loaded skills:\n" + "\n".join(f"  {n}" for n in names),
        )

    @intent_handler("help.privacy")
    def _privacy(self, intent: Intent, context: SkillContext) -> Response:
        return Response(
            speech=(
                "No. I listen for the wake word on this device and discard everything else. "
                "Nothing is recorded, and I have no connection to any cloud service."
            ),
            display=(
                "Audio is held in a memory ring buffer and overwritten continuously.\n"
                "Outbound network connections are blocked at the socket layer.\n"
                "See privacy.py and tests/test_privacy.py."
            ),
        )
