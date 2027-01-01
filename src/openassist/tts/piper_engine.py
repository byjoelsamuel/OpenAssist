"""Piper adapter.

Piper produces natural speech on a CPU faster than real time, which is what
makes a local assistant feel responsive rather than sluggish. Voices are ONNX
files of roughly 20-60 MB.
"""

from __future__ import annotations

import io
import wave
from pathlib import Path

from openassist.tts.base import TtsError

__all__ = ["PiperEngine"]


class PiperEngine:
    name = "piper"

    def __init__(self, voice: str = "en_US-amy-medium", model_dir: str = "models/tts",
                 speed: float = 1.0, **_: object) -> None:
        try:
            from piper.voice import PiperVoice
        except ImportError as exc:  # pragma: no cover - optional install
            raise TtsError(
                "piper-tts is not installed. Run: pip install 'openassist[tts]'"
            ) from exc

        model_path = Path(model_dir) / f"{voice}.onnx"
        if not model_path.is_file():
            raise TtsError(
                f"Voice '{voice}' not found at {model_path}. "
                "Run 'openassist models download'."
            )

        try:
            self._voice = PiperVoice.load(str(model_path))
        except Exception as exc:  # pragma: no cover - model load failure
            raise TtsError(f"Could not load voice '{voice}': {exc}") from exc

        self.sample_rate = int(getattr(self._voice.config, "sample_rate", 22050))
        # Piper expresses speed as seconds per phoneme, so it is the reciprocal.
        self.length_scale = 1.0 / speed if speed > 0 else 1.0

    def synthesise(self, text: str) -> bytes:
        if not text.strip():
            return b""

        buffer = io.BytesIO()
        try:
            with wave.open(buffer, "wb") as wav:
                wav.setnchannels(1)
                wav.setsampwidth(2)
                wav.setframerate(self.sample_rate)
                self._voice.synthesize(text, wav, length_scale=self.length_scale)
        except TypeError:
            # Older piper-tts builds do not accept length_scale.
            buffer = io.BytesIO()
            with wave.open(buffer, "wb") as wav:
                wav.setnchannels(1)
                wav.setsampwidth(2)
                wav.setframerate(self.sample_rate)
                self._voice.synthesize(text, wav)
        except Exception as exc:  # pragma: no cover - synthesis failure
            raise TtsError(f"Speech synthesis failed: {exc}") from exc

        buffer.seek(0)
        with wave.open(buffer, "rb") as wav:
            return wav.readframes(wav.getnframes())
