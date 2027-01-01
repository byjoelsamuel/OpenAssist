"""Network egress guard.

OpenAssist speaks only to the user's own machine and their own LAN. This module
makes that a runtime guarantee rather than a promise in a README: it patches
`socket.socket.connect` so any attempt to reach an address outside the allowed
set raises `EgressBlocked`.

The guard is deliberately strict and deliberately small. It is easier to audit
50 lines than to trust a dependency tree.
"""

from __future__ import annotations

import ipaddress
import socket
from collections.abc import Iterable

__all__ = ["EgressBlocked", "NetworkGuard", "is_local_address"]


class EgressBlocked(RuntimeError):
    """Raised when code attempts to contact a host outside the allowed set."""


def is_local_address(host: str) -> bool:
    """True if `host` is loopback, link-local, or RFC1918 private space.

    Hostnames that are not bare IP addresses are rejected, because resolving
    them would itself be a DNS query to the outside world.
    """
    try:
        addr = ipaddress.ip_address(host)
    except ValueError:
        return False
    return addr.is_loopback or addr.is_private or addr.is_link_local


class NetworkGuard:
    """Process-wide egress filter.

    Usage::

        guard = NetworkGuard(allow_hosts=["192.168.1.40"])
        guard.install()

    Once installed, a connection to anything not loopback, not private, and not
    explicitly allowed raises `EgressBlocked`.
    """

    def __init__(self, allow_hosts: Iterable[str] = (), allow_private: bool = True) -> None:
        self.allow_hosts = {h.strip() for h in allow_hosts if h.strip()}
        self.allow_private = allow_private
        self._originals: dict[str, object] = {}

    def permits(self, host: str) -> bool:
        if host in self.allow_hosts:
            return True
        return bool(self.allow_private and is_local_address(host))

    def install(self) -> None:
        """Patch the socket methods that open a TCP connection. Idempotent.

        Both `connect` and `connect_ex` are patched: they perform the same
        connection, and guarding only the first leaves an equivalent route
        wide open.
        """
        if self._originals:
            return

        guard = self

        def make_guarded(original, name):  # type: ignore[no-untyped-def]
            def guarded(sock, address):  # type: ignore[no-untyped-def]
                # AF_UNIX and friends pass a path string, not a (host, port).
                if isinstance(address, tuple) and address:
                    host = str(address[0])
                    if not guard.permits(host):
                        raise EgressBlocked(
                            f"OpenAssist blocked a connection to {host}. "
                            "This build talks only to your own device and LAN. "
                            "If this is a service on your network, add its IP to "
                            "privacy.allow_hosts in config.yaml."
                        )
                return original(sock, address)

            guarded.__name__ = name
            return guarded

        for name in ("connect", "connect_ex"):
            original = getattr(socket.socket, name)
            self._originals[name] = original
            setattr(socket.socket, name, make_guarded(original, name))

    def uninstall(self) -> None:
        """Restore the original methods. Used by tests and on shutdown."""
        for name, original in self._originals.items():
            setattr(socket.socket, name, original)
        self._originals.clear()

    @property
    def installed(self) -> bool:
        return bool(self._originals)
