"""Microphone capture.

Audio lives in a bounded in-memory buffer and is overwritten as it goes. There
is no disk path in this module at all, so there is nothing to forget to clean
up and nothing for a later bug to leak.
"""

from __future__ import annotations

from collections import deque
from collections.abc import Iterator

__all__ = ["AudioError", "Microphone"]


class AudioError(Exception):
    """Raised when no input device is available."""


class Microphone:
    """Yields fixed-size frames of 16-bit mono PCM from the default input."""

    def __init__(self, sample_rate: int = 16000, frame_ms: int = 30,
                 device: str | None = None) -> None:
        self.sample_rate = sample_rate
        self.frame_ms = frame_ms
        self.frame_samples = int(sample_rate * frame_ms / 1000)
        self.device = device
        self._stream = None

        # Holds the second of audio before the wake word fired, so the start of
        # a request is not clipped. Bounded, so memory cannot grow.
        self.prebuffer: deque[bytes] = deque(maxlen=int(1000 / frame_ms))

    def __enter__(self) -> Microphone:
        try:
            import sounddevice as sd
        except ImportError as exc:  # pragma: no cover - optional install
            raise AudioError(
                "sounddevice is not installed. Run: pip install 'openassist[audio]'"
            ) from exc

        try:
            self._stream = sd.RawInputStream(
                samplerate=self.sample_rate,
                blocksize=self.frame_samples,
                device=self.device,
                channels=1,
                dtype="int16",
            )
            self._stream.start()
        except Exception as exc:  # pragma: no cover - needs real hardware
            raise AudioError(
                f"Could not open the microphone: {exc}. "
                "Run 'openassist doctor' to list input devices."
            ) from exc
        return self

    def __exit__(self, *exc_info: object) -> None:
        if self._stream is not None:
            self._stream.stop()
            self._stream.close()
            self._stream = None
        self.prebuffer.clear()

    def frames(self) -> Iterator[bytes]:
        """Yield frames until the stream closes."""
        if self._stream is None:
            raise AudioError("Microphone is not open. Use it as a context manager.")

        while self._stream is not None:
            data, _overflowed = self._stream.read(self.frame_samples)
            frame = bytes(data)
            self.prebuffer.append(frame)
            yield frame

    def drain_prebuffer(self) -> bytes:
        """Return and clear the audio captured just before the wake word."""
        audio = b"".join(self.prebuffer)
        self.prebuffer.clear()
        return audio
