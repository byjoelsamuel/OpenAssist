"""Skill contract and registry.

A skill is a class that declares which intents it handles, the utterance
templates for each, and a method to run when one matches. Skills know nothing
about audio, speech recognition, or the event loop, so every skill is testable
with a plain function call.
"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any, Protocol, runtime_checkable

from openassist.nlu.base import Intent

__all__ = ["Skill", "SkillContext", "Response", "SkillRegistry", "intent_handler"]


@dataclass
class Response:
    """What the assistant says and does in reply.

    `speech` is spoken aloud. `display` is the text form, which differs when
    the spoken version would be awkward ("22 degrees" spoken, "22°C" shown).
    `success` is False when the skill could not carry the request out, which
    lets the pipeline pick a different error earcon.
    """

    speech: str
    display: str | None = None
    success: bool = True
    data: dict[str, Any] = field(default_factory=dict)

    def __post_init__(self) -> None:
        if self.display is None:
            self.display = self.speech

    @classmethod
    def error(cls, speech: str, **data: Any) -> Response:
        return cls(speech=speech, success=False, data=data)


@dataclass
class SkillContext:
    """Everything a skill is allowed to reach.

    Passing this explicitly, rather than letting skills import globals, keeps
    the privacy guarantee auditable: a skill can only touch what is handed to
    it, and `options` comes from the user's own config file.
    """

    options: dict[str, Any] = field(default_factory=dict)
    data_dir: str = "data"
    speak: Any = None  # Callable[[str], None], injected for skills that announce.


@runtime_checkable
class Skill(Protocol):
    """Structural contract every skill satisfies."""

    name: str

    def intents(self) -> dict[str, list[str]]:
        """Map intent name to the utterance templates that trigger it."""
        ...

    def handle(self, intent: Intent, context: SkillContext) -> Response:
        """Carry out a matched intent."""
        ...


def intent_handler(intent_name: str):
    """Mark a method as the handler for one intent.

    Used by `BaseSkill.handle` to dispatch without a long if/elif chain.
    """

    def decorator(func):  # type: ignore[no-untyped-def]
        func._handles_intent = intent_name
        return func

    return decorator


class BaseSkill:
    """Convenience base that dispatches intents to decorated methods."""

    name: str = "unnamed"
    available: bool = True
    unavailable_reason: str = ""

    def intents(self) -> dict[str, list[str]]:  # pragma: no cover - overridden
        return {}

    def _handler_for(self, intent_name: str):  # type: ignore[no-untyped-def]
        for attr in dir(self):
            if attr.startswith("__"):
                continue
            member = getattr(self, attr)
            if callable(member) and getattr(member, "_handles_intent", None) == intent_name:
                return member
        return None

    def handle(self, intent: Intent, context: SkillContext) -> Response:
        if not self.available:
            return Response.error(
                self.unavailable_reason or f"The {self.name} skill is not set up yet."
            )
        handler = self._handler_for(intent.name)
        if handler is None:
            return Response.error(f"The {self.name} skill cannot handle {intent.name}.")
        return handler(intent, context)


class SkillRegistry:
    """Holds loaded skills and routes intents to them."""

    def __init__(self) -> None:
        self._skills: dict[str, Skill] = {}
        self._routes: dict[str, str] = {}  # intent name -> skill name

    def register(self, skill: Skill) -> None:
        if skill.name in self._skills:
            raise ValueError(f"A skill named '{skill.name}' is already registered")
        self._skills[skill.name] = skill
        for intent_name in skill.intents():
            if intent_name in self._routes:
                raise ValueError(
                    f"Intent '{intent_name}' is claimed by both "
                    f"'{self._routes[intent_name]}' and '{skill.name}'"
                )
            self._routes[intent_name] = skill.name

    @property
    def skills(self) -> dict[str, Skill]:
        return dict(self._skills)

    def templates(self) -> dict[str, list[str]]:
        """Every intent and its templates, for loading into the matcher."""
        merged: dict[str, list[str]] = {}
        for skill in self._skills.values():
            merged.update(skill.intents())
        return merged

    def skill_for(self, intent_name: str) -> Skill | None:
        skill_name = self._routes.get(intent_name)
        return self._skills.get(skill_name) if skill_name else None
