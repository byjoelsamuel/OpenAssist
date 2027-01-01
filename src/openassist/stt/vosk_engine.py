"""Vosk adapter.

Lighter than Whisper and streams word by word, at some cost in accuracy.
Worth choosing on very constrained hardware, or when you want partial results
while the user is still speaking.
"""

from __future__ import annotations

import json
from pathlib import Path

from openassist.stt.base import SttError

__all__ = ["VoskEngine"]


class VoskEngine:
    name = "vosk"

    def __init__(self, model: str = "vosk-model-small-en-us-0.15",
                 model_dir: str = "models/stt", **_: object) -> None:
        try:
            from vosk import KaldiRecognizer, Model, SetLogLevel
        except ImportError as exc:  # pragma: no cover - optional install
            raise SttError(
                "vosk is not installed. Run: pip install 'openassist[stt-lite]'"
            ) from exc

        SetLogLevel(-1)  # Vosk is noisy on stdout by default.
        path = Path(model_dir) / model
        if not path.is_dir():
            raise SttError(
                f"Vosk model not found at {path}. "
                "Run 'openassist models download --engine vosk'."
            )

        self._model = Model(str(path))
        self._recogniser_cls = KaldiRecognizer

    def transcribe(self, audio: bytes, sample_rate: int = 16000) -> str:
        if not audio:
            return ""
        recogniser = self._recogniser_cls(self._model, sample_rate)
        recogniser.AcceptWaveform(audio)
        result = json.loads(recogniser.FinalResult())
        return str(result.get("text", "")).strip()
