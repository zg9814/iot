#!/usr/bin/env python3
"""Short isolated HJ212 concurrency smoke test."""

from __future__ import annotations

import argparse
import concurrent.futures
import datetime as dt
import os
import socket
import time

from full_api_e2e import Api


def crc16(data: bytes) -> int:
    crc = 0xFFFF
    for value in data:
        crc = (crc >> 8) ^ value
        for _ in range(8):
            crc = ((crc >> 1) ^ 0xA001) if crc & 1 else crc >> 1
    return crc & 0xFFFF


def frame(body: str) -> bytes:
    payload = body.encode("gbk")
    return b"##" + f"{len(payload):04d}".encode() + payload + f"{crc16(payload):04X}\r\n".encode()


def send_device(host: str, port: int, mn: str, messages: int, started: dt.datetime,
                wait_response: bool, hold_seconds: float) -> tuple[str, int]:
    packets = []
    for index in range(messages):
        timestamp = started + dt.timedelta(seconds=index)
        qn = timestamp.strftime("%Y%m%d%H%M%S") + f"{index:03d}"
        data_time = timestamp.strftime("%Y%m%d%H%M%S")
        value = 5.0 + index / 10
        flag = 5 if wait_response else 4
        body = (f"QN={qn};ST=32;CN=2011;PW=123456;MN={mn};Flag={flag};"
                f"CP=&&DataTime={data_time};w01018-Rtd={value:.2f},w01018-Flag=N&&")
        packets.append(frame(body))
    with socket.create_connection((host, port), timeout=10) as connection:
        connection.sendall(b"".join(packets))
        if wait_response:
            connection.settimeout(30)
            responses = b""
            while responses.count(b"\r\n") < messages:
                chunk = connection.recv(4096)
                if not chunk:
                    break
                responses += chunk
            response_count = responses.count(b"\r\n")
            if response_count < messages:
                raise RuntimeError(f"{mn} received only {response_count} responses")
        if hold_seconds > 0:
            time.sleep(hold_seconds)
    return mn, len(packets)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--api", default="http://127.0.0.1:18082")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=15213)
    parser.add_argument("--devices", type=int, default=50)
    parser.add_argument("--messages", type=int, default=10)
    parser.add_argument("--concurrency", type=int, default=50)
    parser.add_argument("--wait-response", action="store_true")
    parser.add_argument("--hold-seconds", type=float, default=0)
    parser.add_argument("--jwt-secret", default=os.environ.get("JWT_SECRET"))
    args = parser.parse_args()
    if not args.jwt_secret:
        parser.error("--jwt-secret or JWT_SECRET is required")

    api = Api(args.api, args.jwt_secret)
    api.set_identity("admin", 1, "admin")
    stations = api.ok("admin", "GET", "/api/station/all", "load-test station lookup")
    station_id = stations[0]["id"]
    existing = {item["mn"]: item for item in api.ok("admin", "GET", "/api/device/all", "device lookup")}
    devices = []
    for index in range(1, args.devices + 1):
        mn = f"load{index:03d}"
        device = existing.get(mn)
        if device is None:
            device = api.ok("admin", "POST", "/api/device", f"create {mn}", json={
                "name": f"负载设备{index:03d}", "mn": mn, "type": "water",
                "monitoringMode": "surface_water", "waterBodyType": "river",
                "stationId": station_id, "status": "offline", "engineerIds": [],
            })
        devices.append(device)

    baseline = {}
    for device in devices:
        result = api.ok("admin", "GET",
                        f"/api/device/{device['id']}/history?dataType=realtime&page=1&size=1",
                        f"baseline {device['mn']}")
        baseline[device["mn"]] = result["total"]

    started_at = dt.datetime.now().replace(microsecond=0)
    started = time.perf_counter()
    health_before = api.ok(None, "GET", "/api/health", "health before load")
    rejected_before = health_before.get("hj212RejectedConnections", 0)
    peak_connections = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.concurrency) as executor:
        futures = [executor.submit(send_device, args.host, args.port, device["mn"], args.messages,
                                   started_at, args.wait_response, args.hold_seconds)
                   for device in devices]
        while not all(future.done() for future in futures):
            health = api.ok(None, "GET", "/api/health", "health during load")
            peak_connections = max(peak_connections, health.get("hj212ActiveConnections", 0))
            time.sleep(0.1)
        sent = sum(future.result()[1] for future in futures)
    send_seconds = time.perf_counter() - started

    expected = args.devices * args.messages
    received = 0
    deadline = time.time() + 45
    per_device = {}
    while time.time() < deadline:
        received = 0
        per_device.clear()
        for device in devices:
            result = api.ok("admin", "GET",
                            f"/api/device/{device['id']}/history?dataType=realtime&page=1&size=1",
                            f"history {device['mn']}")
            delta = result["total"] - baseline[device["mn"]]
            per_device[device["mn"]] = delta
            received += delta
        if received >= expected:
            break
        time.sleep(1)
    missing = {mn: count for mn, count in per_device.items() if count < args.messages}
    online = api.ok("admin", "GET", "/api/device/all", "online status lookup")
    load_online = sum(1 for item in online if item["mn"].startswith("load") and item.get("status") == "online")
    health_after = api.ok(None, "GET", "/api/health", "health after load")
    rejected_delta = health_after.get("hj212RejectedConnections", 0) - rejected_before
    print(f"devices={args.devices}")
    print(f"messages_per_device={args.messages}")
    print(f"concurrency={args.concurrency}")
    print(f"sent={sent}")
    print(f"received={received}")
    print(f"missing={expected - received}")
    print(f"online_devices={load_online}")
    print(f"peak_connections={peak_connections}")
    print(f"rejected_connections={rejected_delta}")
    print(f"send_seconds={send_seconds:.3f}")
    print(f"send_rate={sent / send_seconds:.1f}_packets_per_second")
    if missing:
        print(f"incomplete_devices={missing}")
        return 1
    if args.hold_seconds > 0 and peak_connections < args.devices:
        print("not_all_connections_were_online_simultaneously")
        return 1
    if rejected_delta:
        print("connections_were_rejected")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
