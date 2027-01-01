"""Wake word detection.

The wake word is the only thing that listens continuously, which makes it the
most privacy-sensitive component in the system. openWakeWord runs a small
model locally on short audio frames and holds nothing: frames are scored and
discarded. Nothing is buffered to disk and nothing is transmitted.
"""

from __future__ import annotations

from typing import Protocol, runtime_checkable

__all__ = ["WakeEngine", "WakeError", "create_wake"]


class WakeError(Exception):
    """Raised when a wake word model is unavailable."""


@runtime_checkable
class WakeEngine(Protocol):
    name: str

    def detect(self, frame: bytes) -> bool:
        """True if the wake word ends in this frame."""
        ...

    def reset(self) -> None:
        """Clear internal state after a detection."""
        ...


def create_wake(engine: str, **options: object) -> WakeEngine:
    if engine == "openwakeword":
        from openassist.wake.openwakeword_engine import OpenWakeWordEngine

        return OpenWakeWordEngine(**options)  # type: ignore[arg-type]
    if engine == "none":
        from openassist.wake.always_on import AlwaysOnEngine

        return AlwaysOnEngine()
    raise WakeError(f"Unknown wake engine '{engine}'. Choose 'openwakeword' or 'none'.")
