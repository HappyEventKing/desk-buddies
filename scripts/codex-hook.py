#!/usr/bin/env python3
"""Best-effort Codex lifecycle reporter; never sends prompt or answer text."""
import hashlib
from contextlib import closing
import json
import os
import platform
import re
import socket
import sqlite3
from pathlib import Path
import sys
import urllib.request


def main():
    try:
        event = json.load(sys.stdin)
        states = {"UserPromptSubmit": ("working", "正在处理任务"),
                  "Stop": ("done", "本轮已结束"),
                  "PermissionRequest": ("waiting", "需要你确认"),
                  "Interrupt": ("idle", "任务已中断")}
        state, message = states[event["hook_event_name"]]
        session = str(event["session_id"])
        identity = hashlib.sha256(session.encode()).hexdigest()[:24]
        host = socket.gethostname() or platform.node() or "computer"
        runtime = platform.system().lower() or "unknown"
        configured_environment_id = os.environ.get("DESK_BUDDIES_ENVIRONMENT_ID", "")
        environment_id = configured_environment_id
        if environment_id and not re.fullmatch(r"[A-Za-z0-9_.:-]{1,64}", environment_id):
            environment_id = "configured." + hashlib.sha256(environment_id.encode()).hexdigest()[:24]
        if not environment_id:
            environment_id = "codex." + hashlib.sha256((runtime + ":" + host).encode()).hexdigest()[:20]
        environment_name = (os.environ.get("DESK_BUDDIES_ENVIRONMENT_NAME") or (host + " · Codex"))[:48]
        # Read only the saved chat name, never the prompt or conversation history.
        chat_title = ""
        try:
            db_path = Path(os.environ.get("CODEX_HOME") or (Path.home() / ".codex")) / "state_5.sqlite"
            with closing(sqlite3.connect(db_path.as_uri() + "?mode=ro", uri=True, timeout=0.2)) as db:
                row = db.execute("SELECT name FROM threads WHERE id = ?", (session,)).fetchone()
                if row and row[0]:
                    chat_title = " ".join(str(row[0]).split())
        except (OSError, sqlite3.Error, ValueError):
            pass
        session_name = (chat_title or "Codex 聊天")[:48]
        body = json.dumps({"agent_id": "codex." + identity, "environment_id": environment_id,
                           "environment_name": environment_name, "name": session_name, "state": state,
                           "message": message, "task_id": str(event.get("turn_id", ""))[:100],
                           "lease_seconds": 3600}, ensure_ascii=False).encode()
        url = os.environ["DESK_BUDDIES_URL"].rstrip("/") + "/v1/events"
        request = urllib.request.Request(url, data=body, headers={"Content-Type": "application/json",
                         "Authorization": "Bearer " + os.environ["DESK_BUDDIES_TOKEN"]})
        with urllib.request.urlopen(request, timeout=1):
            pass
    except Exception:
        pass  # A missing phone must never prevent Codex from working.


if __name__ == "__main__":
    main()
