"""A wake engine that always fires, for push-to-talk and testing."""

from __future__ import annotations

__all__ = ["AlwaysOnEngine"]


class AlwaysOnEngine:
    name = "none"

    def detect(self, frame: bytes) -> bool:
        return True

    def reset(self) -> None:
        return None
