"""Smart home control through a local Home Assistant instance.

Device naming is resolved by fuzzy matching spoken names against the friendly
names Home Assistant already knows, so you do not maintain a second list of
your own devices. "turn off the kitchen light" finds `light.kitchen_ceiling`
if that entity is named "Kitchen Ceiling".
"""

from __future__ import annotations

import difflib
import os
import time
from typing import Any

from openassist.integrations.homeassistant import (
    Entity,
    HomeAssistantClient,
    HomeAssistantError,
)
from openassist.nlu.base import Intent
from openassist.skills.base import BaseSkill, Response, SkillContext, intent_handler

__all__ = ["SmartHomeSkill"]

# Domains that must never be driven by a plain on/off phrase, because the
# mapping is ambiguous in a way that fails dangerously. "Turn on the front
# door lock" reads as engaging the lock, but "on" would map to `unlock`.
# Locks are handled by their own intents with explicit verbs instead.
_GUARDED_DOMAINS = frozenset({"lock"})

# Which Home Assistant service carries out an on/off request, per domain.
_ONOFF_SERVICES: dict[str, tuple[str, str]] = {
    "light": ("turn_on", "turn_off"),
    "switch": ("turn_on", "turn_off"),
    "fan": ("turn_on", "turn_off"),
    "media_player": ("turn_on", "turn_off"),
    "climate": ("turn_on", "turn_off"),
    "cover": ("open_cover", "close_cover"),
    "input_boolean": ("turn_on", "turn_off"),
    "scene": ("turn_on", "turn_on"),
    "script": ("turn_on", "turn_on"),
}


class SmartHomeSkill(BaseSkill):
    name = "smarthome"

    def __init__(self, options: dict[str, Any] | None = None) -> None:
        options = options or {}
        host = options.get("host", "")
        port = int(options.get("port", 8123))
        token = options.get("token") or os.environ.get("OPENASSIST_HA_TOKEN", "")

        self._client: HomeAssistantClient | None = None
        self._entity_cache: list[Entity] = []
        self._cache_expires_at = 0.0
        # Entity names change rarely, but states change constantly and from
        # outside this process, so a long cache makes "is the light on" lie.
        self._cache_ttl = float(options.get("cache_seconds", 5))
        self._pending_unlock: str | None = None

        if not host:
            self.available = False
            self.unavailable_reason = (
                "Smart home control is not set up. Add your Home Assistant address "
                "under skills.smarthome.host in config.yaml."
            )
            return

        try:
            self._client = HomeAssistantClient(host=host, token=token, port=port)
        except HomeAssistantError as exc:
            self.available = False
            self.unavailable_reason = str(exc)

    def intents(self) -> dict[str, list[str]]:
        return {
            "smarthome.set_state": [
                "turn {state:onoff} (the) {device:text}",
                "switch {state:onoff} (the) {device:text}",
                "{state:onoff} (the) {device:text}",
                "turn (the) {device:text} {state:onoff}",
                "switch (the) {device:text} {state:onoff}",
            ],
            "smarthome.set_brightness": [
                "set (the) {device:text} to {level:percent}",
                "dim (the) {device:text} to {level:percent}",
                "set (the) {device:text} brightness to {level:percent}",
            ],
            "smarthome.query_state": [
                "is (the) {device:text} on",
                "what is (the) {device:text} set to",
                "check (the) {device:text}",
            ],
            "smarthome.lock": [
                "lock (the) {device:text}",
                "secure (the) {device:text}",
            ],
            "smarthome.unlock": [
                "unlock (the) {device:text}",
            ],
            "smarthome.list_devices": [
                "what devices do i have",
                "list (my) devices",
                "what can you control",
            ],
        }

    def _invalidate_cache(self) -> None:
        self._entity_cache = []
        self._cache_expires_at = 0.0

    def _entities(self, refresh: bool = False) -> list[Entity]:
        if self._client is None:
            return []
        if refresh or not self._entity_cache or time.monotonic() >= self._cache_expires_at:
            self._entity_cache = self._client.entities()
            self._cache_expires_at = time.monotonic() + self._cache_ttl
        return self._entity_cache

    def _find(self, spoken_name: str) -> Entity | None:
        """Match a spoken device name to an entity by closest friendly name."""
        entities = self._entities()
        if not entities:
            return None

        target = spoken_name.strip().lower()
        by_name = {e.friendly_name.lower(): e for e in entities}

        if target in by_name:
            return by_name[target]

        # Substring containment handles "kitchen light" vs "Kitchen Light Ceiling".
        contains = [e for name, e in by_name.items() if target in name or name in target]
        if len(contains) == 1:
            return contains[0]
        if contains:
            # Prefer the shortest name, which is usually the least specific device.
            return min(contains, key=lambda e: len(e.friendly_name))

        close = difflib.get_close_matches(target, list(by_name), n=1, cutoff=0.7)
        return by_name[close[0]] if close else None

    @intent_handler("smarthome.set_state")
    def _set_state(self, intent: Intent, context: SkillContext) -> Response:
        device_name = str(intent.require("device"))
        state = str(intent.require("state"))

        try:
            entity = self._find(device_name)
        except HomeAssistantError as exc:
            return Response.error(str(exc))

        if entity is None:
            return Response.error(f"I couldn't find a device called {device_name}.")

        if entity.domain in _GUARDED_DOMAINS:
            return Response.error(
                f"Say 'lock {entity.friendly_name}' or 'unlock {entity.friendly_name}'. "
                "I don't act on on and off for locks, because which one you meant "
                "is too easy to get wrong."
            )

        services = _ONOFF_SERVICES.get(entity.domain)
        if services is None:
            return Response.error(f"I can't switch {entity.friendly_name} on or off.")

        service = services[0] if state == "on" else services[1]
        try:
            assert self._client is not None
            self._client.call_service(entity.domain, service, entity.entity_id)
        except HomeAssistantError as exc:
            return Response.error(str(exc))

        self._invalidate_cache()  # State changed; next query re-reads.
        return Response(
            speech=f"{entity.friendly_name} {state}.",
            data={"entity_id": entity.entity_id, "state": state},
        )

    @intent_handler("smarthome.set_brightness")
    def _set_brightness(self, intent: Intent, context: SkillContext) -> Response:
        device_name = str(intent.require("device"))
        level = int(intent.require("level"))

        try:
            entity = self._find(device_name)
        except HomeAssistantError as exc:
            return Response.error(str(exc))

        if entity is None:
            return Response.error(f"I couldn't find a device called {device_name}.")

        try:
            assert self._client is not None
            if entity.domain == "light":
                self._client.call_service(
                    "light", "turn_on", entity.entity_id, brightness_pct=level
                )
            elif entity.domain == "media_player":
                self._client.call_service(
                    "media_player", "volume_set", entity.entity_id, volume_level=level / 100
                )
            elif entity.domain == "cover":
                self._client.call_service(
                    "cover", "set_cover_position", entity.entity_id, position=level
                )
            else:
                return Response.error(f"I can't set a level on {entity.friendly_name}.")
        except HomeAssistantError as exc:
            return Response.error(str(exc))

        self._invalidate_cache()
        return Response(speech=f"{entity.friendly_name} set to {level} percent.")

    @intent_handler("smarthome.query_state")
    def _query_state(self, intent: Intent, context: SkillContext) -> Response:
        device_name = str(intent.require("device"))
        try:
            entity = self._find(device_name)
        except HomeAssistantError as exc:
            return Response.error(str(exc))

        if entity is None:
            return Response.error(f"I couldn't find a device called {device_name}.")
        return Response(speech=f"{entity.friendly_name} is {entity.state}.")

    @intent_handler("smarthome.lock")
    def _lock(self, intent: Intent, context: SkillContext) -> Response:
        return self._call_lock_service(str(intent.require("device")), "lock")

    @intent_handler("smarthome.unlock")
    def _unlock(self, intent: Intent, context: SkillContext) -> Response:
        """Unlocking is the one action here that reduces security, so it is
        confirmed. A misheard word should not open a door."""
        device_name = str(intent.require("device"))
        try:
            entity = self._find(device_name)
        except HomeAssistantError as exc:
            return Response.error(str(exc))
        if entity is None:
            return Response.error(f"I couldn't find a device called {device_name}.")

        if not self._confirm_unlock(entity.entity_id):
            return Response(
                speech=f"Say 'yes unlock {entity.friendly_name}' to confirm.",
                success=False,
                data={"awaiting_confirmation": entity.entity_id},
            )
        return self._call_lock_service(device_name, "unlock")

    def _confirm_unlock(self, entity_id: str) -> bool:
        """True once the same unlock has been asked for twice in a row.

        Deliberately simple: a follow-up turn mechanism belongs in the
        pipeline, and until that exists, asking twice is better than opening
        a door on one misheard word.
        """
        confirmed = self._pending_unlock == entity_id
        self._pending_unlock = None if confirmed else entity_id
        return confirmed

    def _call_lock_service(self, device_name: str, action: str) -> Response:
        try:
            entity = self._find(device_name)
        except HomeAssistantError as exc:
            return Response.error(str(exc))
        if entity is None:
            return Response.error(f"I couldn't find a device called {device_name}.")
        if entity.domain != "lock":
            return Response.error(f"{entity.friendly_name} is not a lock.")

        try:
            assert self._client is not None
            self._client.call_service("lock", action, entity.entity_id)
        except HomeAssistantError as exc:
            return Response.error(str(exc))

        self._invalidate_cache()
        return Response(
            speech=f"{entity.friendly_name} {action}ed.",
            data={"entity_id": entity.entity_id, "action": action},
        )

    @intent_handler("smarthome.list_devices")
    def _list_devices(self, intent: Intent, context: SkillContext) -> Response:
        try:
            entities = self._entities(refresh=True)
        except HomeAssistantError as exc:
            return Response.error(str(exc))

        controllable = [e for e in entities if e.domain in _ONOFF_SERVICES]
        if not controllable:
            return Response(speech="I can't see any controllable devices.")

        names = sorted(e.friendly_name for e in controllable)
        preview = ", ".join(names[:8])
        extra = f", and {len(names) - 8} more" if len(names) > 8 else ""
        return Response(
            speech=f"You have {len(names)} devices: {preview}{extra}.",
            display="\n".join(names),
        )
