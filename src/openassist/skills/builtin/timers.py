"""Timers and alarms, held in memory and announced by the pipeline.

Kept deliberately simple: a thread per timer. A handful of kitchen timers does
not justify a scheduler, and threads make the cancel path obvious.
"""

from __future__ import annotations

import threading
import time
from dataclasses import dataclass, field

from openassist.nlu.base import Intent
from openassist.skills.base import BaseSkill, Response, SkillContext, intent_handler

__all__ = ["TimerSkill"]


def humanise(seconds: int) -> str:
    """Render seconds as speech: 5400 -> 'one hour and thirty minutes'."""
    hours, remainder = divmod(seconds, 3600)
    minutes, secs = divmod(remainder, 60)
    parts = []
    if hours:
        parts.append(f"{hours} hour{'s' if hours != 1 else ''}")
    if minutes:
        parts.append(f"{minutes} minute{'s' if minutes != 1 else ''}")
    if secs and not hours:
        parts.append(f"{secs} second{'s' if secs != 1 else ''}")
    if not parts:
        return "no time"
    if len(parts) == 1:
        return parts[0]
    if len(parts) > 2:
        return " and ".join([", ".join(parts[:-1]), parts[-1]])
    return " and ".join(parts)


@dataclass
class Timer:
    label: str
    duration: int
    expires_at: float
    thread: threading.Thread | None = field(default=None, repr=False)
    cancelled: threading.Event = field(default_factory=threading.Event, repr=False)

    @property
    def remaining(self) -> int:
        return max(0, int(round(self.expires_at - time.monotonic())))


class TimerSkill(BaseSkill):
    name = "timers"

    def __init__(self) -> None:
        self._timers: list[Timer] = []
        self._lock = threading.Lock()

    def intents(self) -> dict[str, list[str]]:
        return {
            "timer.set": [
                "set a timer for {duration:duration}",
                "set timer for {duration:duration}",
                "start a timer for {duration:duration}",
                "timer for {duration:duration}",
                "remind me in {duration:duration}",
                "wake me in {duration:duration}",
            ],
            "timer.list": [
                "what timers do i have",
                "list (my) timers",
                "how much time is left",
                "check (my) timers",
            ],
            "timer.cancel": [
                "cancel (my) timer",
                "cancel all timers",
                "stop the timer",
                "clear (my) timers",
            ],
        }

    @intent_handler("timer.set")
    def _set(self, intent: Intent, context: SkillContext) -> Response:
        duration = int(intent.require("duration"))
        spoken = humanise(duration)
        timer = Timer(label=spoken, duration=duration, expires_at=time.monotonic() + duration)

        def run() -> None:
            # Wait in one call so cancel is immediate rather than polled.
            if timer.cancelled.wait(timeout=duration):
                return
            with self._lock:
                if timer in self._timers:
                    self._timers.remove(timer)
            if context.speak:
                context.speak(f"Your {spoken} timer is up.")

        thread = threading.Thread(target=run, name=f"timer-{spoken}", daemon=True)
        timer.thread = thread
        with self._lock:
            self._timers.append(timer)
        thread.start()

        return Response(
            speech=f"Timer set for {spoken}.",
            data={"duration_seconds": duration},
        )

    @intent_handler("timer.list")
    def _list(self, intent: Intent, context: SkillContext) -> Response:
        with self._lock:
            active = [t for t in self._timers if not t.cancelled.is_set()]

        if not active:
            return Response(speech="You have no timers running.")

        if len(active) == 1:
            return Response(speech=f"{humanise(active[0].remaining)} left.")

        listed = ", ".join(f"{humanise(t.remaining)}" for t in active)
        return Response(speech=f"You have {len(active)} timers: {listed}.")

    @intent_handler("timer.cancel")
    def _cancel(self, intent: Intent, context: SkillContext) -> Response:
        with self._lock:
            active = list(self._timers)
            self._timers.clear()

        for timer in active:
            timer.cancelled.set()

        if not active:
            return Response(speech="There were no timers to cancel.")
        if len(active) == 1:
            return Response(speech="Timer cancelled.")
        return Response(speech=f"Cancelled {len(active)} timers.")

    def shutdown(self) -> None:
        """Release timer threads. Called when the assistant stops."""
        with self._lock:
            for timer in self._timers:
                timer.cancelled.set()
            self._timers.clear()
