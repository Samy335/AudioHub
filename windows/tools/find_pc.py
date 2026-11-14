#!/usr/bin/env python3
"""Look for Audio Hub on the local network, the same way the Android app does.

Usage:  python find_pc.py [target-address]
Without an argument it broadcasts on the local network. Needs only the Python standard library.
"""
import socket
import sys
import time

PORT = 5531
REQUEST = b"BAH-DISCOVER1"


def scan(target: str = "255.255.255.255", seconds: float = 1.8) -> dict:
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
    sock.settimeout(0.25)

    found = {}
    end = time.monotonic() + seconds
    next_send = 0.0
    while time.monotonic() < end:
        if time.monotonic() >= next_send:
            sock.sendto(REQUEST, (target, PORT))
            next_send = time.monotonic() + 0.5
        try:
            data, (address, _) = sock.recvfrom(256)
        except socket.timeout:
            continue
        parts = data.decode("utf-8", "replace").split("|")
        if len(parts) >= 3 and parts[0] == "BAH-HERE1":
            found[address] = parts[1]
    sock.close()
    return found


if __name__ == "__main__":
    pcs = scan(sys.argv[1] if len(sys.argv) > 1 else "255.255.255.255")
    if not pcs:
        print("No PC found. Is Audio Hub running with Start receiving pressed?")
    for address, name in pcs.items():
        print(f"Found {name} at {address}")
