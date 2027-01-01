"""openWakeWord adapter."""

from __future__ import annotations

import re
from pathlib import Path

from openassist.wake import WakeError

__all__ = ["OpenWakeWordEngine"]


class OpenWakeWordEngine:
    name = "openwakeword"

    def __init__(self, phrase: str = "hey jarvis", model_path: str | None = None,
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
            self._model = Model(wakeword_model_paths=models)
        except Exception as exc:  # pragma: no cover - model load failure
            raise WakeError(
                f"Could not load the wake word model for '{phrase}': {exc}"
            ) from exc

    # Support models that ship alongside the wake words. They are not wake
    # words and must never be offered as one.
    _SUPPORT_MODELS = frozenset({"embedding_model", "melspectrogram", "silero_vad"})

    @classmethod
    def _find_phrase_model(cls, phrase: str, model_dir: str) -> list[str]:
        """Locate a model for `phrase`, or say plainly that there isn't one.

        Falling back to openWakeWord's whole bundled set, as this once did,
        means the assistant wakes on every phrase those models cover -- such
        as "alexa" and "hey jarvis" -- and never on the one the user
        configured. Silently listening for words the user did not choose is
        exactly the behaviour this project exists to avoid, so a missing model
        is an error.
        """
        slug = phrase.lower().replace(" ", "_").replace("-", "_")

        for directory in cls._model_directories(model_dir):
            match = cls._match_in(directory, slug)
            if match is not None:
                return [str(match)]

        available = cls.available_phrases(model_dir)
        hint = f" Available: {', '.join(available)}." if available else ""
        raise WakeError(
            f"No wake word model for '{phrase}'.{hint} Set wake.phrase to one of "
            "those, or wake.model_path to a model file of your own. A custom "
            "phrase needs a model trained for it; see "
            "https://github.com/dscripka/openWakeWord for how."
        )

    @classmethod
    def available_phrases(cls, model_dir: str = "models/wake") -> list[str]:
        """Wake phrases this machine has a model for."""
        return sorted(
            cls._phrase_of(path.stem).replace("_", " ")
            for directory in cls._model_directories(model_dir)
            for path in directory.glob("*.onnx")
            if cls._phrase_of(path.stem) not in cls._SUPPORT_MODELS
        )

    @staticmethod
    def _model_directories(model_dir: str) -> list[Path]:
        """Where models live: the user's directory first, then the bundled set."""
        directories = [Path(model_dir)]
        try:
            import openwakeword

            directories.append(Path(openwakeword.__file__).parent / "resources" / "models")
        except Exception:  # noqa: BLE001 - the user's directory may still work
            pass
        return [d for d in directories if d.is_dir()]

    @staticmethod
    def _phrase_of(stem: str) -> str:
        """Strip a trailing version suffix: 'hey_jarvis_v0.1' -> 'hey_jarvis'.

        The bundled models carry a version in the filename, so matching the
        bare slug finds nothing and every phrase looks unavailable.
        """
        return re.sub(r"_v\d+(\.\d+)*$", "", stem)

    @classmethod
    def _match_in(cls, directory: Path, slug: str) -> Path | None:
        for path in sorted(directory.glob("*.onnx")):
            if cls._phrase_of(path.stem) == slug:
                return path
        return None

    def detect(self, frame: bytes) -> bool:
        """True if the wake word ends in this frame.

        openWakeWord expects 16 kHz mono int16 as a numpy array, and scores
        one frame at a time against its internal feature buffer. numpy is a
        hard dependency of openwakeword itself, so importing it here adds
        nothing the user has not already installed.
        """
        if not frame:
            return False
        import numpy as np

        usable = frame[: len(frame) - (len(frame) % 2)]
        samples = np.frombuffer(usable, dtype=np.int16)
        scores = self._model.predict(samples)
        return any(score >= self.threshold for score in scores.values())

    def reset(self) -> None:
        reset = getattr(self._model, "reset", None)
        if callable(reset):
            reset()
