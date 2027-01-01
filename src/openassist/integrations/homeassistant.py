"""Home Assistant client, restricted to a local instance.

OpenAssist never talks to Nabu Casa or any vendor cloud. It talks to a Home
Assistant you run yourself, over your own LAN, using a long-lived access token
you generate. The token is read from the environment.

Only the standard library is used, so installing OpenAssist pulls in no HTTP
stack and there is less third-party code handling your token.
"""

from __future__ import annotations

import json
import urllib.error
import urllib.request
from dataclasses import dataclass
from typing import Any

from openassist.privacy import is_local_address

__all__ = ["HomeAssistantClient", "HomeAssistantError", "Entity"]


class HomeAssistantError(Exception):
    """Raised when Home Assistant cannot be reached or refuses a call."""


@dataclass(frozen=True)
class Entity:
    entity_id: str
    friendly_name: str
    state: str
    domain: str

    @classmethod
    def from_payload(cls, payload: dict[str, Any]) -> Entity:
        entity_id = payload.get("entity_id", "")
        attributes = payload.get("attributes") or {}
        return cls(
            entity_id=entity_id,
            friendly_name=attributes.get("friendly_name") or entity_id,
            state=payload.get("state", "unknown"),
            domain=entity_id.split(".")[0] if "." in entity_id else "",
        )


class HomeAssistantClient:
    """Minimal REST client for a Home Assistant instance on your network."""

    def __init__(self, host: str, token: str, port: int = 8123, timeout: float = 5.0) -> None:
        if not host:
            raise HomeAssistantError("No Home Assistant host configured.")
        if not token:
            raise HomeAssistantError(
                "No Home Assistant token. Set OPENASSIST_HA_TOKEN in your environment."
            )
        if not is_local_address(host):
            # Distinguish the two reasons, because "homeassistant.local" is the
            # default name Home Assistant advertises and is the likeliest value
            # a user will try first.
            looks_like_a_name = any(c.isalpha() for c in host)
            if looks_like_a_name:
                raise HomeAssistantError(
                    f"'{host}' is a hostname, and OpenAssist needs a literal IP address. "
                    "Resolving a name would itself be a lookup off this device. "
                    "Use the address your router lists for Home Assistant, "
                    "such as 192.168.1.40."
                )
            raise HomeAssistantError(
                f"Refusing to use '{host}': it is not an address on your own network. "
                "OpenAssist connects only to a Home Assistant you run yourself. "
                "Use its LAN IP address, such as 192.168.1.40."
            )

        self.base_url = f"http://{host}:{port}/api"
        self._token = token
        self.timeout = timeout

    def _request(self, path: str, payload: dict[str, Any] | None = None) -> Any:
        url = f"{self.base_url}{path}"
        data = json.dumps(payload).encode("utf-8") if payload is not None else None
        request = urllib.request.Request(
            url,
            data=data,
            method="POST" if data is not None else "GET",
            headers={
                "Authorization": f"Bearer {self._token}",
                "Content-Type": "application/json",
            },
        )
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                body = response.read().decode("utf-8")
        except urllib.error.HTTPError as exc:
            if exc.code == 401:
                raise HomeAssistantError(
                    "Home Assistant rejected the token. Generate a new long-lived "
                    "access token and update OPENASSIST_HA_TOKEN."
                ) from exc
            raise HomeAssistantError(f"Home Assistant returned HTTP {exc.code}.") from exc
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            raise HomeAssistantError(
                f"Could not reach Home Assistant at {self.base_url}. Is it running?"
            ) from exc

        return json.loads(body) if body.strip() else None

    def ping(self) -> bool:
        """True if the instance answers and accepts the token."""
        try:
            self._request("/")
            return True
        except HomeAssistantError:
            return False

    def entities(self) -> list[Entity]:
        payload = self._request("/states") or []
        return [Entity.from_payload(item) for item in payload]

    def call_service(self, domain: str, service: str, entity_id: str, **fields: Any) -> None:
        self._request(
            f"/services/{domain}/{service}",
            {"entity_id": entity_id, **fields},
        )
