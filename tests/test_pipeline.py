"""The assembled assistant, text path only — no audio hardware needed."""

import pytest

from openassist.config import Config
from openassist.nlu.base import Intent
from openassist.pipeline import Assistant
from openassist.skills.base import SkillContext
from openassist.skills.builtin.easter_eggs import EasterEggSkill


@pytest.fixture
def assistant():
    # The guard is installed process-wide, so leave it off inside tests that
    # run alongside the fake servers in test_integrations.
    config = Config(skills={"smarthome": {"enabled": False}, "music": {"enabled": False}})
    config.privacy.enforce_egress_guard = False
    a = Assistant(config)
    yield a
    a.shutdown()


def test_clock_question(assistant):
    response = assistant.handle_text("what time is it")
    assert response.success is True


def test_timer_request(assistant):
    response = assistant.handle_text("set a timer for 2 minutes")
    assert response.success is True
    assert "2 minutes" in response.speech


def test_unknown_request_is_handled_gracefully(assistant):
    response = assistant.handle_text("translate this into Welsh")
    assert response.success is False
    assert "didn't understand" in response.speech


def test_explain_shows_the_matching_pattern(assistant):
    lines = assistant.explain("set a timer for 5 minutes")
    assert any("timer.set" in line for line in lines)


def test_a_crashing_skill_does_not_take_down_the_assistant(assistant):
    """One bad skill must degrade to a message, not an unhandled traceback."""

    from openassist.skills.base import BaseSkill, intent_handler

    class Exploding(BaseSkill):
        name = "exploding"

        def intents(self):
            return {"boom.now": ["make it explode"]}

        @intent_handler("boom.now")
        def _boom(self, intent, context):
            raise RuntimeError("deliberate failure")

    assistant.registry.register(Exploding())
    assistant.matcher.add("boom.now", ["make it explode"])

    response = assistant.handle_text("make it explode")
    assert response.success is False
    assert "went wrong" in response.speech


def test_easter_egg_is_deterministic_with_a_seed():
    """Seeded so the test is stable; unseeded use stays random."""
    intent = Intent(name="fun.meaning_of_life")
    first = EasterEggSkill(seed=0).handle(intent, SkillContext())
    again = EasterEggSkill(seed=0).handle(intent, SkillContext())
    assert first.speech == again.speech


def test_easter_egg_varies_across_seeds():
    intent = Intent(name="fun.meaning_of_life")
    quotes = {
        EasterEggSkill(seed=s).handle(intent, SkillContext()).speech for s in range(12)
    }
    assert len(quotes) > 1


def test_easter_egg_attributes_every_quote():
    """A quote without a source would be the thing to get wrong here."""
    from openassist.skills.builtin.easter_eggs import _MEANING_OF_LIFE

    assert len(_MEANING_OF_LIFE) >= 8
    for line, source in _MEANING_OF_LIFE:
        assert line.strip()
        assert source.strip()


def test_meaning_of_life_routes_to_the_easter_egg(assistant):
    response = assistant.handle_text("what is the meaning of life")
    assert response.success is True
    assert response.data.get("source")


def test_misheard_meaning_of_life_still_routes(assistant):
    """Whisper reliably mishears this phrase, so the variant is a pattern."""
    response = assistant.handle_text("what is the making of life")
    assert response.success is True
