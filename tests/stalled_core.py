#!/usr/bin/env python3
"""Loopback-only stand-in for Engine.launch. Never opens an outbound socket."""
import json
from pathlib import Path
import socket
import sys
import time


def read_exact(conn, count):
    data = conn.recv(count, socket.MSG_WAITALL)
    if len(data) != count:
        raise EOFError()
    return data


def stall(conn):
    # Drain until the probe closes the socket. The server never advances this phase.
    try:
        while conn.recv(4096):
            pass
    except ConnectionResetError:
        pass


with (Path(sys.argv[2]) / "config.yaml").open() as config:
    port = json.load(config)["socks-port"]

with socket.socket() as listener:
    listener.bind(("127.0.0.1", port))
    listener.listen()
    listener.settimeout(20)
    for phase in ("startup", "local", "connect", "tls", "slow_connect", "slow_tls"):
        with listener.accept()[0] as conn:
            conn.settimeout(15)
            if read_exact(conn, 3) != bytes([5, 1, 2]):
                raise ValueError("Unexpected greeting")
            if phase == "local":
                stall(conn)
                continue
            conn.sendall(bytes([5, 2]))
            read_exact(conn, 1)
            for _ in range(2):
                read_exact(conn, read_exact(conn, 1)[0])
            conn.sendall(bytes([1, 0]))
            if phase == "startup":
                continue
            if read_exact(conn, 4) != bytes([5, 1, 0, 3]):
                raise ValueError("Unexpected request")
            read_exact(conn, read_exact(conn, 1)[0] + 2)
            if phase == "slow_connect":
                # Partial SOCKS reply. A second fragment must not restart the budget.
                conn.sendall(bytes([5, 0, 0, 1]))
                time.sleep(5)
                conn.sendall(bytes(2))
            if phase in ("tls", "slow_tls"):
                conn.sendall(bytes([5, 0, 0, 1]) + bytes(6))
            if phase == "slow_tls":
                # Leave a handshake record header incomplete across two TCP writes.
                read_exact(conn, 5)
                conn.sendall(bytes([22, 3]))
                time.sleep(5)
                conn.sendall(bytes([3, 0]))
            stall(conn)
