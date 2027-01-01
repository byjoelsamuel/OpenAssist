"""Speech-to-text, driven by synthesised speech.

Runs only when faster-whisper is installed and a model has already been
downloaded, so CI and a fresh checkout skip it rather than pulling ~75 MB.

This is the test that caught the adapter handing faster-whisper a Python list
of floats. Anything that is not a numpy array is treated as a file path and
sent to the audio decoder, so the real failure surfaced as an unrelated error
about a decoder keyword argument.
"""

from __future__ import annotations

import shutil
import subprocess
import wave
from pathlib import Path

import pytest

pytest.importorskip("faster_whisper")
np = pytest.importorskip("numpy")

from openassist.config import Config  # noqa: E402
from openassist.pipeline import Assistant  # noqa: E402
from openassist.stt.base import SttError, create_stt  # noqa: E402

ESPEAK = shutil.which("espeak-ng") or shutil.which("espeak")
MODEL_DIR = Path("models/stt")

pytestmark = [
    pytest.mark.skipif(ESPEAK is None, reason="espeak-ng is not installed"),
    pytest.mark.skipif(
        not MODEL_DIR.is_dir() or not any(MODEL_DIR.iterdir()),
        reason="no speech-to-text model downloaded; run 'openassist models download'",
    ),
]


def synthesise(text: str, path: Path) -> bytes:
    subprocess.run(
        [ESPEAK, "-v", "en-us", "-s", "145", "-w", str(path), text],
        check=True,
        capture_output=True,
        timeout=60,
    )
    with wave.open(str(path), "rb") as handle:
        raw = handle.readframes(handle.getnframes())
        rate, channels = handle.getframerate(), handle.getnchannels()

    samples = np.frombuffer(raw, dtype=np.int16).astype(np.float32)
    if channels == 2:
        samples = samples.reshape(-1, 2).mean(axis=1)
    if rate != 16000:
        count = int(len(samples) * 16000 / rate)
        samples = np.interp(
            np.linspace(0, len(samples) - 1, count), np.arange(len(samples)), samples
        )
    return samples.astype(np.int16).tobytes()


@pytest.fixture(scope="module")
def stt():
    try:
        return create_stt("faster-whisper", model="tiny.en", model_dir=str(MODEL_DIR))
    except SttError as exc:
        pytest.skip(f"model not loadable offline: {exc}")


@pytest.fixture
def assistant():
    config = Config()
    config.privacy.enforce_egress_guard = False
    built = Assistant(config)
    yield built
    built.shutdown()


def test_silence_transcribes_to_nothing(stt):
    assert stt.transcribe(b"\x00\x00" * 16000).strip() in ("", ".")


def test_empty_audio_is_not_an_error(stt):
    assert stt.transcribe(b"") == ""


@pytest.mark.parametrize(
    "spoken,expected_intent",
    [
        ("what time is it", "time.now"),
        ("what day is it", "time.date"),
        ("set a timer for five minutes", "timer.set"),
        ("turn off the kitchen light", "smarthome.set_state"),
        ("lock the front door", "smarthome.lock"),
        ("play some music by Miles Davis", "music.play_query"),
    ],
)
def test_spoken_request_reaches_the_right_intent(stt, assistant, tmp_path, spoken, expected_intent):
    """The whole chain: audio in, intent out. Transcription is checked through
    the matcher rather than by string equality, because a recogniser may
    legitimately return different punctuation or casing."""
    audio = synthesise(spoken, tmp_path / "utterance.wav")
    transcript = stt.transcribe(audio)
    assert transcript, "nothing was transcribed"

    matches = assistant.explain(transcript)
    assert matches, f"heard {transcript!r}, which matched no pattern"
    assert matches[0].startswith(expected_intent), f"heard {transcript!r} -> {matches[0]}"


def test_a_spoken_timer_sets_a_timer_with_the_right_duration(stt, assistant, tmp_path):
    audio = synthesise("set a timer for five minutes", tmp_path / "timer.wav")
    response = assistant.handle_text(stt.transcribe(audio))
    assert response.success is True
    assert response.data.get("duration_seconds") == 300


def test_transcription_survives_a_clipped_leading_word(stt, assistant, tmp_path):
    """Small models drop leading function words, so the bare phrase matches."""
    audio = synthesise("the meaning of life", tmp_path / "clipped.wav")
    response = assistant.handle_text(stt.transcribe(audio))
    assert response.success is True
    assert response.data.get("source")
