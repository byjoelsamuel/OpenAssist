"""Speech-to-text interface.

Every engine takes 16 kHz mono PCM and returns text. Engines are imported
lazily so the core package installs without heavy machine learning
dependencies, and a missing engine produces a clear message rather than an
ImportError traceback.
"""

from __future__ import annotations

from typing import Protocol, runtime_checkable

__all__ = ["SttEngine", "SttError", "create_stt"]


class SttError(Exception):
    """Raised when an engine is unavailable or transcription fails."""


@runtime_checkable
class SttEngine(Protocol):
    name: str

    def transcribe(self, audio: bytes, sample_rate: int = 16000) -> str:
        """Return the text spoken in `audio`, or an empty string for silence."""
        ...


def create_stt(engine: str, **options: object) -> SttEngine:
    """Construct the named engine. Import happens here, not at module load."""
    if engine in ("faster-whisper", "whisper"):
        from openassist.stt.faster_whisper_engine import FasterWhisperEngine

        return FasterWhisperEngine(**options)  # type: ignore[arg-type]
    if engine == "vosk":
        from openassist.stt.vosk_engine import VoskEngine

        return VoskEngine(**options)  # type: ignore[arg-type]
    raise SttError(
        f"Unknown speech-to-text engine '{engine}'. Choose 'faster-whisper' or 'vosk'."
    )
