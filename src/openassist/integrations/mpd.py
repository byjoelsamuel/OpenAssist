"""MPD client for local music playback.

MPD (Music Player Daemon) plays files from your own disk and runs on your own
machine. There is no account, no streaming service, and nothing to log in to.
If you want Spotify or similar, those require a cloud account and OpenAssist
will not add them; mopidy-spotify can sit behind this same MPD protocol if you
accept that trade-off yourself.

The protocol is line-based text over a socket, so this needs no dependencies.
"""

from __future__ import annotations

import socket
from dataclasses import dataclass
from typing import Any

from openassist.privacy import is_local_address

__all__ = ["MpdClient", "MpdError", "Track"]


class MpdError(Exception):
    """Raised when MPD is unreachable or rejects a command."""


@dataclass(frozen=True)
class Track:
    title: str
    artist: str
    album: str
    file: str

    def spoken(self) -> str:
        if self.title and self.artist:
            return f"{self.title} by {self.artist}"
        return self.title or self.file or "an unknown track"


class MpdClient:
    """Minimal MPD protocol client, local connections only."""

    def __init__(self, host: str = "127.0.0.1", port: int = 6600, timeout: float = 5.0,
                 password: str = "") -> None:
        if not is_local_address(host):
            if any(c.isalpha() for c in host):
                raise MpdError(
                    f"'{host}' is a hostname, and OpenAssist needs a literal IP address. "
                    "Use 127.0.0.1 for MPD on this machine, or its LAN address."
                )
            raise MpdError(
                f"Refusing to use '{host}': OpenAssist plays music from a local "
                "MPD instance only. Use 127.0.0.1 or a LAN address."
            )
        self.host = host
        self.port = port
        self.timeout = timeout
        # MPD requires `password` as the first command on each connection when
        # mpd.conf sets one. Without it every other command is refused.
        self._password = password

    def _command(self, *parts: str) -> list[str]:
        """Send one command and return its response lines."""
        return self._send([" ".join(self._quote(p) for p in parts)])

    def _command_list(self, commands: list[list[str]]) -> list[str]:
        """Send many commands over one connection, as an MPD command list.

        Rebuilding a queue track by track would otherwise open one TCP
        connection per file, which for a broad search is hundreds.
        """
        if not commands:
            return []
        lines = ["command_list_begin"]
        lines += [" ".join(self._quote(p) for p in parts) for parts in commands]
        lines.append("command_list_end")
        return self._send(lines)

    def _send(self, commands: list[str]) -> list[str]:
        """Run `commands` over a single connection and return response lines."""
        try:
            with socket.create_connection((self.host, self.port), timeout=self.timeout) as sock:
                sock.settimeout(self.timeout)
                banner = self._read_line(sock)
                if not banner.startswith("OK MPD"):
                    raise MpdError(f"Unexpected greeting from MPD: {banner!r}")

                if self._password:
                    sock.sendall(
                        ("password " + self._quote(self._password) + "\n").encode("utf-8")
                    )
                    reply = self._read_line(sock)
                    if reply.startswith("ACK"):
                        raise MpdError("MPD rejected the password.")

                sock.sendall(("\n".join(commands) + "\n").encode("utf-8"))

                lines: list[str] = []
                while True:
                    line = self._read_line(sock)
                    if line == "OK":
                        return lines
                    if line.startswith("ACK"):
                        raise MpdError(f"MPD rejected '{commands[0]}': {line}")
                    if not line:
                        raise MpdError("MPD closed the connection unexpectedly.")
                    lines.append(line)
        except (OSError, TimeoutError) as exc:
            raise MpdError(
                f"Could not reach MPD at {self.host}:{self.port}. Is the daemon running?"
            ) from exc

    @staticmethod
    def _quote(value: str) -> str:
        if " " in value or '"' in value:
            escaped = value.replace("\\", "\\\\").replace('"', '\\"')
            return f'"{escaped}"'
        return value

    @staticmethod
    def _read_line(sock: socket.socket) -> str:
        chunks: list[bytes] = []
        while True:
            byte = sock.recv(1)
            if not byte or byte == b"\n":
                break
            chunks.append(byte)
        return b"".join(chunks).decode("utf-8", errors="replace").strip()

    @staticmethod
    def _parse(lines: list[str]) -> dict[str, str]:
        out: dict[str, str] = {}
        for line in lines:
            key, _, value = line.partition(": ")
            if key:
                out[key.lower()] = value
        return out

    def ping(self) -> bool:
        try:
            self._command("ping")
            return True
        except MpdError:
            return False

    def status(self) -> dict[str, Any]:
        return self._parse(self._command("status"))

    def current_track(self) -> Track | None:
        data = self._parse(self._command("currentsong"))
        if not data:
            return None
        return Track(
            title=data.get("title", ""),
            artist=data.get("artist", ""),
            album=data.get("album", ""),
            file=data.get("file", ""),
        )

    def play(self) -> None:
        self._command("play")

    def pause(self) -> None:
        self._command("pause", "1")

    def stop(self) -> None:
        self._command("stop")

    def next_track(self) -> None:
        self._command("next")

    def previous_track(self) -> None:
        self._command("previous")

    def set_volume(self, percent: int) -> None:
        self._command("setvol", str(max(0, min(100, percent))))

    def search_and_play(self, query: str, field: str = "any") -> Track | None:
        """Clear the queue, add everything matching `query`, and play."""
        results = self._command("search", field, query)
        files = [line.partition(": ")[2] for line in results if line.startswith("file: ")]
        if not files:
            return None

        # One connection for the whole rebuild, not one per track.
        queue: list[list[str]] = [["clear"]]
        # Cap so one broad search cannot flood the queue.
        queue += [["add", path] for path in files[:200]]
        queue.append(["play"])
        self._command_list(queue)
        return self.current_track()
