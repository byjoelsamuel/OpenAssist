"""Skill registry routing, and the skills that need no network."""

import pytest

from openassist.config import Config
from openassist.nlu.base import Intent
from openassist.skills.base import (
    BaseSkill,
    Response,
    SkillContext,
    SkillRegistry,
    intent_handler,
)
from openassist.skills.builtin.time_date import TimeDateSkill
from openassist.skills.builtin.timers import TimerSkill, humanise


class DemoSkill(BaseSkill):
    name = "demo"

    def intents(self):
        return {"demo.greet": ["say hello"]}

    @intent_handler("demo.greet")
    def _greet(self, intent, context):
        return Response(speech="Hello.")


def test_registry_routes_an_intent_to_its_skill():
    registry = SkillRegistry()
    registry.register(DemoSkill())
    assert registry.skill_for("demo.greet").name == "demo"


def test_registry_rejects_a_duplicate_skill_name():
    registry = SkillRegistry()
    registry.register(DemoSkill())
    with pytest.raises(ValueError, match="already registered"):
        registry.register(DemoSkill())


def test_registry_rejects_two_skills_claiming_one_intent():
    """Silent intent shadowing would be very hard to debug, so it is fatal."""

    class Clashing(DemoSkill):
        name = "clashing"

    registry = SkillRegistry()
    registry.register(DemoSkill())
    with pytest.raises(ValueError, match="claimed by both"):
        registry.register(Clashing())


def test_unavailable_skill_explains_itself_rather_than_crashing():
    class NotSetUp(BaseSkill):
        name = "notsetup"
        available = False
        unavailable_reason = "Add a host to config.yaml."

        def intents(self):
            return {"notsetup.do": ["do the thing"]}

    skill = NotSetUp()
    response = skill.handle(Intent(name="notsetup.do"), SkillContext())
    assert response.success is False
    assert "config.yaml" in response.speech


def test_response_display_defaults_to_speech():
    assert Response(speech="Hello.").display == "Hello."


def test_time_skill_answers_without_any_network():
    skill = TimeDateSkill()
    response = skill.handle(Intent(name="time.now"), SkillContext())
    assert response.success is True
    assert ":" in response.display


@pytest.mark.parametrize(
    "seconds,expected",
    [
        (60, "1 minute"),
        (300, "5 minutes"),
        (3600, "1 hour"),
        (5400, "1 hour and 30 minutes"),
        (45, "45 seconds"),
    ],
)
def test_humanise_durations(seconds, expected):
    assert humanise(seconds) == expected


def test_timer_set_list_and_cancel():
    skill = TimerSkill()
    try:
        set_response = skill.handle(
            Intent(name="timer.set", slots={"duration": 600}), SkillContext()
        )
        assert set_response.success is True
        assert "10 minutes" in set_response.speech

        listed = skill.handle(Intent(name="timer.list"), SkillContext())
        assert "left" in listed.speech

        cancelled = skill.handle(Intent(name="timer.cancel"), SkillContext())
        assert "cancelled" in cancelled.speech.lower()

        empty = skill.handle(Intent(name="timer.list"), SkillContext())
        assert "no timers" in empty.speech
    finally:
        skill.shutdown()


def test_builtin_skills_load_with_default_config():
    from openassist.skills.loader import load_skills

    registry = load_skills(Config(), include_entry_points=False)
    assert "time_date" in registry.skills
    assert "timers" in registry.skills
    try:
        for skill in registry.skills.values():
            shutdown = getattr(skill, "shutdown", None)
            if callable(shutdown):
                shutdown()
    finally:
        pass


def test_every_builtin_pattern_compiles():
    """Guards against a typo in a pattern shipping as a runtime crash."""
    from openassist.nlu.rules import RuleMatcher
    from openassist.skills.loader import load_skills

    registry = load_skills(Config(), include_entry_points=False)
    matcher = RuleMatcher()
    try:
        for intent_name, templates in registry.templates().items():
            matcher.add(intent_name, templates)
        assert len(matcher.patterns) > 20
    finally:
        for skill in registry.skills.values():
            shutdown = getattr(skill, "shutdown", None)
            if callable(shutdown):
                shutdown()
