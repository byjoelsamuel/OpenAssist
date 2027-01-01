"""espeak-ng fallback.

Robotic, but tiny, instant, and already present on most Linux systems. It is
the fallback so a fresh install can talk before any model is downloaded.
"""

from __future__ import annotations

import shutil
import subprocess
import wave
from io import BytesIO

from openassist.tts.base import TtsError

__all__ = ["EspeakEngine"]


class EspeakEngine:
    name = "espeak"

    def __init__(self, voice: str = "en", speed: float = 1.0, **_: object) -> None:
        binary = shutil.which("espeak-ng") or shutil.which("espeak")
        if binary is None:
            raise TtsError(
                "espeak-ng is not installed. On Debian or Ubuntu: "
                "sudo apt install espeak-ng"
            )
        self._binary = binary
        self._voice = voice
        self._words_per_minute = str(int(175 * speed))
        self.sample_rate = 22050

    def synthesise(self, text: str) -> bytes:
        if not text.strip():
            return b""
        try:
            result = subprocess.run(
                [self._binary, "-v", self._voice, "-s", self._words_per_minute,
                 "--stdout", text],
                capture_output=True,
                check=True,
                timeout=30,
            )
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as exc:
            raise TtsError(f"espeak failed: {exc}") from exc

        with wave.open(BytesIO(result.stdout), "rb") as wav:
            self.sample_rate = wav.getframerate()
            return wav.readframes(wav.getnframes())
