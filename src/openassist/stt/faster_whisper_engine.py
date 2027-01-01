"""faster-whisper adapter.

Whisper is the most accurate open speech recogniser that runs on a CPU.
`base.en` is the default: roughly 150 MB, about a second per utterance on a
modern laptop, and accurate enough for command phrases. Use `tiny.en` on a
Raspberry Pi 3.
"""

from __future__ import annotations

from pathlib import Path

from openassist.stt.base import SttError

__all__ = ["FasterWhisperEngine"]


class FasterWhisperEngine:
    name = "faster-whisper"

    def __init__(
        self,
        model: str = "base.en",
        model_dir: str = "models/stt",
        language: str = "en",
        compute_type: str = "int8",
        allow_download: bool = False,
        **_: object,
    ) -> None:
        try:
            from faster_whisper import WhisperModel
        except ImportError as exc:  # pragma: no cover - depends on optional install
            raise SttError(
                "faster-whisper is not installed. Run: pip install 'openassist[stt]'"
            ) from exc

        self.language = language
        download_root = Path(model_dir)
        download_root.mkdir(parents=True, exist_ok=True)

        # Load from disk only. Reaching for huggingface.co here would be
        # blocked by the egress guard that `listen` installs first, so a
        # machine with the model already downloaded would fail to start.
        # Downloading is `openassist models download`, which runs on purpose
        # and outside the guard.
        try:
            self._model = WhisperModel(
                model,
                device="cpu",
                compute_type=compute_type,
                download_root=str(download_root),
                local_files_only=not allow_download,
            )
        except Exception as exc:  # pragma: no cover - model download or load failure
            if allow_download:
                raise SttError(
                    f"Could not download Whisper model '{model}': {exc}"
                ) from exc
            raise SttError(
                f"Whisper model '{model}' is not in {download_root}. "
                "Run 'openassist models download' once while online. "
                f"Cause: {exc}"
            ) from exc

    def transcribe(self, audio: bytes, sample_rate: int = 16000) -> str:
        if not audio:
            return ""

        # faster-whisper wants a float32 numpy array in [-1, 1]; capture gives
        # int16 PCM. Anything that is not an ndarray is treated as a file path
        # and handed to the audio decoder, so a plain list of floats fails with
        # an error that says nothing about the real cause. numpy is a hard
        # dependency of faster-whisper, so importing it here adds nothing.
        import numpy as np

        usable = audio[: len(audio) - (len(audio) % 2)]
        samples = np.frombuffer(usable, dtype=np.int16).astype(np.float32) / 32768.0

        try:
            segments, _info = self._model.transcribe(
                samples,
                language=self.language,
                beam_size=1,          # Greedy: commands are short, accuracy holds.
                vad_filter=False,     # Endpointing already happened upstream.
                condition_on_previous_text=False,
            )
            return " ".join(segment.text.strip() for segment in segments).strip()
        except Exception as exc:  # pragma: no cover - runtime inference failure
            raise SttError(f"Transcription failed: {exc}") from exc
