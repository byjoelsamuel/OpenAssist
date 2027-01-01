"""The egress guard. This test is the privacy claim.

If it ever fails, the README's promise is false and the build should not ship.
"""

import socket

import pytest

from openassist.privacy import EgressBlocked, NetworkGuard, is_local_address


@pytest.mark.parametrize(
    "host",
    ["127.0.0.1", "192.168.1.40", "10.0.0.5", "172.16.0.1", "169.254.1.1", "::1"],
)
def test_local_addresses_are_recognised(host):
    assert is_local_address(host) is True


@pytest.mark.parametrize("host", ["8.8.8.8", "1.1.1.1", "93.184.216.34"])
def test_public_addresses_are_not_local(host):
    assert is_local_address(host) is False


def test_hostnames_are_not_local():
    """A name would need DNS to resolve, which is itself an outside call."""
    assert is_local_address("example.com") is False
    assert is_local_address("api.openai.com") is False


@pytest.fixture
def guard():
    g = NetworkGuard()
    g.install()
    yield g
    g.uninstall()


def test_public_connection_is_blocked(guard):
    sock = socket.socket()
    try:
        with pytest.raises(EgressBlocked):
            sock.connect(("8.8.8.8", 53))
    finally:
        sock.close()


def test_loopback_connection_is_permitted(guard):
    """Permitted by the guard. It still fails to connect, which is fine:
    we assert the guard did not raise, not that something is listening."""
    sock = socket.socket()
    sock.settimeout(0.1)
    try:
        with pytest.raises((ConnectionRefusedError, OSError, TimeoutError)):
            sock.connect(("127.0.0.1", 9))
    finally:
        sock.close()


def test_explicitly_allowed_host_is_permitted():
    g = NetworkGuard(allow_hosts=["203.0.113.5"], allow_private=False)
    assert g.permits("203.0.113.5") is True
    assert g.permits("203.0.113.6") is False


def test_guard_can_forbid_private_network_too():
    g = NetworkGuard(allow_private=False)
    assert g.permits("192.168.1.40") is False


def test_install_is_idempotent():
    g = NetworkGuard()
    original = socket.socket.connect
    g.install()
    patched = socket.socket.connect
    g.install()
    assert socket.socket.connect is patched
    g.uninstall()
    assert socket.socket.connect is original


def test_connect_ex_is_guarded_too(guard):
    """connect_ex opens the same TCP connection, so guarding only connect
    leaves an equivalent route open."""
    sock = socket.socket()
    try:
        with pytest.raises(EgressBlocked):
            sock.connect_ex(("8.8.8.8", 53))
    finally:
        sock.close()


def test_uninstall_fully_restores_the_socket_layer():
    """A second Assistant in one process used to nest its patch over the
    first, so the wrapper was never removed."""
    original_connect = socket.socket.connect
    original_connect_ex = socket.socket.connect_ex

    first = NetworkGuard()
    first.install()
    second = NetworkGuard()
    second.install()
    second.uninstall()
    first.uninstall()

    assert socket.socket.connect is original_connect
    assert socket.socket.connect_ex is original_connect_ex
