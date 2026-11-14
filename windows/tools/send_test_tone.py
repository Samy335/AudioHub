#!/usr/bin/env python3
"""Send a test tone to Audio Hub's Wi-Fi receiver, to check the whole pipeline works.

Usage:  python send_test_tone.py <pc-ip-address> [seconds] [--code 123456]
The code (from the PC's Wi-Fi tab) is only needed the first time.
Needs only the Python standard library.
"""
import math
import socket
import struct
import sys
import time

import hubauth

PORT = 5530
RATE = 48000
CHANNELS = 2
CHUNK_FRAMES = 960  # 20 ms


def main() -> None:
    args, code = hubauth.take_code(sys.argv)
    if len(args) < 2:
        sys.exit("Usage: python send_test_tone.py <pc-ip-address> [seconds] [--code 123456]")
    host = args[1]
    seconds = float(args[2]) if len(args) > 2 else 5.0

    sock = hubauth.connect(host, PORT, code)

    # Header: magic, sample rate, channels, bits per sample (little-endian)
    sock.sendall(struct.pack("<4sihh", b"BAH1", RATE, CHANNELS, 16))

    frame = 0
    start = time.monotonic()
    total_chunks = int(seconds * RATE / CHUNK_FRAMES)
    for n in range(total_chunks):
        samples = bytearray()
        for _ in range(CHUNK_FRAMES):
            value = int(0.3 * 32767 * math.sin(2 * math.pi * 440 * frame / RATE))
            samples += struct.pack("<hh", value, value)
            frame += 1
        sock.sendall(samples)

        # Pace the sending in real time (20 ms per chunk)
        delay = start + (n + 1) * CHUNK_FRAMES / RATE - time.monotonic()
        if delay > 0:
            time.sleep(delay)

    sock.close()
    print(f"Sent {seconds:.1f}s of 440 Hz tone to {host}:{PORT}")


if __name__ == "__main__":
    main()
