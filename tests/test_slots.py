"""Slot parsing. These run in milliseconds and need no hardware."""

import pytest

from openassist.nlu.slots import parse_duration, parse_number, parse_onoff, parse_percent


@pytest.mark.parametrize(
    "text,expected",
    [
        ("7", 7),
        ("seven", 7),
        ("twenty", 20),
        ("twenty five", 25),
        ("one hundred", 100),
        ("a", 1),
    ],
)
def test_parse_number(text, expected):
    assert parse_number(text) == expected


@pytest.mark.parametrize("text", ["", "banana", "the kitchen light"])
def test_parse_number_rejects_non_numbers(text):
    assert parse_number(text) is None


@pytest.mark.parametrize(
    "text,seconds",
    [
        ("five minutes", 300),
        ("90 seconds", 90),
        ("1 hour", 3600),
        ("2 hours", 7200),
        ("half an hour", 1800),
        ("an hour and a half", 5400),
        ("1 hour 30 minutes", 5400),
        ("ten mins", 600),
    ],
)
def test_parse_duration(text, seconds):
    assert parse_duration(text) == seconds


@pytest.mark.parametrize("text", ["the oven", "", "minutes", "zero minutes"])
def test_parse_duration_rejects_non_durations(text):
    """A rejected duration is what stops 'timer for the oven' reaching the skill."""
    assert parse_duration(text) is None


@pytest.mark.parametrize(
    "text,expected",
    [("on", "on"), ("off", "off"), ("up", "on"), ("down", "off"), ("lock", "off")],
)
def test_parse_onoff(text, expected):
    assert parse_onoff(text) == expected


def test_parse_onoff_rejects_other_words():
    assert parse_onoff("sideways") is None


@pytest.mark.parametrize(
    "text,expected",
    [("40", 40), ("40 percent", 40), ("forty percent", 40), ("100%", 100), ("0", 0)],
)
def test_parse_percent(text, expected):
    assert parse_percent(text) == expected


@pytest.mark.parametrize("text", ["200", "-5", "loud"])
def test_parse_percent_rejects_out_of_range(text):
    assert parse_percent(text) is None
