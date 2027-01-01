"""Text-to-speech interface."""

from __future__ import annotations

from typing import Protocol, runtime_checkable

__all__ = ["TtsEngine", "TtsError", "create_tts"]


class TtsError(Exception):
    """Raised when a voice is unavailable or synthesis fails."""


@runtime_checkable
class TtsEngine(Protocol):
    name: str
    sample_rate: int

    def synthesise(self, text: str) -> bytes:
        """Return 16-bit mono PCM for `text`."""
        ...


def create_tts(engine: str, **options: object) -> TtsEngine:
    if engine == "piper":
        from openassist.tts.piper_engine import PiperEngine

        return PiperEngine(**options)  # type: ignore[arg-type]
    if engine == "espeak":
        from openassist.tts.espeak_engine import EspeakEngine

        return EspeakEngine(**options)  # type: ignore[arg-type]
    raise TtsError(f"Unknown text-to-speech engine '{engine}'. Choose 'piper' or 'espeak'.")
