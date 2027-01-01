"""Pattern matching and specificity ranking."""

import pytest

from openassist.nlu.base import NoMatch
from openassist.nlu.rules import Pattern, RuleMatcher, normalise


def test_normalise_strips_punctuation_and_filler():
    assert normalise("Turn off the lights, please!") == "turn off the lights"
    assert normalise("Um, what time is it?") == "what time is it"


def test_literal_pattern_matches():
    matcher = RuleMatcher()
    matcher.add("time.now", ["what time is it"])
    assert matcher.match("What time is it?").intent.name == "time.now"


def test_optional_words_are_optional():
    matcher = RuleMatcher()
    matcher.add("music.pause", ["pause (the) music"])
    assert matcher.match("pause the music").intent.name == "music.pause"
    assert matcher.match("pause music").intent.name == "music.pause"


def test_slots_are_extracted_and_typed():
    matcher = RuleMatcher()
    matcher.add("smarthome.set_state", ["turn {state:onoff} the {device:text}"])
    intent = matcher.match("turn off the kitchen light").intent
    assert intent.slots == {"state": "off", "device": "kitchen light"}


def test_duration_slot_rejects_a_non_duration():
    """The rejection is the point: a bad value must not reach the handler."""
    matcher = RuleMatcher()
    matcher.add("timer.set", ["set a timer for {duration:duration}"])
    assert matcher.match("set a timer for five minutes").intent.slots["duration"] == 300
    with pytest.raises(NoMatch):
        matcher.match("set a timer for the oven")


def test_more_specific_pattern_wins():
    matcher = RuleMatcher()
    matcher.add("music.play_query", ["play {query:text}"])
    matcher.add("music.play_artist", ["play some music by {artist:text}"])
    # The longer literal prefix should beat the bare wildcard.
    assert matcher.match("play some music by Bowie").intent.name == "music.play_artist"


def test_no_match_raises():
    matcher = RuleMatcher()
    matcher.add("time.now", ["what time is it"])
    with pytest.raises(NoMatch):
        matcher.match("what is the airspeed velocity of an unladen swallow")


def test_empty_utterance_raises():
    matcher = RuleMatcher()
    matcher.add("time.now", ["what time is it"])
    with pytest.raises(NoMatch):
        matcher.match("   ")


def test_unknown_slot_type_is_rejected_at_compile_time():
    """A typo in a pattern should fail loudly when the skill loads, not at runtime."""
    with pytest.raises(ValueError, match="unknown slot type"):
        Pattern.compile("set it to {x:colour}", "broken.intent")


def test_explain_lists_matching_patterns():
    matcher = RuleMatcher()
    matcher.add("smarthome.set_state", ["turn {state:onoff} the {device:text}"])
    lines = matcher.explain("turn off the lamp")
    assert len(lines) == 1
    assert "smarthome.set_state" in lines[0]


# --- Regressions -------------------------------------------------------------


@pytest.mark.parametrize(
    "spoken",
    ["What's the time?", "What's playing?", "Who's this?", "What's the date?"],
)
def test_contractions_survive_normalisation(spoken):
    """Apostrophes were replaced with a space, splitting every contraction in
    two so it matched no template. Speech recognisers emit apostrophes, so
    this broke the entire voice path by default."""
    assert "'" not in normalise(spoken)
    assert " s " not in f" {normalise(spoken)} "


def test_contraction_matches_a_contracted_template():
    matcher = RuleMatcher()
    matcher.add("time.now", ["whats the time"])
    assert matcher.match("What's the time?").intent.name == "time.now"


@pytest.mark.parametrize(
    "template,utterance",
    [
        # A trailing optional group must be genuinely optional.
        ("what is (this|playing)", "what is"),
        ("what is (this|playing)", "what is this"),
        ("what is (this|playing)", "what is playing"),
        # An absent middle group must not leave a required space behind.
        ("pause (the) music", "pause music"),
        ("pause (the) music", "pause the music"),
        # Several optional groups in a row, in every combination.
        ("make (me) (a) coffee", "make coffee"),
        ("make (me) (a) coffee", "make me coffee"),
        ("make (me) (a) coffee", "make a coffee"),
        ("make (me) (a) coffee", "make me a coffee"),
        # An optional group between a slot and another slot.
        ("turn {state:onoff} (the) {device:text}", "turn off the kitchen light"),
        ("turn {state:onoff} (the) {device:text}", "turn off kitchen light"),
    ],
)
def test_optional_groups_in_every_position(template, utterance):
    assert Pattern.compile(template, "x").match(utterance) is not None
