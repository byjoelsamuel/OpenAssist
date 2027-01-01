"""Intent types shared by the matcher and the skill layer."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

__all__ = ["Intent", "IntentMatch", "NoMatch"]


@dataclass(frozen=True)
class Intent:
    """A resolved user request.

    `name` is a dotted identifier such as ``smarthome.set_state``. `slots` holds
    the extracted values. `text` is the original transcript, kept so a skill can
    fall back to raw wording and so the user can see what was heard.
    """

    name: str
    slots: dict[str, Any] = field(default_factory=dict)
    text: str = ""
    confidence: float = 1.0

    def slot(self, key: str, default: Any = None) -> Any:
        return self.slots.get(key, default)

    def require(self, key: str) -> Any:
        """Fetch a slot that the handler cannot work without."""
        if key not in self.slots:
            raise KeyError(f"Intent {self.name} is missing required slot '{key}'")
        return self.slots[key]


@dataclass(frozen=True)
class IntentMatch:
    """A candidate match with the score used to rank it."""

    intent: Intent
    score: float
    pattern: str = ""


class NoMatch(Exception):
    """Raised when no pattern matches an utterance."""
