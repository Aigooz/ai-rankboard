"""Shared URL validation for public links and outbound HTTP fetches.

Public snapshots must never expose credentials or private-network targets.
Outbound fetches additionally resolve the host and reject private, loopback,
link-local, reserved, multicast, and unspecified addresses before connecting.
"""

import asyncio
import ipaddress
import socket
from urllib.parse import urlsplit


class UnsafeUrlError(ValueError):
    """Raised when a URL is not a safe public HTTP(S) target."""


def _is_public_ip(value: str) -> bool:
    try:
        address = ipaddress.ip_address(value)
    except ValueError:
        return False
    if address.version == 6 and address.ipv4_mapped is not None:
        address = address.ipv4_mapped
    return not (
        address.is_private
        or address.is_loopback
        or address.is_link_local
        or address.is_reserved
        or address.is_multicast
        or address.is_unspecified
    )


def public_http_url(value, *, require_https: bool = False) -> str | None:
    """Return a normalized public HTTP(S) URL, or ``None`` when unsafe.

    This is a deterministic syntax/IP-literal check for published links. It
    deliberately does not perform DNS because snapshot parsing must stay local.
    """
    if not isinstance(value, str) or not value.strip():
        return None
    if any(char.isspace() for char in value) or "\\" in value:
        return None
    try:
        parsed = urlsplit(value.strip())
        port = parsed.port
    except ValueError:
        return None
    scheme = parsed.scheme.casefold()
    if scheme not in {"http", "https"}:
        return None
    if require_https and scheme != "https":
        return None
    hostname = parsed.hostname
    if not hostname or parsed.username is not None or parsed.password is not None:
        return None
    if port is not None and not 0 < port < 65536:
        return None
    normalized_host = hostname.casefold().rstrip(".")
    if not normalized_host or normalized_host == "localhost":
        return None
    if normalized_host.endswith(".localhost") or normalized_host.endswith(".local"):
        return None
    try:
        literal = ipaddress.ip_address(normalized_host)
    except ValueError:
        literal = None
    if literal is not None and not _is_public_ip(str(literal)):
        return None
    return parsed.geturl()


async def validate_fetch_url(value: str) -> str:
    """Validate an outbound URL and every address its hostname resolves to."""
    normalized = public_http_url(value)
    if normalized is None:
        raise UnsafeUrlError("fetch target is not a safe public HTTP(S) URL")
    parsed = urlsplit(normalized)
    hostname = parsed.hostname
    port = parsed.port or (443 if parsed.scheme == "https" else 80)
    try:
        literal = ipaddress.ip_address(hostname)
    except ValueError:
        literal = None
    if literal is not None:
        if not _is_public_ip(str(literal)):
            raise UnsafeUrlError("fetch target uses a private IP address")
        return normalized
    try:
        addresses = await asyncio.wait_for(
            asyncio.to_thread(
                socket.getaddrinfo,
                hostname,
                port,
                type=socket.SOCK_STREAM,
            ),
            timeout=5,
        )
    except (OSError, TimeoutError) as exc:
        raise UnsafeUrlError("fetch target hostname could not be resolved") from exc
    if not addresses:
        raise UnsafeUrlError("fetch target hostname has no addresses")
    for address in addresses:
        resolved = address[4][0]
        if not _is_public_ip(resolved):
            raise UnsafeUrlError("fetch target resolves to a private IP address")
    return normalized
