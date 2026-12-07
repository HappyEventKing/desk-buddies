#!/usr/bin/env python3
"""Send an AI state directly to the phone; no resident process or external dependency."""
import argparse
import json
import os
import sys
import urllib.error
import urllib.request
import uuid

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--url", required=True, help="Phone base URL, e.g. http://192.168.1.80:8765")
parser.add_argument("--agent", required=True, help="Unique AI/session ID")
parser.add_argument("--environment-id", help="Stable ID shared by chats from one computer/runtime")
parser.add_argument("--environment-name", help="Suggested computer/runtime name; editable in the phone app")
parser.add_argument("--name", help="Chat/session display name")
parser.add_argument("--state", required=True, choices=["idle", "working", "waiting", "done", "error", "interrupted", "ended", "offline"])
parser.add_argument("--emotion", choices=["neutral", "focused", "curious", "happy", "confused", "sleepy"])
parser.add_argument("--task", default="")
parser.add_argument("--message", default="")
parser.add_argument("--task-id", default="")
parser.add_argument("--lease", type=int, default=86400, help="Seconds until offline (minimum effective delay: 86400)")
args = parser.parse_args()
token = os.environ.get("DESK_BUDDIES_TOKEN")
if not token:
    parser.error("Set DESK_BUDDIES_TOKEN to the pairing key shown on the phone")
payload = dict(agent_id=args.agent, state=args.state, task=args.task, message=args.message,
               task_id=args.task_id, lease_seconds=args.lease, event_id=str(uuid.uuid4()))
if args.name:
    payload["name"] = args.name
if args.environment_id:
    payload["environment_id"] = args.environment_id
if args.environment_name:
    payload["environment_name"] = args.environment_name
if args.emotion:
    payload["emotion"] = args.emotion
request = urllib.request.Request(args.url.rstrip("/") + "/v1/events",
    data=json.dumps(payload, ensure_ascii=False).encode(),
    headers={"Content-Type": "application/json", "Authorization": "Bearer " + token})
try:
    with urllib.request.urlopen(request, timeout=6) as response:
        print(response.read().decode())
except (urllib.error.URLError, OSError) as e:
    print("Could not update companion: " + str(e), file=sys.stderr)
    sys.exit(1)
