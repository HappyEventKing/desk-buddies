# 交给 AI 的配置指令（不需要源码仓库）

只需提供手机地址和配对密钥。下面的指令和完整脚本都在本文件中；**把整个文件发给目标电脑上的 AI**，或将发布页的 `desk-buddies-ai-setup.zip` 发给它并让它阅读本文件。不需要 Android SDK、ADB、Git 或源码仓库。APK 安装在手机上；这个接入包用于运行 AI 的电脑。

将占位内容替换为你的信息。配对密钥只交给可信的本机 AI，不要提交到仓库或公开 issue。环境显示名可以保留默认值，Windows 和 WSL 要使用不同的环境 ID。

## 配置任务

```text
请直接在这台电脑上配置 Android 应用“桌面伙伴”的状态上报。随本指令附有完整 Python 脚本，或接入 ZIP 中有 codex-hook.py；不需要下载整个源码仓库，也不要要求我提供仓库路径。不要猜测脚本下载地址，也不要只创建一个不存在的脚本路径。

手机根地址：http://<手机IP>:8765
手机配对密钥：<从手机“连接与管理 → 接入 AI”复制>
环境显示名称：<可选，留空则使用主机名 · Codex>

目标：自动展示每个聊天的工作状态，结束时提醒我；无需电脑常驻中转程序。优先用生命周期 hooks 做基础自动上报；MCP 可选，用于 AI 主动表达、更新任务内容和查询状态。请先完成可行的部分。

1. 确认手机 /health 返回正常，并用 Bearer 认证访问 /v1/agents 验证密钥有效。不要回显密钥，也不要把它放入仓库。网络不通时先排查同一可信局域网、手机 IP 和应用是否打开。
2. 检查目标 AI 客户端、版本、实际配置目录和支持的 hooks 事件，不要假定所有客户端都支持 Codex 的事件格式。修改前备份，合并现有设置。以下附带脚本适配 Codex；其他 AI 须按自身文档映射事件，不得直接宣称支持。
3. 检查 Python 3：Windows 可以使用 py -3、python，Linux/macOS 可以使用 python3；先确认命令确实可用。脚本只用 Python 标准库，无需 pip 依赖。若没有 Python，请说明该依赖，并按系统允许的方式安装或完成不依赖此脚本的 MCP 接入。
4. 从附件或本文件末尾提取完整 codex-hook.py，保存到用户级持久目录，如 Windows 的 %USERPROFILE%\.desk-buddies\codex-hook.py 或 Linux/macOS 的 ~/.local/share/desk-buddies/codex-hook.py。路径含空格时正确引用。不要写到临时目录、项目仓库或沙箱里稍后无法访问的位置。
5. 为 Codex 和 hooks 配置 DESK_BUDDIES_URL（上述根地址，不带 /mcp）、DESK_BUDDIES_TOKEN，以及可选的 DESK_BUDDIES_ENVIRONMENT_ID 和 DESK_BUDDIES_ENVIRONMENT_NAME。环境 ID 应稳定、同一运行环境内共用，不同电脑/Windows/WSL 分别设置；每条聊天的 agent_id 由脚本根据 session_id 生成，不要让所有聊天共用一个 ID。确保启动方式实际继承这些变量，不能把当前终端 export 当成桌面程序已生效。凭据文件只能由当前用户读取，不记录到日志。
6. 按当前 Codex 版本支持的语法合并 UserPromptSubmit 和 Stop 命令钩子，使用已确认可用的 Python 和脚本绝对路径，命令超时建议 3 秒。Windows 若由 PowerShell 执行带引号的 Python 路径，需要在命令前加 &；按实际 shell 选择语法并通过真实聊天验证。正常审阅和信任该脚本，不跳过全部信任检查。当前脚本也能处理 PermissionRequest / Interrupt，但只有确认客户端支持并会发送这些事件时才配置；没有可用等待事件，就明确说明基础 hooks 不能覆盖所有决策提醒。可通过 MCP 或客户端自己的事件补充 waiting 状态。
7. 若需要 MCP 且客户端支持 Streamable HTTP，注册 desk_buddies，地址为 <手机根地址>/mcp，Authorization: Bearer <配对密钥>，优先采用 bearer-token 环境变量。保留其他 MCP 服务。若客户端不支持 HTTP MCP，可继续使用 hooks 直接 HTTP 上报。
8. 先用唯一的测试 session_id 模拟 working 和 done，验证手机 /v1/agents 中对应记录与状态；通过 /v1/remove 只删除自己创建的测试 ID。随后在真实聊天中触发新一轮输入并完成一轮，检查真实 hooks 是否上报。MCP 配置后需重新加载或重启客户端，再确认实际发现并调用 list_companions；仅看到配置文件不代表接入已成功。如需用户重启，请说明重启后的验证步骤，不要假称已完成。
9. 最后报告配置位置、脚本位置、环境名、验证结果、尚未支持的提醒事件、如何卸载接入。手机上删除聊天不会阻止再次上报；彻底停用该环境应先删除对应 hooks / MCP 配置。
```

## 钩子完整脚本

只复制上一段任务而不提供本节或 ZIP，会缺少脚本。脚本不发送提示词或回答内容；会将已保存的 Codex 聊天标题、固定状态文字、会话哈希和 turn ID 发送到手机。标题不可用时显示「Codex 聊天」。Python 进程每次上报后退出；网络失败静默退出，但安装时必须按任务步骤验证。

```python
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
```
