# 多 Agent 钩子接入

桌面伙伴使用统一 HTTP 状态接口，各 Agent 的事件由 `agent-hook.py --agent codex|claude|hermes` 适配；无需电脑常驻服务。新版钩子需搭配 0.2.0 或更高的 App；0.1.0 不支持新增状态。MCP 保留为可选接口，可由 AI 自己发送补充信息，不负责保证自动状态。应用和 AI 所在环境连接同一可信局域网；通知是否能送达也受 Android 后台限制影响。

## 身份和安全

- Codex 钩子会尝试只读查询 Codex 本地数据库中已保存的聊天标题并发送到手机；读取不到时显示“Codex 聊天”。Claude Code 和 Hermes 默认使用项目目录名及短标识。
- 每个 Agent 会话用类型前缀和会话 ID 的 SHA-256 派生独立身份。默认运行环境按主机、操作系统和 Agent 类型分组；Windows 与 WSL 默认分开。若要多个 Agent 共用同一环境条，给它们设置相同、稳定且唯一的 `DESK_BUDDIES_ENVIRONMENT_ID`；另用 `DESK_BUDDIES_ENVIRONMENT_NAME` 设置初始显示名。
- `DESK_BUDDIES_URL` 为手机根地址（如 `http://192.168.1.25:8765`），`DESK_BUDDIES_TOKEN` 是手机配对密钥。变量必须被运行客户端和钩子的进程实际继承；仅在当前终端设置不能保证桌面应用读取到。密钥不要放进 Git 或公开 issue。
- 钩子只上报会话哈希、项目目录名或聊天标题、可选 turn ID 和环境信息；新一轮开始时会发送经过清理的短任务描述，工具开始时会发送经过清理的动作短句。完整提示词、对话内容、命令、工具参数和工具返回不会发送；路径和敏感标记会被替换。手机使用明文 HTTP，不要映射到公网。脚本网络超时为一秒，故障静默退出。
- 示例只包含钩子配置，不包含凭据。将脚本保存到用户持久目录，使用真实 Python 和脚本绝对路径（Windows 路径及带空格的命令需按目标客户端规则引用）。合并已有设置并按客户端要求信任钩子，不覆盖其他配置，也不跳过信任检查。

## 对照与默认事件

| 目标 | Codex | Claude Code | Hermes Agent（NousResearch） |
|---|---|---|---|
| 开始工作 | `UserPromptSubmit` | `UserPromptSubmit` | `pre_llm_call`，每轮一次 |
| 等待用户 | `PermissionRequest`（部分审批路径） | `PermissionRequest`、`Elicitation`、部分 `Notification` | `on_human_input_request` |
| 用户已回应 | 随后新一轮或结束事件；无通用已验证信号 | `ElicitationResult`；权限处理后依后续事件恢复 | `on_human_input_resolved` |
| 一轮结束 | `Stop` | `Stop` | `on_session_end`（结合 `completed` / `interrupted`） |
| 一轮出错 | 未发现通用且已验证的独立事件 | `StopFailure` | `on_session_end` 的未完成状态 |
| 中断 | `Interrupt` | 依具体版本和结束事件，不能保证覆盖 | `agent_loop_stopped` 或 `on_session_end.interrupted` |
| 会话结束 | `SessionEnd` | `SessionEnd` | `on_session_finalize` |

事件名存在不等于每个安装版本、桌面环境或审批路径都会触发。`Stop`、Hermes `completed` 代表有最终回应，不证明任务成功；普通聊天中 AI 提问也不一定有独立等待事件。Claude 的 `Notification` 部分类型可能延迟；不把 `idle_prompt` 当成用户问题。Hermes 的 `on_session_end` **每轮结束**触发，而 `on_session_finalize` 才对应会话销毁；`on_session_start` 不是每轮触发，因此每轮开始使用 `pre_llm_call`。Hermes 自动审批的 `pre_approval_request` 也可能触发，故不将其一律当作人工等待。

## 配置

1. 下载接入包，复制 `agent-hook.py` 到目标设备用户目录，确认 Python 3 能运行。配置上面的 URL、密钥和可选环境变量。
2. 按以下客户端选择对应示例，替换脚本和 Python 路径，**合并**到已有配置。先检查客户端版本确实支持各事件；不支持的事件跳过并记录限制。Desktop、CLI、网关和 WSL 是不同的进程环境，分别验证其实际读取的配置和环境变量。
   - Codex：把 `examples/codex-hooks.toml` 合并到正在使用的 Codex `config.toml`。详见 [Codex 指南](CODEX.md)。
   - Claude Code：把 `examples/claude-settings.json` 的 `hooks` 合并到 `~/.claude/settings.json`。不要替换已有同名事件的其他钩子。见 [Claude Code 钩子文档](https://code.claude.com/docs/en/hooks)。
   - Hermes Agent：把 `examples/hermes-hooks.yaml` 合并到目标 profile 的 `~/.hermes/config.yaml`；确认版本支持 Shell hooks 和对应事件，按提示信任脚本。见 [Hermes 钩子文档](https://github.com/NousResearch/hermes-agent/blob/main/website/docs/user-guide/features/hooks.md)。
3. 重新启动或重新加载客户端后，执行实际新聊天/续聊，验证工作、需要回应、回应后、结束及失败等状态；并行两个聊天确认互不覆盖。用唯一测试 session ID 模拟后应删除测试记录，不要删除其他人的聊天。模拟只证明脚本和手机协议，不能证明客户端会真正触发钩子。

[可直接交给 AI 的完整接入任务](AI-SETUP-PROMPT.md)也包含这些步骤。上述 Hermes/Claude 配置基于公开文档，当前环境没有安装这两种客户端，尚未在实际客户端端到端验证。当前统一 Codex 适配器已在 Codex CLI 0.167.0-alpha.3.2 的临时会话验证 `UserPromptSubmit` 和 `Stop`；其他事件和桌面客户端均须实测。Hermes 个别 Gateway 中断或人工输入事件可能没有 session_id，适配器会跳过，避免将状态归入错误的聊天。

## 活动状态和提醒

示例默认启用适配器已支持的工具执行与上下文压缩事件：Codex / Claude Code 的 `PreToolUse`、`PostToolUse`、`PreCompact`、`PostCompact`，Claude Code 还包括 `PostToolUseFailure`；Hermes 包括 `pre_tool_call`、`post_tool_call`、`post_compaction`。新一轮的用户输入会填充手机的任务描述；工具事件会更新当前动作，例如“正在搜索 motion_control_launcher [路径]”。这些事件以 `event_kind=activity` 发送，手机处于 `waiting` 时不会被普通活动覆盖；通过明确的新一轮、回应或结束事件恢复。工具事件可能非常频繁，每次都会启动脚本并发送请求；按需要可从客户端配置中移除这些事件。配置需合并到已安装的客户端，示例更新不会自动修改已有配置。客户端事件集合会随版本变化，请跳过不支持的事件。钩子不做持续心跳；新版手机应用在至少 24 小时没有有效更新后显示离线。为兼容旧版应用，钩子仍发送 1 小时租约；旧版应用仍按 1 小时判断。

手机可分别设置“需要回应”“本轮结束”“遇到问题”的静音、声音、震动或二者兼有。同一聊天重复相同状态不会重复提醒；不同会话分别提醒。现有 `done` 状态在界面中显示“本轮结束”，并非任务成功证明。
