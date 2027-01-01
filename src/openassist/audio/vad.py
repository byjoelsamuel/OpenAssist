"""Voice activity detection and endpointing.

Decides when the user has finished speaking. Without this the assistant either
cuts people off or waits awkwardly. WebRTC's VAD is used when installed; a
plain energy threshold is the fallback so the pipeline works without it.
"""

from __future__ import annotations

import array
import math

__all__ = ["Endpointer"]


class Endpointer:
    """Accumulates frames until a run of silence marks the end of speech."""

    def __init__(self, sample_rate: int = 16000, frame_ms: int = 30,
                 aggressiveness: int = 2, silence_timeout_ms: int = 900,
                 max_utterance_ms: int = 15000) -> None:
        self.sample_rate = sample_rate
        self.frame_ms = frame_ms
        self.silence_frames_needed = max(1, silence_timeout_ms // frame_ms)
        self.max_frames = max(1, max_utterance_ms // frame_ms)

        self._vad = None
        try:
            import webrtcvad

            self._vad = webrtcvad.Vad(max(0, min(3, aggressiveness)))
        except ImportError:
            self._vad = None  # Energy fallback below.

        self.reset()

    def reset(self) -> None:
        self._frames: list[bytes] = []
        self._silence_run = 0
        self._heard_speech = False

    def _is_speech(self, frame: bytes) -> bool:
        if self._vad is not None:
            try:
                return bool(self._vad.is_speech(frame, self.sample_rate))
            except Exception:  # noqa: BLE001 - wrong frame size, fall through
                pass

        # Energy fallback: RMS above a conservative floor counts as speech.
        samples = array.array("h")
        samples.frombytes(frame[: len(frame) - (len(frame) % 2)])
        if not samples:
            return False
        rms = math.sqrt(sum(s * s for s in samples) / len(samples))
        return rms > 500

    def accept(self, frame: bytes) -> bytes | None:
        """Add a frame. Returns complete audio once the utterance ends."""
        self._frames.append(frame)

        if self._is_speech(frame):
            self._heard_speech = True
            self._silence_run = 0
        else:
            self._silence_run += 1

        ended = self._heard_speech and self._silence_run >= self.silence_frames_needed
        too_long = len(self._frames) >= self.max_frames

        if ended or too_long:
            audio = b"".join(self._frames)
            self.reset()
            return audio
        return None
