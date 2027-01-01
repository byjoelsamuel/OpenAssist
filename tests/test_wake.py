"""Wake word detection, driven by synthesised speech.

This container has no microphone, and CI runners do not either, so the wake
word is exercised by generating speech with espeak-ng and feeding it through
the real engine. That is weaker than a human saying it into a real microphone,
but it catches what actually broke here: three separate mismatches with
openWakeWord's API, and a model-filename convention that made every phrase
look unavailable.

Skipped when espeak-ng or openwakeword is not installed.
"""

from __future__ import annotations

import shutil
import subprocess
import wave
from pathlib import Path

import pytest

openwakeword = pytest.importorskip("openwakeword")
np = pytest.importorskip("numpy")

from openassist.wake import WakeError, create_wake  # noqa: E402
from openassist.wake.openwakeword_engine import OpenWakeWordEngine  # noqa: E402

ESPEAK = shutil.which("espeak-ng") or shutil.which("espeak")
needs_espeak = pytest.mark.skipif(ESPEAK is None, reason="espeak-ng is not installed")

# 80 ms at 16 kHz, the chunk openWakeWord scores.
FRAME_BYTES = 1280 * 2


def synthesise(text: str, path: Path, speed: int = 160) -> Path:
    subprocess.run(
        [ESPEAK, "-v", "en-us", "-s", str(speed), "-w", str(path), text],
        check=True,
        capture_output=True,
        timeout=60,
    )
    return path


def as_16k_pcm(path: Path) -> bytes:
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


def feed(engine, pcm: bytes) -> bool:
    """Run audio through the engine frame by frame. True if it woke.

    Leading and trailing silence matter: the model scores against an internal
    feature buffer, and a phrase that ends at the very end of the audio never
    gets enough frames to finish scoring. Getting this wrong made a working
    detector look broken.
    """
    padded = b"\x00\x00" * 16000 + pcm + b"\x00\x00" * 12000
    engine.reset()
    for offset in range(0, len(padded) - FRAME_BYTES, FRAME_BYTES):
        if engine.detect(padded[offset : offset + FRAME_BYTES]):
            return True
    return False


@pytest.fixture(scope="module")
def engine():
    return OpenWakeWordEngine(phrase="hey jarvis", threshold=0.5)


@needs_espeak
def test_the_wake_phrase_wakes_it(engine, tmp_path):
    pcm = as_16k_pcm(synthesise("hey jarvis", tmp_path / "wake.wav"))
    assert feed(engine, pcm) is True


@needs_espeak
@pytest.mark.parametrize("speed", [110, 130, 160])
def test_it_wakes_across_speaking_rates(engine, tmp_path, speed):
    pcm = as_16k_pcm(synthesise("hey jarvis", tmp_path / f"wake_{speed}.wav", speed=speed))
    assert feed(engine, pcm) is True


@needs_espeak
@pytest.mark.parametrize(
    "phrase",
    [
        "the weather in Berlin tomorrow afternoon",
        "set a timer for five minutes",
        "turn off the kitchen light",
    ],
)
def test_ordinary_speech_does_not_wake_it(engine, tmp_path, phrase):
    """False wakes are the failure users actually notice, and the reason a
    wake word must not fall back to every model it can find."""
    pcm = as_16k_pcm(synthesise(phrase, tmp_path / "other.wav"))
    assert feed(engine, pcm) is False


def test_a_phrase_with_no_model_is_an_error_not_a_silent_fallback():
    """Loading every bundled model instead would wake the assistant on
    "alexa" and "hey mycroft" while never answering to the configured phrase."""
    with pytest.raises(WakeError, match="No wake word model"):
        create_wake("openwakeword", phrase="open sesame banana")


def test_the_error_names_phrases_that_actually_exist():
    with pytest.raises(WakeError) as caught:
        create_wake("openwakeword", phrase="definitely not a shipped phrase")
    message = str(caught.value)
    assert "hey jarvis" in message
    # Support models are not wake words and must never be offered as one.
    for support in ("embedding_model", "melspectrogram", "silero_vad"):
        assert support not in message


def test_available_phrases_excludes_support_models():
    phrases = OpenWakeWordEngine.available_phrases()
    assert "hey jarvis" in phrases
    assert not {"embedding model", "melspectrogram", "silero vad"} & set(phrases)


def test_versioned_model_filenames_are_matched():
    """The bundled models are named hey_jarvis_v0.1.onnx, so matching the bare
    slug found nothing and every phrase looked unavailable."""
    assert OpenWakeWordEngine._phrase_of("hey_jarvis_v0.1") == "hey_jarvis"
    assert OpenWakeWordEngine._phrase_of("alexa_v0.1") == "alexa"
    assert OpenWakeWordEngine._phrase_of("custom_model") == "custom_model"


def test_always_on_engine_needs_no_model():
    always = create_wake("none")
    assert always.detect(b"\x00\x00") is True
