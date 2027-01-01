"""Integration clients, tested against local fakes.

These run a real HTTP server and a real socket server on loopback, so the
request construction, auth header, JSON handling and error paths are all
genuinely exercised. No network access and no credentials are involved.
"""

from __future__ import annotations

import json
import socket
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer

import pytest

from openassist.integrations.homeassistant import HomeAssistantClient, HomeAssistantError
from openassist.integrations.mpd import MpdClient, MpdError
from openassist.nlu.base import Intent
from openassist.skills.base import SkillContext
from openassist.skills.builtin.smarthome import SmartHomeSkill

TOKEN = "test-token-not-a-real-credential"

_STATES = [
    {
        "entity_id": "light.kitchen_ceiling",
        "state": "on",
        "attributes": {"friendly_name": "Kitchen Light"},
    },
    {
        "entity_id": "switch.coffee_machine",
        "state": "off",
        "attributes": {"friendly_name": "Coffee Machine"},
    },
    {
        "entity_id": "sensor.outside_temperature",
        "state": "4.2",
        "attributes": {"friendly_name": "Outside Temperature"},
    },
]


class FakeHomeAssistant(BaseHTTPRequestHandler):
    """Implements just enough of the HA REST API to exercise the client."""

    service_calls: list[tuple[str, dict]] = []

    def _authorised(self) -> bool:
        return self.headers.get("Authorization") == f"Bearer {TOKEN}"

    def _respond(self, code: int, payload: object) -> None:
        body = json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self) -> None:  # noqa: N802 - name fixed by BaseHTTPRequestHandler
        if not self._authorised():
            self._respond(401, {"message": "unauthorised"})
        elif self.path == "/api/states":
            self._respond(200, _STATES)
        elif self.path == "/api/":
            self._respond(200, {"message": "API running."})
        else:
            self._respond(404, {"message": "not found"})

    def do_POST(self) -> None:  # noqa: N802
        if not self._authorised():
            self._respond(401, {"message": "unauthorised"})
            return
        length = int(self.headers.get("Content-Length", 0))
        payload = json.loads(self.rfile.read(length) or b"{}")
        FakeHomeAssistant.service_calls.append((self.path, payload))
        self._respond(200, [])

    def log_message(self, *args: object) -> None:
        return  # Keep pytest output clean.


@pytest.fixture
def fake_ha():
    FakeHomeAssistant.service_calls = []
    server = HTTPServer(("127.0.0.1", 0), FakeHomeAssistant)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    yield server.server_address[1], FakeHomeAssistant
    server.shutdown()
    server.server_close()


def test_client_reads_entities(fake_ha):
    port, _ = fake_ha
    client = HomeAssistantClient(host="127.0.0.1", token=TOKEN, port=port)
    entities = client.entities()
    assert {e.entity_id for e in entities} == {
        "light.kitchen_ceiling",
        "switch.coffee_machine",
        "sensor.outside_temperature",
    }
    assert next(e for e in entities if e.domain == "light").friendly_name == "Kitchen Light"


def test_client_rejects_a_bad_token(fake_ha):
    port, _ = fake_ha
    client = HomeAssistantClient(host="127.0.0.1", token="wrong", port=port)
    with pytest.raises(HomeAssistantError, match="rejected the token"):
        client.entities()


def test_client_refuses_a_public_host():
    """The privacy claim depends on this refusal, so it is asserted directly."""
    with pytest.raises(HomeAssistantError, match="not an address on your own network"):
        HomeAssistantClient(host="8.8.8.8", token=TOKEN)
    with pytest.raises(HomeAssistantError, match="not an address on your own network"):
        HomeAssistantClient(host="93.184.216.34", token=TOKEN)


def test_client_requires_a_token():
    with pytest.raises(HomeAssistantError, match="No Home Assistant token"):
        HomeAssistantClient(host="127.0.0.1", token="")


def test_skill_turns_a_device_off_end_to_end(fake_ha):
    """Spoken name to HA service call, through the real client."""
    port, handler = fake_ha
    skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})
    assert skill.available is True

    response = skill.handle(
        Intent(name="smarthome.set_state", slots={"device": "kitchen light", "state": "off"}),
        SkillContext(),
    )

    assert response.success is True
    assert response.speech == "Kitchen Light off."
    assert handler.service_calls == [
        ("/api/services/light/turn_off", {"entity_id": "light.kitchen_ceiling"})
    ]


def test_skill_matches_a_device_by_approximate_name(fake_ha):
    port, handler = fake_ha
    skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})

    # "coffee" is neither the entity id nor the exact friendly name.
    response = skill.handle(
        Intent(name="smarthome.set_state", slots={"device": "coffee", "state": "on"}),
        SkillContext(),
    )
    assert response.success is True
    assert handler.service_calls[0][0] == "/api/services/switch/turn_on"


def test_skill_sets_brightness_as_a_percentage(fake_ha):
    port, handler = fake_ha
    skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})

    response = skill.handle(
        Intent(name="smarthome.set_brightness", slots={"device": "kitchen light", "level": 40}),
        SkillContext(),
    )
    assert response.success is True
    assert handler.service_calls == [
        (
            "/api/services/light/turn_on",
            {"entity_id": "light.kitchen_ceiling", "brightness_pct": 40},
        )
    ]


def test_skill_reports_an_unknown_device(fake_ha):
    port, _ = fake_ha
    skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})
    response = skill.handle(
        Intent(name="smarthome.set_state", slots={"device": "disco ball", "state": "on"}),
        SkillContext(),
    )
    assert response.success is False
    assert "disco ball" in response.speech


def test_skill_refuses_a_device_it_cannot_switch(fake_ha):
    """A temperature sensor has no on/off, and saying so beats a silent failure."""
    port, _ = fake_ha
    skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})
    response = skill.handle(
        Intent(
            name="smarthome.set_state",
            slots={"device": "outside temperature", "state": "on"},
        ),
        SkillContext(),
    )
    assert response.success is False
    assert "can't switch" in response.speech


def test_skill_without_a_host_is_unavailable_but_does_not_crash():
    skill = SmartHomeSkill({})
    assert skill.available is False
    response = skill.handle(
        Intent(name="smarthome.set_state", slots={"device": "lamp", "state": "on"}),
        SkillContext(),
    )
    assert response.success is False
    assert "config.yaml" in response.speech


# --- MPD ---------------------------------------------------------------------


class FakeMpd:
    """A socket server speaking just enough of the MPD protocol."""

    def __init__(self) -> None:
        self.sock = socket.socket()
        self.sock.bind(("127.0.0.1", 0))
        self.sock.listen(8)
        self.port = self.sock.getsockname()[1]
        self.commands: list[str] = []
        self._stop = threading.Event()
        self.thread = threading.Thread(target=self._serve, daemon=True)
        self.thread.start()

    def _serve(self) -> None:
        while not self._stop.is_set():
            try:
                conn, _ = self.sock.accept()
            except OSError:
                return
            with conn:
                conn.sendall(b"OK MPD 0.23.5\n")
                # Real MPD keeps a connection open for further commands, and a
                # password line precedes the first one, so the fake serves more
                # than one command per connection. When the client disconnects
                # it goes back to accepting rather than shutting down.
                while True:
                    data = b""
                    while not data.endswith(b"\n"):
                        try:
                            chunk = conn.recv(4096)
                        except OSError:
                            chunk = b""
                        if not chunk:
                            break
                        data += chunk
                    if not data.endswith(b"\n"):
                        break
                    command = data.decode().strip()
                    self.commands.append(command)
                    try:
                        conn.sendall(self._reply(command))
                    except OSError:
                        break

    def _reply(self, command: str) -> bytes:
        if command in ("command_list_begin", "command_list_ok_begin"):
            return b""  # MPD replies only once, at the end of the list.
        if command == "command_list_end":
            return b"OK\n"
        if command == "currentsong":
            return (
                b"file: music/blue.flac\n"
                b"Title: So What\n"
                b"Artist: Miles Davis\n"
                b"Album: Kind of Blue\n"
                b"OK\n"
            )
        if command.startswith("search"):
            return b"file: music/blue.flac\nfile: music/freddie.flac\nOK\n"
        if command == "status":
            return b"state: play\nvolume: 70\nOK\n"
        return b"OK\n"

    def close(self) -> None:
        self._stop.set()
        self.sock.close()


@pytest.fixture
def fake_mpd():
    server = FakeMpd()
    yield server
    server.close()


def test_mpd_reads_the_current_track(fake_mpd):
    client = MpdClient(host="127.0.0.1", port=fake_mpd.port)
    track = client.current_track()
    assert track is not None
    assert track.spoken() == "So What by Miles Davis"


def test_mpd_reports_status(fake_mpd):
    client = MpdClient(host="127.0.0.1", port=fake_mpd.port)
    assert client.status()["state"] == "play"


def test_mpd_quotes_a_multi_word_search(fake_mpd):
    client = MpdClient(host="127.0.0.1", port=fake_mpd.port)
    client.search_and_play("Miles Davis", field="artist")
    assert 'search artist "Miles Davis"' in fake_mpd.commands


def test_mpd_refuses_a_public_host():
    with pytest.raises(MpdError, match="local MPD"):
        MpdClient(host="8.8.8.8")


def test_mpd_reports_an_unreachable_daemon():
    # Port 1 on loopback has nothing listening.
    client = MpdClient(host="127.0.0.1", port=1, timeout=0.5)
    assert client.ping() is False
    with pytest.raises(MpdError, match="Could not reach MPD"):
        client.status()


def test_hostname_gets_a_message_that_names_the_actual_problem():
    """'homeassistant.local' is the first thing most users try, so the error
    must say it needs an IP rather than implying the host is untrusted."""
    with pytest.raises(HomeAssistantError, match="is a hostname"):
        HomeAssistantClient(host="homeassistant.local", token=TOKEN)
    with pytest.raises(MpdError, match="is a hostname"):
        MpdClient(host="mpd.local")


# --- Regressions -------------------------------------------------------------


def test_on_off_never_drives_a_lock(fake_ha):
    """'Turn on the front door lock' reads as engaging the lock, but 'on'
    mapped to `unlock`, so the phrase opened the door. Locks are now refused
    for on/off entirely and need an explicit verb."""
    port, handler = fake_ha
    _STATES.append(
        {
            "entity_id": "lock.front_door",
            "state": "locked",
            "attributes": {"friendly_name": "Front Door"},
        }
    )
    try:
        skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})
        response = skill.handle(
            Intent(name="smarthome.set_state", slots={"device": "front door", "state": "on"}),
            SkillContext(),
        )
        assert response.success is False
        assert handler.service_calls == []  # Nothing was called at all.
        assert "lock" in response.speech.lower()
    finally:
        _STATES.pop()


def test_unlock_requires_confirmation(fake_ha):
    """A single misheard word must not open a door."""
    port, handler = fake_ha
    _STATES.append(
        {
            "entity_id": "lock.front_door",
            "state": "locked",
            "attributes": {"friendly_name": "Front Door"},
        }
    )
    try:
        skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})
        intent = Intent(name="smarthome.unlock", slots={"device": "front door"})

        first = skill.handle(intent, SkillContext())
        assert first.success is False
        assert handler.service_calls == []

        second = skill.handle(intent, SkillContext())
        assert second.success is True
        assert handler.service_calls == [
            ("/api/services/lock/unlock", {"entity_id": "lock.front_door"})
        ]
    finally:
        _STATES.pop()


def test_lock_does_not_require_confirmation(fake_ha):
    """Locking only increases security, so it happens immediately."""
    port, handler = fake_ha
    _STATES.append(
        {
            "entity_id": "lock.back_door",
            "state": "unlocked",
            "attributes": {"friendly_name": "Back Door"},
        }
    )
    try:
        skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN})
        response = skill.handle(
            Intent(name="smarthome.lock", slots={"device": "back door"}), SkillContext()
        )
        assert response.success is True
        assert handler.service_calls == [
            ("/api/services/lock/lock", {"entity_id": "lock.back_door"})
        ]
    finally:
        _STATES.pop()


def test_state_queries_do_not_serve_a_stale_snapshot(fake_ha):
    """The cache was invalidated only by this skill's own writes, so a state
    changed from anywhere else was reported wrong indefinitely."""
    port, _ = fake_ha
    skill = SmartHomeSkill({"host": "127.0.0.1", "port": port, "token": TOKEN, "cache_seconds": 0})

    first = skill.handle(
        Intent(name="smarthome.query_state", slots={"device": "kitchen light"}), SkillContext()
    )
    assert "on" in first.speech

    _STATES[0]["state"] = "off"
    try:
        second = skill.handle(
            Intent(name="smarthome.query_state", slots={"device": "kitchen light"}),
            SkillContext(),
        )
        assert "off" in second.speech
    finally:
        _STATES[0]["state"] = "on"


def test_mpd_sends_the_password_before_any_command(fake_mpd):
    """The password was documented but never sent, so a protected MPD refused
    every command with nothing explaining why."""
    client = MpdClient(host="127.0.0.1", port=fake_mpd.port, password="hunter2")
    assert client.status()["state"] == "play"
    assert 'password hunter2' in fake_mpd.commands
    # The password must precede the command it authorises, not follow it.
    assert fake_mpd.commands.index("password hunter2") < fake_mpd.commands.index("status")


def test_mpd_without_a_password_sends_no_password_command(fake_mpd):
    client = MpdClient(host="127.0.0.1", port=fake_mpd.port)
    client.status()
    assert not any(c.startswith("password") for c in fake_mpd.commands)
