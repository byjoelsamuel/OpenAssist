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
            models = self._find_phrase_model(phrase, model_dir)

        try:
            self._model = Model(wakeword_models=models)
        except Exception as exc:  # pragma: no cover - model load failure
            raise WakeError(
                f"Could not load the wake word model for '{phrase}': {exc}"
            ) from exc

    @staticmethod
    def _find_phrase_model(phrase: str, model_dir: str) -> list[str]:
        """Locate a model for `phrase`, or say plainly that there isn't one.

        Falling back to openWakeWord's whole bundled set, as this once did,
        means the assistant wakes on every phrase those models cover -- such
        as "alexa" and "hey jarvis" -- and never on the one the user
        configured. Silently listening for words the user did not choose is
        exactly the behaviour this project exists to avoid, so a missing model
        is an error.
        """
        slug = phrase.lower().replace(" ", "_").replace("-", "_")

        local = Path(model_dir) / f"{slug}.onnx"
        if local.is_file():
            return [str(local)]

        # openWakeWord ships pretrained models inside its own package.
        try:
            import openwakeword

            bundled_dir = Path(openwakeword.__file__).parent / "resources" / "models"
            bundled = bundled_dir / f"{slug}.onnx"
            if bundled.is_file():
                return [str(bundled)]
            available = sorted(p.stem for p in bundled_dir.glob("*.onnx"))
        except Exception:  # noqa: BLE001 - report the phrase problem, not this
            available = []

        hint = f" Available: {', '.join(available)}." if available else ""
        raise WakeError(
            f"No wake word model for '{phrase}'. Run 'openassist models download', "
            f"or set wake.model_path to a model file, or choose a phrase that has "
            f"a model.{hint} A custom phrase needs a model trained for it; see "
            "https://github.com/dscripka/openWakeWord for how."
        )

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
