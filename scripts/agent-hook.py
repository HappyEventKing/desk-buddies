#!/usr/bin/env python3
"""Map Codex, Claude Code or Hermes shell hooks to Desk Buddies HTTP events.

Send short, filtered task and activity labels. Never send full prompts, commands,
tool results, or conversation history. Fail open: never block the agent.
"""
import argparse
import hashlib
from contextlib import closing
import json
import os
from pathlib import Path
import platform
import re
import socket
import sqlite3
import sys
import urllib.request


def _clean_text(value, limit=96):
    """Return a compact display label without paths, newlines, or credentials."""
    if not isinstance(value, str):
        return ''
    value = re.sub(r'\s+', ' ', value).strip()
    value = re.sub(r'(?i)\bsecret\b', '[已隐藏]', value)
    def hide_secret(match):
        label = match.group(1).strip()
        separator = match.group(2) or ''
        if label.lower().strip() == 'bearer':
            return '[已隐藏]'
        return label + separator + '[已隐藏]'
    value = re.sub(r'(?i)\b(bearer|token|password|passwd|secret|api[_ -]?key)\b'
                   r'(\s*[:=]\s*|\s+[^\s,;]*)?[^\s,;]*', hide_secret, value)
    value = re.sub(r'(?<!\w)(?:[A-Za-z]:)?[/\\](?:[^\s"\']+)', '[路径]', value)
    return value[:limit].rstrip()


def _prompt_text(data, extra):
    value = data.get('prompt')
    if value is None:
        value = extra.get('user_message')
    if isinstance(value, list):
        value = ' '.join(part.get('text', '') for part in value if isinstance(part, dict))
    return _clean_text(value, 120)


def _tool_label(data, extra):
    tool = str(data.get('tool_name') or '').lower()
    raw = data.get('tool_input')
    if not isinstance(raw, dict):
        raw = {}
    command = _clean_text(raw.get('command') or raw.get('query') or raw.get('pattern') or '', 64)
    search_command = re.sub(r'^(?:rg|grep|find|ripgrep)\s+(?:-[A-Za-z]+\s+)*', '', command, flags=re.I)
    if any(word in tool for word in ('search', 'grep', 'find', 'rg')) or any(word in command.lower() for word in ('grep ', 'rg ', 'find ', 'ripgrep')):
        return '正在搜索' + ((' ' + search_command) if search_command else '')
    if any(word in tool for word in ('read', 'cat', 'open', 'list')):
        return '正在读取文件'
    if any(word in tool for word in ('patch', 'edit', 'write', 'create', 'delete')):
        return '正在修改文件'
    if tool == 'terminal' or 'command' in raw:
        return '正在执行命令'
    if tool:
        return '正在使用 ' + _clean_text(str(data.get('tool_name')), 36)
    return '正在处理任务'


def transition(agent, data):
    event = data.get('hook_event_name', '')
    extra = data.get('extra') if isinstance(data.get('extra'), dict) else {}
    if agent in ('codex', 'claude'):
        if event == 'SessionStart' and data.get('source') == 'compact':
            return ('working', '正在处理任务', 'activity')
        rules = {
            'SessionStart': ('idle', '会话已连接', 'state'),
            'UserPromptSubmit': ('working', '正在处理任务', 'state'),
            'PermissionRequest': ('waiting', '需要你授权', 'state'),
            'Elicitation': ('waiting', '需要你提供信息', 'state'),
            'ElicitationResult': ('working', '已收到你的回复', 'state'),
            'Stop': ('done', '本轮已结束', 'state'),
            'StopFailure': ('error', '本轮遇到问题', 'state'),
            'Interrupt': ('interrupted', '任务已中断', 'state'),
            'SessionEnd': ('ended', '会话已结束', 'state'),
            'PreToolUse': ('working', '正在使用工具', 'activity'),
            'PostToolUse': ('working', '正在处理任务', 'activity'),
            'PreCompact': ('working', '正在整理上下文', 'activity'),
            'PostCompact': ('working', '上下文已整理', 'activity'),
        }
        if event == 'Notification' and agent == 'claude':
            typ = data.get('notification_type', '')
            if typ in ('permission_prompt', 'elicitation_dialog', 'elicitation_url_dialog', 'agent_needs_input', 'quota_auto_resume_stale'):
                return ('waiting', '需要你回应', 'state')
            return None
        # A failed individual tool can be recovered by the agent; it is not a failed turn.
        if event == 'PostToolUseFailure':
            return ('working', '工具遇到问题，正在处理', 'activity')
        return rules.get(event)
    if agent == 'hermes':
        rules = {
            'on_session_start': ('idle', '会话已连接', 'state'),
            'pre_llm_call': ('working', '正在处理任务', 'state'),
            'on_human_input_request': ('waiting', '需要你回应', 'state'),
            'on_human_input_resolved': ('working', '已收到你的回复', 'state'),
            'on_session_finalize': ('ended', '会话已结束', 'state'),
            'agent_loop_stopped': ('interrupted', '任务已中断', 'state'),
            'pre_tool_call': ('working', '正在使用工具', 'activity'),
            'post_tool_call': ('working', '正在处理任务', 'activity'),
            'post_compaction': ('working', '上下文已整理', 'activity'),
        }
        if event == 'on_session_end':
            if extra.get('interrupted') is True:
                return ('interrupted', '任务已中断', 'state')
            if extra.get('completed') is True:
                return ('done', '本轮已结束', 'state')
            if extra.get('completed') is False:
                return ('error', '本轮未正常结束', 'state')
            return None  # Do not guess the outcome when fields are absent.
        return rules.get(event)
    return None


def _activity_message(agent, data, extra):
    event = data.get('hook_event_name', '')
    if event in ('PreToolUse', 'pre_tool_call'):
        return _tool_label(data, extra)
    if event in ('PostToolUseFailure',):
        return '工具遇到问题，正在处理'
    if event in ('PreCompact',):
        return '正在整理上下文'
    if event in ('PostCompact', 'post_compaction'):
        return '上下文已整理'
    return None


def payload(agent, data, environ):
    action = transition(agent, data)
    session = data.get('session_id')
    if not action or not isinstance(session, str) or not session:
        return None
    state, message, kind = action
    extra = data.get('extra') if isinstance(data.get('extra'), dict) else {}
    prompt = _prompt_text(data, extra)
    if kind == 'activity':
        message = _activity_message(agent, data, extra) or message
    elif prompt and state in ('working', 'waiting'):
        message = message
    identity = hashlib.sha256(session.encode()).hexdigest()[:24]
    host = socket.gethostname() or platform.node() or 'computer'
    runtime = platform.system().lower() or 'unknown'
    env_id = environ.get('DESK_BUDDIES_ENVIRONMENT_ID', '')
    if env_id and not re.fullmatch(r'[A-Za-z0-9_.:-]{1,64}', env_id):
        env_id = 'configured.' + hashlib.sha256(env_id.encode()).hexdigest()[:24]
    if not env_id:
        env_id = agent + '.' + hashlib.sha256((runtime + ':' + host).encode()).hexdigest()[:20]
    label = {'codex': 'Codex', 'claude': 'Claude Code', 'hermes': 'Hermes'}[agent]
    env_name = (environ.get('DESK_BUDDIES_ENVIRONMENT_NAME') or (host + ' · ' + label))[:48]
    cwd = str(data.get('cwd') or '').rstrip('/\\')
    project = re.split(r'[/\\]', cwd)[-1] if cwd else ''
    name = ((project + ' · ' if project else label + ' · ') + identity[-4:])[:48]
    if agent == 'codex':
        # The desktop client stores its user-visible title separately from hook input.
        try:
            db_path = Path(environ.get('CODEX_HOME') or (Path.home() / '.codex')) / 'state_5.sqlite'
            with closing(sqlite3.connect(db_path.as_uri() + '?mode=ro', uri=True, timeout=0.2)) as db:
                row = db.execute('SELECT name FROM threads WHERE id = ?', (session,)).fetchone()
                name = (' '.join(str(row[0]).split()) if row and row[0] else 'Codex 聊天')[:48]
        except (OSError, sqlite3.Error, ValueError):
            name = 'Codex 聊天'
    turn = data.get('turn_id', '')
    result = {'agent_id': agent + '.' + identity, 'environment_id': env_id,
            'environment_name': env_name, 'name': name, 'state': state,
            'message': message, 'event_kind': kind,
            'task_id': str(turn)[:100] if turn is not None else '', 'lease_seconds': 3600}
    if prompt and state in ('working', 'waiting') and kind == 'state':
        result['task'] = prompt
    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--agent', required=True, choices=['codex', 'claude', 'hermes'])
    args = parser.parse_args()
    try:
        body = payload(args.agent, json.load(sys.stdin), os.environ)
        if body is None:
            return
        url = os.environ['DESK_BUDDIES_URL'].rstrip('/') + '/v1/events'
        req = urllib.request.Request(url, data=json.dumps(body, ensure_ascii=False).encode(),
            headers={'Content-Type': 'application/json', 'Authorization': 'Bearer ' + os.environ['DESK_BUDDIES_TOKEN']})
        with urllib.request.urlopen(req, timeout=1):
            pass
    except Exception:
        pass  # Reporting is best-effort; do not block or alter the agent's workflow.


if __name__ == '__main__':
    main()
