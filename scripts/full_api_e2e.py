#!/usr/bin/env python3
"""Isolated end-to-end API acceptance test for the three-role workflow."""

from __future__ import annotations

import argparse
import base64
import hashlib
import hmac
import json
import os
import sys
import time
from pathlib import Path

import requests


class CheckFailure(RuntimeError):
    pass


def b64url(value: bytes) -> str:
    return base64.urlsafe_b64encode(value).rstrip(b"=").decode("ascii")


def make_token(secret: str, user_id: int, username: str, role: str) -> str:
    now = int(time.time())
    header = b64url(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode())
    payload = b64url(json.dumps({
        "userId": user_id,
        "username": username,
        "role": role,
        "sub": username,
        "iat": now,
        "exp": now + 7200,
    }, separators=(",", ":"), ensure_ascii=False).encode())
    signature = b64url(hmac.new(secret.encode(), f"{header}.{payload}".encode(), hashlib.sha256).digest())
    return f"{header}.{payload}.{signature}"


class Api:
    def __init__(self, base_url: str, secret: str):
        self.base = base_url.rstrip("/")
        self.secret = secret
        self.tokens: dict[str, str] = {}
        self.passed: list[str] = []

    def set_identity(self, name: str, user_id: int, role: str) -> None:
        self.tokens[name] = make_token(self.secret, user_id, name, role)

    def request(self, identity: str | None, method: str, path: str, **kwargs) -> requests.Response:
        headers = dict(kwargs.pop("headers", {}))
        if identity:
            headers["Authorization"] = f"Bearer {self.tokens[identity]}"
        return requests.request(method, self.base + path, headers=headers, timeout=20, **kwargs)

    @staticmethod
    def body(response: requests.Response):
        try:
            return response.json()
        except ValueError:
            return None

    def ok(self, identity: str | None, method: str, path: str, label: str, **kwargs):
        response = self.request(identity, method, path, **kwargs)
        body = self.body(response)
        if response.status_code != 200 or (isinstance(body, dict) and body.get("code") != 200):
            raise CheckFailure(f"{label}: expected success, got HTTP {response.status_code}: {response.text[:500]}")
        self.passed.append(label)
        return body.get("data") if isinstance(body, dict) else response.content

    def denied(self, identity: str, method: str, path: str, label: str, **kwargs):
        response = self.request(identity, method, path, **kwargs)
        body = self.body(response)
        code = body.get("code") if isinstance(body, dict) else None
        if response.status_code != 403 and code != 403:
            raise CheckFailure(f"{label}: expected 403, got HTTP {response.status_code}: {response.text[:500]}")
        self.passed.append(label)

    def rejected(self, identity: str, method: str, path: str, label: str, **kwargs):
        response = self.request(identity, method, path, **kwargs)
        body = self.body(response)
        code = body.get("code") if isinstance(body, dict) else None
        if response.status_code == 200 and code == 200:
            raise CheckFailure(f"{label}: request unexpectedly succeeded")
        self.passed.append(label)


def find(items, key, value):
    for item in items:
        if item.get(key) == value:
            return item
    raise CheckFailure(f"Could not find {key}={value!r} in response")


def run(base_url: str, secret: str, artifact_dir: Path) -> list[str]:
    api = Api(base_url, secret)
    health = api.ok(None, "GET", "/api/health", "health endpoint")
    if health.get("hj212Port") != 15213:
        raise CheckFailure(f"unexpected isolated HJ212 port: {health}")

    # The isolated database is empty; the public registration creates user id 1.
    api.set_identity("e2e_admin", 1, "admin")
    current = api.ok("e2e_admin", "GET", "/api/auth/me", "admin JWT authentication")
    if current.get("role") != "admin":
        raise CheckFailure(f"admin identity mismatch: {current}")

    member_specs = [
        ("e2e_analyst", "E2E数据分析", "数据分析人员", "analyst"),
        ("e2e_worker1", "E2E执行人甲", "运维工程师", "user"),
        ("e2e_worker2", "E2E执行人乙", "运维工程师", "user"),
    ]
    for username, real_name, position, _ in member_specs:
        api.ok("e2e_admin", "POST", "/api/member", f"create member {username}", json={
            "name": real_name, "position": position, "username": username, "password": "E2e123456!"
        })
    members = api.ok("e2e_admin", "GET", "/api/member/all", "list members")
    by_username = {item[0]: find(members, "name", item[1]) for item in member_specs}
    for username, _, _, role in member_specs:
        api.set_identity(username, by_username[username]["userId"], role)

    api.ok("e2e_admin", "POST", "/api/project", "create project", json={
        "name": "E2E项目", "manager": "E2E主管", "status": "active", "memberIds": []
    })
    project = find(api.ok("e2e_admin", "GET", "/api/project/list?size=100", "list projects")["records"],
                   "name", "E2E项目")
    worker1 = by_username["e2e_worker1"]
    worker2 = by_username["e2e_worker2"]

    station_payloads = [
        {"name": "E2E站点甲", "location": "测试区甲", "projectId": project["id"],
         "engineerIds": [worker1["id"]], "primaryEngineerId": worker1["id"]},
        {"name": "E2E站点乙", "location": "测试区乙", "projectId": project["id"],
         "engineerIds": [worker2["id"]], "primaryEngineerId": worker2["id"]},
        {"name": "E2E站点多人", "location": "测试区丙", "projectId": project["id"],
         "engineerIds": [worker1["id"], worker2["id"]]},
        {"name": "E2E站点单人", "location": "测试区丁", "projectId": project["id"],
         "engineerIds": [worker2["id"]]},
    ]
    for payload in station_payloads:
        api.ok("e2e_admin", "POST", "/api/station", f"create {payload['name']}", json=payload)
    stations = api.ok("e2e_admin", "GET", "/api/station/all", "list stations")
    station1 = find(stations, "name", "E2E站点甲")
    station2 = find(stations, "name", "E2E站点乙")
    station_multi = find(stations, "name", "E2E站点多人")
    station_single = find(stations, "name", "E2E站点单人")

    def create_device(name, mn, station, engineer_ids=None, primary=None):
        return api.ok("e2e_admin", "POST", "/api/device", f"create {name}", json={
            "name": name, "mn": mn, "type": "water", "monitoringMode": "surface_water",
            "waterBodyType": "river", "stationId": station["id"], "status": "offline",
            "engineerIds": engineer_ids or [], "primaryEngineerId": primary,
        })

    device1 = create_device("E2E设备甲", "e2e001", station1, [worker1["id"]], worker1["id"])
    device2 = create_device("E2E设备乙", "e2e002", station2, [worker2["id"]], worker2["id"])
    device_multi = create_device("E2E设备多人", "e2e003", station_multi)
    device_single = create_device("E2E设备单人", "e2e004", station_single)

    # Analyst is globally readable but cannot mutate master data.
    api.ok("e2e_analyst", "GET", "/api/project/list?size=100", "analyst reads projects")
    api.ok("e2e_analyst", "GET", "/api/device/all", "analyst reads all devices")
    api.denied("e2e_analyst", "POST", "/api/project", "analyst cannot create project",
               json={"name": "forbidden"})
    api.denied("e2e_analyst", "PUT", f"/api/device/{device1['id']}", "analyst cannot edit device",
               json={"name": "forbidden"})
    api.denied("e2e_analyst", "DELETE", f"/api/device/{device1['id']}", "analyst cannot delete device")

    # A worker sees the station assignment plus direct device assignments, never the other worker's scope.
    visible_stations = api.ok("e2e_worker1", "GET", "/api/station/all", "worker station scope")
    if {s["id"] for s in visible_stations} != {station1["id"], station_multi["id"]}:
        raise CheckFailure(f"worker station scope mismatch: {visible_stations}")
    visible_devices = api.ok("e2e_worker1", "GET", "/api/device/all", "worker device scope")
    visible_ids = {d["id"] for d in visible_devices}
    if device1["id"] not in visible_ids or device2["id"] in visible_ids:
        raise CheckFailure(f"worker device scope mismatch: {visible_devices}")
    api.denied("e2e_worker1", "GET", f"/api/device/{device2['id']}", "worker cannot read foreign device")
    api.denied("e2e_worker1", "GET", f"/api/station/{station2['id']}", "worker cannot read foreign station")

    def create_task(identity, label, **fields):
        payload = {"type": "repair", "title": label, "content": "自动化验收", **fields}
        return api.ok(identity, "POST", "/api/task", f"create task: {label}", json=payload)["id"]

    task_primary = create_task("e2e_admin", "设备主负责人优先", deviceId=device1["id"])
    task = api.ok("e2e_admin", "GET", f"/api/task/{task_primary}", "read primary-owner task")
    if task["assigneeId"] != worker1["userId"]:
        raise CheckFailure(f"device primary owner was not selected: {task}")

    task_station = create_task("e2e_admin", "站点负责人回退", deviceId=device_single["id"])
    task = api.ok("e2e_admin", "GET", f"/api/task/{task_station}", "read station-fallback task")
    if task["assigneeId"] != worker2["userId"]:
        raise CheckFailure(f"single station owner was not selected: {task}")
    api.rejected("e2e_admin", "POST", "/api/task", "ambiguous owner requires explicit assignee", json={
        "type": "repair", "title": "多人无主负责人", "deviceId": device_multi["id"]
    })

    analyst_task = create_task("e2e_analyst", "分析人员创建维保", type="maintenance",
                               deviceId=device2["id"], assigneeId=worker2["userId"],
                               frequency="monthly", nextExecuteAt="2099-01-01T00:00:00")
    analyst_created = api.ok("e2e_admin", "GET", f"/api/task/{analyst_task}", "read analyst task")
    if analyst_created["creatorId"] != by_username["e2e_analyst"]["userId"]:
        raise CheckFailure(f"analyst creator was not preserved: {analyst_created}")
    api.denied("e2e_analyst", "POST", f"/api/task/{task_primary}/approve",
               "analyst cannot approve", json={"action": "approved"})
    api.denied("e2e_analyst", "POST", f"/api/task/{task_primary}/execute",
               "analyst cannot execute", data={"content": "forbidden"})
    api.denied("e2e_analyst", "DELETE", f"/api/task/{task_primary}", "analyst cannot delete task")

    self_task = create_task("e2e_worker1", "执行人自助报修", deviceId=device1["id"])
    self_task_data = api.ok("e2e_worker1", "GET", f"/api/task/{self_task}", "worker reads own task")
    if self_task_data["assigneeId"] != worker1["userId"]:
        raise CheckFailure(f"worker task was not assigned to self: {self_task_data}")
    api.denied("e2e_worker1", "POST", "/api/task", "worker cannot create maintenance",
               json={"type": "maintenance", "title": "forbidden", "deviceId": device1["id"]})
    api.denied("e2e_worker1", "POST", "/api/task", "worker cannot assign another user",
               json={"type": "repair", "title": "forbidden", "deviceId": device1["id"],
                     "assigneeId": worker2["userId"]})
    api.denied("e2e_worker1", "POST", "/api/task", "worker cannot create out-of-scope repair",
               json={"type": "repair", "title": "forbidden", "deviceId": device2["id"]})
    api.denied("e2e_worker1", "GET", f"/api/task/{analyst_task}", "worker cannot read foreign task")
    api.denied("e2e_worker1", "DELETE", f"/api/task/{self_task}", "worker cannot delete task")

    # Repair approval, execution with attachment, download, export and completion.
    api.rejected("e2e_admin", "POST", f"/api/task/{task_primary}/approve", "invalid approval action rejected",
                 json={"action": "invalid"})
    api.ok("e2e_admin", "POST", f"/api/task/{task_primary}/approve", "admin approves repair",
           json={"action": "approved", "reason": "验收通过"})
    api.denied("e2e_worker2", "POST", f"/api/task/{task_primary}/execute",
               "other worker cannot execute task", data={"content": "forbidden"})
    artifact_dir.mkdir(parents=True, exist_ok=True)
    attachment = artifact_dir / "execution-proof.txt"
    attachment.write_text("isolated e2e evidence\n", encoding="utf-8")
    with attachment.open("rb") as stream:
        api.ok("e2e_worker1", "POST", f"/api/task/{task_primary}/execute", "assignee executes repair",
               data={"content": "完成检修", "actionTaken": "更换耗材", "result": "恢复正常", "restored": "1"},
               files={"files": (attachment.name, stream, "text/plain")})
    attachments = api.ok("e2e_analyst", "GET", f"/api/task/{task_primary}/attachments",
                         "analyst reads task attachments")
    if not attachments:
        raise CheckFailure("execution attachment was not saved")
    attachment_id = attachments[0]["id"]
    downloaded = api.request("e2e_analyst", "GET", f"/api/task/attachment/{attachment_id}/download")
    if downloaded.status_code != 200 or downloaded.content != attachment.read_bytes():
        raise CheckFailure(f"analyst attachment download failed: HTTP {downloaded.status_code}")
    api.passed.append("analyst downloads task attachment")
    api.denied("e2e_worker2", "GET", f"/api/task/attachment/{attachment_id}/download",
               "foreign worker cannot download attachment")
    exported = api.request("e2e_analyst", "GET", f"/api/task/{task_primary}/export")
    if exported.status_code != 200 or len(exported.content) < 1000:
        raise CheckFailure(f"task export failed: HTTP {exported.status_code}, {len(exported.content)} bytes")
    (artifact_dir / "task-export.docx").write_bytes(exported.content)
    api.passed.append("analyst exports task report")
    api.ok("e2e_admin", "POST", f"/api/task/{task_primary}/complete-repair",
           "admin completes repair", data={"actualPrice": "88.5"})
    completed = api.ok("e2e_admin", "GET", f"/api/task/{task_primary}", "read completed repair")
    if completed["status"] != "completed":
        raise CheckFailure(f"repair was not completed: {completed}")

    rejected_task = create_task("e2e_worker1", "驳回重提流程", deviceId=device1["id"])
    api.ok("e2e_admin", "POST", f"/api/task/{rejected_task}/approve", "admin rejects repair",
           json={"action": "rejected", "reason": "补充说明"})
    api.ok("e2e_worker1", "POST", f"/api/task/{rejected_task}/resubmit", "assignee resubmits repair",
           data={"content": "已补充说明"})
    resubmitted = api.ok("e2e_worker1", "GET", f"/api/task/{rejected_task}", "read resubmitted repair")
    if resubmitted["status"] != "pending":
        raise CheckFailure(f"resubmitted task status mismatch: {resubmitted}")
    api.rejected("e2e_worker1", "POST", f"/api/task/{rejected_task}/resubmit",
                 "duplicate resubmit rejected", data={"content": "重复提交"})

    api.rejected("e2e_admin", "DELETE", f"/api/member/{worker1['id']}",
                 "member with responsibilities cannot be deleted")
    disposable = create_task("e2e_admin", "管理员删除测试", deviceId=device2["id"],
                             assigneeId=worker2["userId"])
    api.ok("e2e_admin", "DELETE", f"/api/task/{disposable}", "admin deletes task")
    api.rejected("e2e_admin", "GET", f"/api/task/{disposable}", "deleted task is absent")

    # Certificate upload/download and role enforcement.
    certificate_file = artifact_dir / "certificate.png"
    certificate_file.write_bytes(base64.b64decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="))
    with certificate_file.open("rb") as stream:
        certificate = api.ok("e2e_admin", "POST", f"/api/device/{device1['id']}/certificate",
                             "admin uploads certificate",
                             data={"certificateType": "metrology_verification",
                                   "certificateNo": "E2E-CERT-001", "issuingOrganization": "E2E测试机构",
                                   "issuedAt": "2026-07-20", "validFrom": "2026-07-20",
                                   "expiresAt": "2027-07-20", "result": "pass"},
                             files={"file": ("certificate.png", stream, "image/png")})
    api.denied("e2e_analyst", "POST", f"/api/device/{device1['id']}/certificate",
               "analyst cannot upload certificate", files={"file": ("x.png", b"x", "image/png")})
    cert_download = api.request("e2e_worker1", "GET", f"/api/device/certificate/{certificate['id']}/download")
    if cert_download.status_code != 200:
        raise CheckFailure(f"responsible worker certificate download failed: {cert_download.status_code}")
    api.passed.append("responsible worker downloads certificate")
    api.denied("e2e_worker2", "GET", f"/api/device/certificate/{certificate['id']}/download",
               "foreign worker cannot download certificate")

    return api.passed


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", default="http://127.0.0.1:18082")
    parser.add_argument("--jwt-secret", default=os.environ.get("JWT_SECRET"))
    parser.add_argument("--artifact-dir", type=Path, default=Path("target/e2e-artifacts"))
    args = parser.parse_args()
    if not args.jwt_secret:
        parser.error("--jwt-secret or JWT_SECRET is required")
    try:
        passed = run(args.base_url, args.jwt_secret, args.artifact_dir)
    except (CheckFailure, requests.RequestException) as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1
    for index, label in enumerate(passed, 1):
        print(f"PASS {index:02d}: {label}")
    print(f"SUMMARY: {len(passed)} checks passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
