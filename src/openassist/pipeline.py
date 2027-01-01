"""Wires the stages into a working assistant.

Two entry points:

* `handle_text` takes a transcript and returns a `Response`. Everything above
  the microphone is exercised by this one call, which is why text mode works
  with no models installed and why the test suite needs no hardware.
* `listen_forever` adds the voice stages around it.
"""

from __future__ import annotations

import logging
import threading

from openassist.config import Config
from openassist.nlu.base import Intent, NoMatch
from openassist.nlu.rules import RuleMatcher
from openassist.privacy import NetworkGuard
from openassist.skills.base import Response, SkillContext, SkillRegistry
from openassist.skills.loader import load_skills

__all__ = ["Assistant"]

log = logging.getLogger(__name__)


class Assistant:
    """The assembled assistant."""

    def __init__(self, config: Config | None = None,
                 registry: SkillRegistry | None = None) -> None:
        self.config = config or Config()
        self.guard: NetworkGuard | None = None
        # Timer threads call speak(), so the lazy engine init must be guarded
        # or two simultaneous timers load the voice twice and play at once.
        self._speech_lock = threading.Lock()

        if self.config.privacy.enforce_egress_guard:
            self.guard = NetworkGuard(
                allow_hosts=self.config.privacy.allow_hosts,
                allow_private=self.config.privacy.allow_private_network,
            )
            self.guard.install()

        self.registry = registry or load_skills(self.config)

        self.matcher = RuleMatcher()
        for intent_name, templates in self.registry.templates().items():
            self.matcher.add(intent_name, templates)

        self._tts = None
        self._speaker = None

    # ---- text path -------------------------------------------------------

    def handle_text(self, text: str) -> Response:
        """Resolve `text` to an intent and run the skill that owns it."""
        try:
            match = self.matcher.match(text)
        except NoMatch:
            return Response.error(
                "I didn't understand that. Say 'what can you do' to hear the list."
            )

        intent: Intent = match.intent
        skill = self.registry.skill_for(intent.name)
        if skill is None:  # pragma: no cover - registry guarantees a route
            return Response.error(f"Nothing is registered to handle {intent.name}.")

        context = SkillContext(
            options=self.config.skill_options(skill.name),
            data_dir=self.config.data_dir,
            speak=self.speak,
        )

        try:
            return skill.handle(intent, context)
        except Exception:  # noqa: BLE001 - a skill crash must not end the session
            log.exception("Skill '%s' raised while handling %s", skill.name, intent.name)
            return Response.error("Something went wrong running that. Check the log.")

    def explain(self, text: str) -> list[str]:
        """Every pattern matching `text`, best first."""
        return self.matcher.explain(text)

    # ---- voice path ------------------------------------------------------

    def speak(self, text: str) -> None:
        """Say `text` aloud, if a voice is available. Never raises.

        Serialised: a timer firing while the assistant is answering would
        otherwise initialise the voice twice and play two streams at once.
        """
        if not text:
            return
        try:
            with self._speech_lock:
                if self._tts is None:
                    from openassist.tts.base import create_tts

                    self._tts = create_tts(
                        self.config.tts.engine,
                        voice=self.config.tts.voice,
                        model_dir=self.config.tts.model_dir,
                        speed=self.config.tts.speed,
                    )
                if self._speaker is None:
                    from openassist.audio.playback import Speaker

                    self._speaker = Speaker(self.config.audio.output_device)

                pcm = self._tts.synthesise(text)
                self._speaker.play(pcm, sample_rate=self._tts.sample_rate)
        except Exception as exc:  # noqa: BLE001 - speech is never load-bearing
            log.warning("Could not speak: %s", exc)

    def listen_forever(self, on_event=None) -> None:  # type: ignore[no-untyped-def]
        """Wake word, then transcribe, then act. Runs until interrupted.

        `on_event` receives ("state", detail) tuples so a caller can print
        progress without this module importing a console library.
        """
        from openassist.audio.capture import Microphone
        from openassist.audio.vad import Endpointer
        from openassist.stt.base import create_stt
        from openassist.wake import create_wake

        def emit(state: str, detail: str = "") -> None:
            if on_event:
                on_event(state, detail)

        emit("loading", "speech recognition")
        stt = create_stt(
            self.config.stt.engine,
            model=self.config.stt.model,
            model_dir=self.config.stt.model_dir,
            language=self.config.stt.language,
            compute_type=self.config.stt.compute_type,
        )

        emit("loading", "wake word")
        wake = create_wake(
            self.config.wake.engine if self.config.wake.enabled else "none",
            phrase=self.config.wake.phrase,
            model_path=self.config.wake.model_path,
            threshold=self.config.wake.threshold,
        )

        endpointer = Endpointer(
            sample_rate=self.config.audio.sample_rate,
            frame_ms=self.config.audio.frame_ms,
            aggressiveness=self.config.audio.vad_aggressiveness,
            silence_timeout_ms=self.config.audio.silence_timeout_ms,
            max_utterance_ms=self.config.audio.max_utterance_ms,
        )

        with Microphone(
            sample_rate=self.config.audio.sample_rate,
            frame_ms=self.config.audio.frame_ms,
            device=self.config.audio.input_device,
        ) as mic:
            emit("ready", self.config.wake.phrase)
            awake = False

            for frame in mic.frames():
                if not awake:
                    if wake.detect(frame):
                        wake.reset()
                        endpointer.reset()
                        awake = True
                        emit("listening", "")
                    continue

                utterance = endpointer.accept(frame)
                if utterance is None:
                    continue

                awake = False
                emit("thinking", "")

                transcript = stt.transcribe(utterance, self.config.audio.sample_rate)
                if not transcript:
                    emit("ready", self.config.wake.phrase)
                    continue

                emit("heard", transcript)
                response = self.handle_text(transcript)
                emit("answer", response.speech)
                self.speak(response.speech)
                emit("ready", self.config.wake.phrase)

    def shutdown(self) -> None:
        """Release skill resources and restore the socket layer."""
        for skill in self.registry.skills.values():
            shutdown = getattr(skill, "shutdown", None)
            if callable(shutdown):
                shutdown()
        if self.guard is not None:
            self.guard.uninstall()
            self.guard = None
