"""Opt-in integration tests against an installed debug APK. Creates/removes only unique test agents."""
import concurrent.futures
import json
import os
import subprocess
import sys
import unittest
import urllib.error
import urllib.request
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path

ADB = os.environ.get("ADB", os.path.expanduser("~/.local/share/android-tools/platform-tools/adb"))
SERIAL = os.environ.get("ANDROID_SERIAL", "IFOJFYT4MFS4Z9VK")
BASE = "http://127.0.0.1:18765"


class DeviceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        subprocess.run([ADB, "-s", SERIAL, "forward", "tcp:18765", "tcp:8765"], check=True, capture_output=True)
        prefs = subprocess.check_output([ADB, "-s", SERIAL, "shell", "run-as", "local.deskbuddies", "cat", "shared_prefs/companion.xml"])
        cls.token = next(e.text for e in ET.fromstring(prefs) if e.attrib.get("name") == "token")
        cls.prefix = "test_" + uuid.uuid4().hex[:8] + "_"
        cls.created = set()

    @classmethod
    def request(cls, path, value=None, *, authorized=True, headers=None, raw=None):
        h = {"Content-Type": "application/json"}
        if authorized:
            h["Authorization"] = "Bearer " + cls.token
        h.update(headers or {})
        body = json.dumps(value).encode() if value is not None else raw
        req = urllib.request.Request(BASE + path, data=body, headers=h)
        try:
            with urllib.request.urlopen(req, timeout=6) as r:
                data = r.read()
                return r.status, json.loads(data) if data else None
        except urllib.error.HTTPError as e:
            with e:
                return e.code, json.loads(e.read())

    @classmethod
    def agent_id(cls, suffix):
        agent = cls.prefix + suffix
        cls.created.add(agent)
        return agent

    @classmethod
    def tearDownClass(cls):
        for agent in cls.created:
            cls.request("/v1/remove", {"agent_id": agent})
        subprocess.run([ADB, "-s", SERIAL, "forward", "--remove", "tcp:18765"], check=True, capture_output=True)

    def test_authentication_and_origin(self):
        self.assertEqual(self.request("/health", authorized=False)[0], 200)
        self.assertEqual(self.request("/v1/agents", authorized=False)[0], 401)
        self.assertEqual(self.request("/v1/agents", headers={"Authorization": "Bearer wrong"})[0], 401)
        self.assertEqual(self.request("/v1/agents", headers={"Origin": "https://example.com"})[0], 403)

    def test_validation_and_retry(self):
        aid = self.agent_id("retry")
        event = dict(agent_id=aid, name="测试伙伴", state="working", emotion="curious", message="你好，桌面！", event_id="one")
        self.assertTrue(self.request("/v1/events", event)[1]["applied"])
        event["state"] = "done"
        self.assertFalse(self.request("/v1/events", event)[1]["applied"])
        _, data = self.request("/v1/agents")
        saved = next(a for a in data["agents"] if a["agent_id"] == aid)
        self.assertEqual(saved["state"], "working")
        self.assertEqual(saved["message"], "你好，桌面！")
        for field, bad in [("state", "bogus"), ("emotion", "bogus"), ("name", 123), ("lease_seconds", 29),
                           ("lease_seconds", 86401), ("lease_seconds", 30.5), ("message", "x" * 601)]:
            with self.subTest(field=field, value=str(bad)[:20]):
                invalid = dict(event, event_id="two")
                invalid[field] = bad
                self.assertEqual(self.request("/v1/events", invalid)[0], 400)
        self.assertEqual(self.request("/v1/events", raw=b"not json")[0], 400)
        self.assertEqual(self.request("/v1/events", raw=b"x" * 17000)[0], 413)
        self.assertEqual(self.request("/v1/events", event, headers={"Content-Type": "text/plain"})[0], 415)

    def test_concurrent_agents(self):
        ids = [self.agent_id("parallel" + str(i)) for i in range(8)]
        def publish(item):
            i, agent = item
            return self.request("/v1/events", dict(agent_id=agent, state="waiting" if i % 2 else "working", task="任务 " + str(i)))
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(publish, enumerate(ids)))
        self.assertTrue(all(r[0] == 200 for r in results))
        agents = {a["agent_id"]: a for a in self.request("/v1/agents")[1]["agents"]}
        for i, agent in enumerate(ids):
            self.assertEqual(agents[agent]["task"], "任务 " + str(i))
        self.assertEqual(self.request("/v1/remove", {"agent_id": ids[0]})[0], 200)
        self.assertNotIn(ids[0], [a["agent_id"] for a in self.request("/v1/agents")[1]["agents"]])

    def test_activity_does_not_clear_waiting(self):
        aid = self.agent_id("waiting")
        self.assertTrue(self.request("/v1/events", dict(agent_id=aid, state="waiting"))[1]["applied"])
        result = self.request("/v1/events", dict(agent_id=aid, state="working", event_kind="activity"))[1]
        self.assertFalse(result["applied"])
        agent = next(a for a in self.request("/v1/agents")[1]["agents"] if a["agent_id"] == aid)
        self.assertEqual(agent["state"], "waiting")
        self.assertTrue(self.request("/v1/events", dict(agent_id=aid, state="working", event_kind="state"))[1]["applied"])
        self.assertEqual(self.request("/v1/events", dict(agent_id=aid, state="working", event_kind="invalid"))[0], 400)
        for state in ("interrupted", "ended"):
            self.assertTrue(self.request("/v1/events", dict(agent_id=aid, state=state))[1]["applied"])
            agent = next(a for a in self.request("/v1/agents")[1]["agents"] if a["agent_id"] == aid)
            self.assertEqual(agent["effective_state"], state)

    def test_adapter_events_reach_phone(self):
        import hashlib
        script = Path(__file__).resolve().parents[1] / "scripts" / "agent-hook.py"
        env = dict(os.environ, DESK_BUDDIES_URL=BASE, DESK_BUDDIES_TOKEN=self.token,
                   DESK_BUDDIES_ENVIRONMENT_ID=self.prefix + "env")
        cases = [("codex", "UserPromptSubmit", {}, "working"),
                 ("claude", "PermissionRequest", {}, "waiting"),
                 ("hermes", "on_session_end", {"extra": {"completed": True}}, "done")]
        ids = []
        for agent, event, extra, expected in cases:
            session = self.prefix + agent
            aid = agent + "." + hashlib.sha256(session.encode()).hexdigest()[:24]
            self.created.add(aid); ids.append(aid)
            value = dict(hook_event_name=event, session_id=session, **extra)
            subprocess.run([sys.executable, str(script), "--agent", agent], input=json.dumps(value),
                           text=True, env=env, check=True, timeout=5)
            data = self.request("/v1/agents")[1]["agents"]
            saved = next(item for item in data if item["agent_id"] == aid)
            self.assertEqual(saved["state"], expected)
            self.assertEqual(saved["environment_id"], env["DESK_BUDDIES_ENVIRONMENT_ID"])
        self.assertEqual(len(set(ids)), 3)

    def test_mcp_lifecycle_and_tools(self):
        def rpc(method, params=None, request_id=1):
            body = dict(jsonrpc="2.0", method=method)
            if request_id is not None:
                body["id"] = request_id
            if params is not None:
                body["params"] = params
            return self.request("/mcp", body, headers={"Accept": "application/json, text/event-stream"})
        code, initialized = rpc("initialize", dict(protocolVersion="2025-06-18", capabilities={}, clientInfo=dict(name="test", version="1")))
        self.assertEqual(code, 200)
        self.assertEqual(initialized["result"]["protocolVersion"], "2025-06-18")
        self.assertEqual(rpc("notifications/initialized", request_id=None), (202, None))
        tools = rpc("tools/list")[1]["result"]["tools"]
        self.assertEqual({t["name"] for t in tools}, {"publish_state", "list_companions", "remove_companion"})
        agent = self.agent_id("mcp")
        result = rpc("tools/call", dict(name="publish_state", arguments=dict(agent_id=agent, state="done", message="MCP 已连接")))[1]
        self.assertFalse(result["result"]["isError"])
        self.assertIn(agent, rpc("tools/call", dict(name="list_companions"))[1]["result"]["content"][0]["text"])
        bad = rpc("tools/call", dict(name="publish_state", arguments=dict(agent_id=agent, state="bad")))[1]
        self.assertTrue(bad["result"]["isError"])
        self.assertEqual(rpc("unknown")[1]["error"]["code"], -32601)
        self.assertEqual(self.request("/mcp")[0], 405)
        self.assertEqual(self.request("/mcp", {"foo": 1})[1]["error"]["code"], -32600)


if __name__ == "__main__":
    unittest.main(verbosity=2)
