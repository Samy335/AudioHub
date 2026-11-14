"""Pairing handshake for Audio Hub (the same one the Android app uses). Standard library only.

First time:  add  --code 123456  (the code shown in the Wi-Fi tab on the PC). The key is then saved in
~/.audiohub_tools.json and later runs need no code.
"""
import hmac
import hashlib
import json
import os
import socket

STORE = os.path.join(os.path.expanduser("~"), ".audiohub_tools.json")


def _load() -> dict:
    try:
        with open(STORE, encoding="utf-8") as f:
            return json.load(f)
    except (OSError, ValueError):
        return {}


def _save(data: dict) -> None:
    with open(STORE, "w", encoding="utf-8") as f:
        json.dump(data, f)


def _read(sock: socket.socket, count: int) -> bytes:
    data = b""
    while len(data) < count:
        part = sock.recv(count - len(data))
        if not part:
            raise ConnectionError("PC closed the connection")
        data += part
    return data


def _mac(key: bytes, data: bytes) -> bytes:
    return hmac.new(key, data, hashlib.sha256).digest()


def _read_name(sock: socket.socket) -> str:
    return _read(sock, _read(sock, 1)[0]).decode("utf-8", "replace")


def connect(host: str, port: int, code: str | None = None, name: str = "Python tool") -> socket.socket:
    """Opens an authenticated connection. Pairs first when a code is given."""
    data = _load()
    entry = data.get("pc", {}).get(host)
    if entry is None:
        entry = {}
    device_id = bytes.fromhex(data["id"]) if "id" in data else os.urandom(16)
    data["id"] = device_id.hex()

    sock = socket.create_connection((host, port), timeout=5)
    sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    server_nonce = _read(sock, 16)

    if code:
        digits = "".join(c for c in code if c.isdigit()).encode("ascii")
        client_nonce = os.urandom(16)
        raw_name = name.encode("utf-8")[:40]
        proof = _mac(digits, b"BAH-PAIR" + server_nonce + client_nonce + device_id)
        sock.sendall(b"\x02" + device_id + bytes([len(raw_name)]) + raw_name + client_nonce + proof)
        status = _read(sock, 1)[0]
        if status == 2:
            raise SystemExit("The PC has no valid code. Press NEW CODE in its Wi-Fi tab.")
        if status != 1:
            raise SystemExit("Wrong code.")
        _read_name(sock)
        key = _mac(digits, b"BAH-KEY" + server_nonce + client_nonce + device_id)
        data.setdefault("pc", {})[host] = {"key": key.hex()}
        _save(data)
        sock.close()
        # Pairing connections end here; open a fresh one with the new key.
        return connect(host, port)

    if "key" not in entry:
        raise SystemExit("Not paired with this PC. Run again with --code <code shown on the PC>.")
    key = bytes.fromhex(entry["key"])
    proof = _mac(key, b"BAH-AUTH" + server_nonce + device_id)
    sock.sendall(b"\x01" + device_id + proof)
    if _read(sock, 1)[0] != 1:
        data.get("pc", {}).pop(host, None)
        _save(data)
        raise SystemExit("The PC refused this device. Pair again with --code.")
    _read_name(sock)
    return sock


def take_code(argv: list) -> tuple:
    """Removes '--code X' from argv and returns (argv, code)."""
    if "--code" in argv:
        i = argv.index("--code")
        code = argv[i + 1] if i + 1 < len(argv) else None
        return argv[:i] + argv[i + 2:], code
    return argv, None
