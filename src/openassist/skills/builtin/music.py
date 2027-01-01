"""Music playback through a local MPD instance."""

from __future__ import annotations

import os
from typing import Any

from openassist.integrations.mpd import MpdClient, MpdError
from openassist.nlu.base import Intent
from openassist.skills.base import BaseSkill, Response, SkillContext, intent_handler

__all__ = ["MusicSkill"]


class MusicSkill(BaseSkill):
    name = "music"

    def __init__(self, options: dict[str, Any] | None = None) -> None:
        options = options or {}
        host = str(options.get("host", "127.0.0.1"))
        port = int(options.get("port", 6600))
        password = str(options.get("password") or os.environ.get("OPENASSIST_MPD_PASSWORD", ""))

        self._client: MpdClient | None = None
        try:
            self._client = MpdClient(host=host, port=port, password=password)
        except MpdError as exc:
            self.available = False
            self.unavailable_reason = str(exc)

    def intents(self) -> dict[str, list[str]]:
        return {
            "music.play_query": [
                "play (some) {query:text} by {artist:text}",
                "play (the) album {query:text}",
                "play (some) music by {artist:text}",
                "put on (some) {query:text}",
                "play {query:text}",
            ],
            "music.resume": ["play", "resume", "unpause", "keep playing", "continue playing"],
            "music.pause": ["pause", "pause (the) music", "hold on", "pause playback"],
            "music.stop": ["stop", "stop (the) music", "stop playing", "silence"],
            "music.next": ["next", "next track", "next song", "skip", "skip this"],
            "music.previous": [
                "previous", "previous track", "go back", "last song", "play that again",
            ],
            "music.volume": [
                "set (the) volume to {level:percent}",
                "volume {level:percent}",
                "turn (the) volume to {level:percent}",
            ],
            "music.now_playing": [
                "what is (this|playing)",
                "whats playing",
                "what song is this",
                "who is this",
                "what am i listening to",
            ],
        }

    def _act(self, action: str, success: str) -> Response:
        """Run a no-argument MPD command and map errors to speech."""
        try:
            assert self._client is not None
            getattr(self._client, action)()
        except MpdError as exc:
            return Response.error(str(exc))
        return Response(speech=success)

    @intent_handler("music.play_query")
    def _play_query(self, intent: Intent, context: SkillContext) -> Response:
        artist = intent.slot("artist")
        query = intent.slot("query")

        # "play some jazz by Miles Davis" searches the artist; the genre word is
        # a hint we cannot act on without a tag database, so artist wins.
        search_field, search_term = ("artist", artist) if artist else ("any", query)
        if not search_term:
            return Response.error("I didn't catch what to play.")

        try:
            assert self._client is not None
            track = self._client.search_and_play(str(search_term), field=search_field)
        except MpdError as exc:
            return Response.error(str(exc))

        if track is None:
            return Response.error(f"I couldn't find anything matching {search_term}.")
        return Response(speech=f"Playing {track.spoken()}.", data={"file": track.file})

    @intent_handler("music.resume")
    def _resume(self, intent: Intent, context: SkillContext) -> Response:
        return self._act("play", "Playing.")

    @intent_handler("music.pause")
    def _pause(self, intent: Intent, context: SkillContext) -> Response:
        return self._act("pause", "Paused.")

    @intent_handler("music.stop")
    def _stop(self, intent: Intent, context: SkillContext) -> Response:
        return self._act("stop", "Stopped.")

    @intent_handler("music.next")
    def _next(self, intent: Intent, context: SkillContext) -> Response:
        try:
            assert self._client is not None
            self._client.next_track()
            track = self._client.current_track()
        except MpdError as exc:
            return Response.error(str(exc))
        return Response(speech=f"Playing {track.spoken()}." if track else "Skipped.")

    @intent_handler("music.previous")
    def _previous(self, intent: Intent, context: SkillContext) -> Response:
        try:
            assert self._client is not None
            self._client.previous_track()
            track = self._client.current_track()
        except MpdError as exc:
            return Response.error(str(exc))
        return Response(speech=f"Playing {track.spoken()}." if track else "Going back.")

    @intent_handler("music.volume")
    def _volume(self, intent: Intent, context: SkillContext) -> Response:
        level = int(intent.require("level"))
        try:
            assert self._client is not None
            self._client.set_volume(level)
        except MpdError as exc:
            return Response.error(str(exc))
        return Response(speech=f"Volume {level} percent.")

    @intent_handler("music.now_playing")
    def _now_playing(self, intent: Intent, context: SkillContext) -> Response:
        try:
            assert self._client is not None
            track = self._client.current_track()
        except MpdError as exc:
            return Response.error(str(exc))
        if track is None:
            return Response(speech="Nothing is playing.")
        return Response(speech=f"This is {track.spoken()}.", display=track.spoken())
