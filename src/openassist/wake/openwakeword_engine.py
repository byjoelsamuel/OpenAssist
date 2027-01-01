"""openWakeWord adapter."""

from __future__ import annotations

import array
from pathlib import Path

from openassist.wake import WakeError

__all__ = ["OpenWakeWordEngine"]


class OpenWakeWordEngine:
    name = "openwakeword"

    def __init__(self, phrase: str = "hey assistant", model_path: str | None = None,
                 threshold: float = 0.5, model_dir: str = "models/wake", **_: object) -> None:
        try:
            from openwakeword.model import Model
        except ImportError as exc:  # pragma: no cover - optional install
            raise WakeError(
                "openwakeword is not installed. Run: pip install 'openassist[wake]'"
            ) from exc

        self.threshold = threshold
        self.phrase = phrase

        if model_path:
            path = Path(model_path)
            if not path.is_file():
                raise WakeError(f"Wake word model not found at {path}.")
            models = [str(path)]
        else:
            # Fall back to the bundled pretrained set, matched on the phrase.
            slug = phrase.lower().replace(" ", "_")
            candidate = Path(model_dir) / f"{slug}.onnx"
            models = [str(candidate)] if candidate.is_file() else []

        try:
            self._model = Model(wakeword_models=models) if models else Model()
        except Exception as exc:  # pragma: no cover - model load failure
            raise WakeError(
                f"Could not load a wake word model for '{phrase}'. "
                f"Run 'openassist models download'. Cause: {exc}"
            ) from exc

    def detect(self, frame: bytes) -> bool:
        if not frame:
            return False
        samples = array.array("h")
        samples.frombytes(frame[: len(frame) - (len(frame) % 2)])
        scores = self._model.predict(samples)
        return any(score >= self.threshold for score in scores.values())

    def reset(self) -> None:
        reset = getattr(self._model, "reset", None)
        if callable(reset):
            reset()
