"""Audio playback."""

from __future__ import annotations

import array

__all__ = ["Speaker"]


class Speaker:
    """Plays 16-bit mono PCM through the default output device."""

    def __init__(self, device: str | None = None) -> None:
        self.device = device

    def play(self, pcm: bytes, sample_rate: int = 22050) -> None:
        if not pcm:
            return
        try:
            import sounddevice as sd
        except ImportError:  # pragma: no cover - optional install
            return  # Silent no-op: text output already happened.

        samples = array.array("h")
        samples.frombytes(pcm[: len(pcm) - (len(pcm) % 2)])
        sd.play(samples, samplerate=sample_rate, device=self.device, blocking=True)

    def stop(self) -> None:
        try:
            import sounddevice as sd

            sd.stop()
        except ImportError:  # pragma: no cover
            return
