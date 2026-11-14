#!/usr/bin/env python3
"""Talk to Audio Hub's volume mixer from the command line (the same protocol the Android app uses).

Usage:
  python mixer_client.py <pc-address> [--code 123456]  show the mixer once (code only the first time)
  python mixer_client.py <pc-address> volume <id> <0-100>
  python mixer_client.py <pc-address> mute <id> <on|off>
Use the id "master" for the main volume. App ids are shown in the list (for example "chrome").
Needs only the Python standard library.
"""
import json
import socket
import sys

import hubauth

PORT = 5532


def main() -> None:
    argv, code = hubauth.take_code(sys.argv)
    if len(argv) < 2:
        sys.exit(__doc__)
    host = argv[1]
    sock = hubauth.connect(host, PORT, code)
    reader = sock.makefile("r", encoding="utf-8")

    if len(argv) >= 5 and argv[2] == "volume":
        command = {"cmd": "volume", "id": argv[3], "value": float(argv[4]) / 100.0}
    elif len(argv) >= 5 and argv[2] == "mute":
        command = {"cmd": "mute", "id": argv[3], "value": argv[4].lower() in ("on", "true", "1", "yes")}
    else:
        command = None

    if command:
        sock.sendall((json.dumps(command) + "\n").encode("utf-8"))
        reader.readline()          # a state update that may still show the old value
        reader.readline()          # the next one shows the change

    state = json.loads(reader.readline())
    if state.get("type") != "state":
        sys.exit(f"PC reported: {state}")

    master = state["master"]
    print(f"Output: {state.get('device')}")
    print(f"  master        {master['volume'] * 100:5.0f}%  {'MUTED' if master['mute'] else ''}")
    for app in state["apps"]:
        flags = ("MUTED " if app["mute"] else "") + ("playing" if app["active"] else "")
        print(f"  {app['id']:<13} {app['volume'] * 100:5.0f}%  {app['name']}  {flags}")
    sock.close()


if __name__ == "__main__":
    main()
