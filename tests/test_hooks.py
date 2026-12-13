"""Contract tests for the standalone adapters, including their real subprocess wire format."""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer

SCRIPT = Path(__file__).resolve().parents[1] / 'scripts/agent-hook.py'
spec = importlib.util.spec_from_file_location('agent_hook', SCRIPT)
hook = importlib.util.module_from_spec(spec)
spec.loader.exec_module(hook)


class HookTest(unittest.TestCase):
    def test_transition_matrix(self):
        cases = [
            ('codex', 'UserPromptSubmit', {}, 'working'), ('codex', 'PermissionRequest', {}, 'waiting'),
            ('codex', 'Interrupt', {}, 'interrupted'), ('codex', 'Stop', {}, 'done'),
            ('claude', 'StopFailure', {}, 'error'), ('claude', 'Elicitation', {}, 'waiting'),
            ('claude', 'Notification', {'notification_type': 'agent_needs_input'}, 'waiting'),
            ('hermes', 'pre_llm_call', {}, 'working'), ('hermes', 'on_human_input_request', {}, 'waiting'),
            ('hermes', 'on_human_input_resolved', {}, 'working'),
            ('hermes', 'on_session_end', {'extra': {'completed': True, 'interrupted': False}}, 'done'),
            ('hermes', 'on_session_end', {'extra': {'completed': False, 'interrupted': True}}, 'interrupted'),
            ('hermes', 'on_session_end', {'extra': {'completed': False, 'interrupted': False}}, 'error'),
        ]
        for agent, event, more, state in cases:
            with self.subTest(agent=agent, event=event, more=more):
                self.assertEqual(hook.transition(agent, dict(hook_event_name=event, **more))[0], state)
        self.assertIsNone(hook.transition('hermes', {'hook_event_name': 'on_session_end'}))
        self.assertIsNone(hook.transition('claude', {'hook_event_name': 'Notification', 'notification_type': 'idle_prompt'}))
        self.assertEqual(hook.transition('codex', {'hook_event_name': 'SessionStart', 'source': 'compact'})[2], 'activity')

    def test_identity_and_privacy(self):
        env = {'DESK_BUDDIES_ENVIRONMENT_ID': 'work', 'DESK_BUDDIES_ENVIRONMENT_NAME': 'Laptop'}
        event = {'session_id': 'session-one', 'hook_event_name': 'UserPromptSubmit',
                 'cwd': r'C:\\workspace\\demo', 'prompt': 'SECRET USER PROMPT', 'tool_input': {'command': 'SECRET'}}
        a = hook.payload('codex', event, env)
        b = hook.payload('codex', dict(event, session_id='session-two'), env)
        c = hook.payload('claude', event, env)
        self.assertNotEqual(a['agent_id'], b['agent_id'])
        self.assertNotEqual(a['agent_id'], c['agent_id'])
        self.assertEqual(a['environment_id'], b['environment_id'])
        self.assertEqual(c['name'].split(' · ')[0], 'demo')
        self.assertNotIn('SECRET', json.dumps(a))
        self.assertEqual(a['agent_id'], 'codex.' + hashlib.sha256(b'session-one').hexdigest()[:24])
        self.assertIsNone(hook.payload('hermes', {'hook_event_name': 'on_human_input_request'}, env))

    def test_task_and_safe_activity_labels(self):
        event = {
            'session_id': 'search-session', 'hook_event_name': 'UserPromptSubmit',
            'prompt': '查找 /home/user/project/motion_control_launcher 并修复 token=private-value',
        }
        start = hook.payload('codex', event, {})
        self.assertEqual(start['task'], '查找 [路径] 并修复 token=[已隐藏]')
        self.assertNotIn('/home/', json.dumps(start))
        activity = hook.payload('codex', {
            'session_id': 'search-session', 'hook_event_name': 'PreToolUse',
            'tool_name': 'terminal',
            'tool_input': {'command': 'rg motion_control_launcher /home/user/project'},
        }, {})
        self.assertEqual(activity['message'], '正在搜索 motion_control_launcher [路径]')
        self.assertNotIn('/home/', json.dumps(activity))
        hermes = hook.payload('hermes', {
            'session_id': 'hermes-session', 'hook_event_name': 'pre_llm_call',
            'extra': {'user_message': '整理测试报告'},
        }, {})
        self.assertEqual(hermes['task'], '整理测试报告')

    def test_subprocess_http(self):
        received = []
        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                received.append((self.path, self.headers.get('Authorization'), json.loads(self.rfile.read(int(self.headers['Content-Length'])))))
                self.send_response(200); self.end_headers(); self.wfile.write(b'{}')
            def log_message(self, *args): pass
        server = HTTPServer(('127.0.0.1', 0), Handler)
        thread = threading.Thread(target=server.serve_forever, daemon=True); thread.start()
        try:
            env = dict(os.environ, DESK_BUDDIES_URL='http://127.0.0.1:%d' % server.server_port,
                       DESK_BUDDIES_TOKEN='test-token')
            event = {'hook_event_name': 'on_session_end', 'session_id': 'example',
                     'extra': {'completed': True, 'interrupted': False, 'assistant_response': 'SECRET'}}
            proc = subprocess.run([sys.executable, str(SCRIPT), '--agent', 'hermes'], input=json.dumps(event),
                                  capture_output=True, text=True, env=env, timeout=5, check=True)
            self.assertEqual(proc.stdout, '')
            self.assertEqual(received[0][0:2], ('/v1/events', 'Bearer test-token'))
            self.assertEqual(received[0][2]['state'], 'done')
            self.assertNotIn('SECRET', json.dumps(received))
        finally:
            server.shutdown(); server.server_close(); thread.join()

    def test_saved_codex_title(self):
        with tempfile.TemporaryDirectory() as directory:
            with sqlite3.connect(Path(directory) / 'state_5.sqlite') as db:
                db.execute('CREATE TABLE threads (id TEXT PRIMARY KEY, name TEXT)')
                db.execute('INSERT INTO threads VALUES (?, ?)', ('chat-1', '聊天名称'))
            event = {'hook_event_name': 'UserPromptSubmit', 'session_id': 'chat-1'}
            self.assertEqual(hook.payload('codex', event, {'CODEX_HOME': directory})['name'], '聊天名称')
            event['session_id'] = 'unknown'
            self.assertEqual(hook.payload('codex', event, {'CODEX_HOME': directory})['name'], 'Codex 聊天')


if __name__ == '__main__': unittest.main(verbosity=2)
