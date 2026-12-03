"""End-to-end checks for the Codex hook without a real phone or credentials."""
import hashlib
from contextlib import closing
import json
import os
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "codex-hook.py"


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers["Content-Length"]))
        self.server.received.append((self.path, self.headers.get("Authorization"), json.loads(body)))
        self.send_response(200)
        self.end_headers()

    def log_message(self, *args):
        pass


class HookTest(unittest.TestCase):
    def test_title_identity_and_missing_database_fallback(self):
        with tempfile.TemporaryDirectory() as directory:
            home = Path(directory)
            with closing(sqlite3.connect(home / "state_5.sqlite")) as db, db:
                db.execute("CREATE TABLE threads (id TEXT PRIMARY KEY, name TEXT)")
                db.execute("INSERT INTO threads VALUES (?, ?)", ("session-one", "真实聊天标题"))
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            server.received = []
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                env = dict(os.environ, CODEX_HOME=str(home), DESK_BUDDIES_URL=f"http://127.0.0.1:{server.server_port}",
                           DESK_BUDDIES_TOKEN="test-token", DESK_BUDDIES_ENVIRONMENT_ID="test-environment")
                for session, event in (("session-one", "UserPromptSubmit"), ("session-two", "Stop")):
                    result = subprocess.run([sys.executable, str(SCRIPT)], input=json.dumps({
                        "session_id": session, "hook_event_name": event, "cwd": "/some/path",
                        "prompt": "private prompt", "turn_id": "turn-1"}),
                        text=True, capture_output=True, env=env, timeout=5)
                    self.assertEqual(result.returncode, 0)
                self.assertEqual(len(server.received), 2)
                first, second = (record[2] for record in server.received)
                self.assertEqual(server.received[0][:2], ("/v1/events", "Bearer test-token"))
                self.assertEqual(first["name"], "真实聊天标题")
                self.assertEqual(first["state"], "working")
                self.assertEqual(first["agent_id"], "codex." + hashlib.sha256(b"session-one").hexdigest()[:24])
                self.assertEqual(second["name"], "Codex 聊天")
                self.assertEqual(second["state"], "done")
                self.assertNotEqual(first["agent_id"], second["agent_id"])
                self.assertNotIn("private prompt", json.dumps(first))
            finally:
                server.shutdown()
                server.server_close()
                thread.join()


if __name__ == "__main__":
    unittest.main()
