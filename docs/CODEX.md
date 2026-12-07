# Codex 接入

> 新接入请优先使用[多 Agent 钩子指南](AGENT-HOOKS.md)和 `scripts/agent-hook.py`；本页的 `codex-hook.py` 为 0.1 版兼容配置。MCP 是可选功能。

Codex 通过手机提供的 MCP Streamable HTTP 服务访问桌面伙伴。MCP 工具调用可由 Codex 主动发起；生命周期钩子可在用户开始新一轮输入和一轮结束时自动更新屏幕状态。

## 前提

- 手机上的桌面伙伴正在运行，并显示「连接与管理」页面中的局域网地址。
- Codex 所在电脑与手机能互相访问同一可信局域网。
- 已从手机复制配对密钥。此密钥可管理手机上的所有伙伴。
- 本机 Codex 支持 MCP Streamable HTTP 和生命周期 hooks。

本仓库已在 Codex CLI `0.167.0-alpha.3.2` 上用一次性会话实际验证 MCP 调用，以及 `UserPromptSubmit` 和 `Stop` 钩子。Codex 桌面当前会话没有通过这项验证；若桌面客户端使用不同的 Codex 配置目录、沙箱或 hooks 信任策略，需按该版本设置调整。

## MCP 配置

Codex 从进程环境变量读取凭据，配置文件不直接保存配对密钥。先在启动 Codex 的同一个终端设置变量：

```bash
export DESK_BUDDIES_TOKEN='从手机复制的配对密钥'
export DESK_BUDDIES_URL='http://手机IP:8765'
```

然后注册 MCP 服务器：

```bash
codex mcp add desk_buddies \
  --url 'http://手机IP:8765/mcp' \
  --bearer-token-env-var DESK_BUDDIES_TOKEN
```

可用以下命令检查配置并测试连接：

```bash
codex mcp get desk_buddies
codex mcp list
```

`codex mcp add` 会写入当前 Codex 配置。Codex 需要重新启动或重新加载 MCP 服务后才能在会话中使用新服务。Codex 的 MCP 工具审批策略仍然生效；如工具被审批策略拦截，应在 Codex 的权限界面或适当的服务器/工具配置中允许它。

## 生命周期钩子

`scripts/codex-hook.py` 是短时命令行适配器。它从 stdin 读取 Codex 提供的 JSON，并发送固定状态文字、会话哈希、turn ID 和聊天标题；不发送提示词、助手回答或聊天正文。手机不可访问时会静默失败，不阻塞 Codex。

钩子进程也需要继承 `DESK_BUDDIES_URL` 和 `DESK_BUDDIES_TOKEN`。把下面 TOML 添加到 Codex `config.toml` 中现有的 `[hooks]` 配置；若已存在同名表，请合并条目，避免覆盖其他 hooks：

```toml
[hooks]

[[hooks.UserPromptSubmit]]
[[hooks.UserPromptSubmit.hooks]]
type = "command"
command = "python3 /绝对路径/desk-buddies/scripts/codex-hook.py"
timeout = 3

[[hooks.Stop]]
[[hooks.Stop.hooks]]
type = "command"
command = "python3 /绝对路径/desk-buddies/scripts/codex-hook.py"
timeout = 3
```

将示例路径替换成仓库中 `scripts/codex-hook.py` 的绝对路径。`Stop` 表示本轮生成结束，不代表任务一定成功；若输出 `done` 不适合工作流，可以修改脚本对应状态。

Windows 上请先确认 Codex 实际使用的命令解释器。若使用 PowerShell，带引号的 Python 可执行文件路径前需要调用运算符 `&`。例如下面的 TOML 单引号字符串保留了命令内部的双引号；将两处路径替换为本机绝对路径，并分别用于两个事件：

```toml
command = '& "C:/Python/python.exe" "C:/Users/yourname/.desk-buddies/codex-hook.py"'
```

如果使用 `cmd.exe` 或其他 shell，调用语法可能不同。配置后通过真实聊天验证，并按客户端提示信任修改后的钩子。

Codex 会对 hook 脚本执行信任检查。阅读并信任该脚本后，按当前 Codex 版本在客户端界面批准 hooks；不要在日常运行中使用跳过全部 hook 信任的选项。当前仓库没有自动修改 Codex 配置或安装钩子的脚本。

## 会话与上报行为

每个 Codex session 会映射为一个稳定身份。钩子尝试从当前 `CODEX_HOME` 的 `state_5.sqlite` 只读查询已保存的聊天名称；没有名称或数据库不可用时使用「Codex 聊天」。名称最长 48 个字符，不包含短 ID；同名聊天仍使用不同的后台身份。聊天标题会发送到手机，请仅在可信局域网使用。如果 Codex 后续更改数据库格式，钩子会回退到默认名称。运行环境 ID 默认由操作系统和主机名生成，显示名默认使用主机名加 Codex；手机端可在「连接与管理」→「管理伙伴与环境名称」中修改。也可在 Codex 进程环境中设置 `DESK_BUDDIES_ENVIRONMENT_ID` 和 `DESK_BUDDIES_ENVIRONMENT_NAME`，让多台电脑或 WSL 使用明确的环境身份和建议名称。

用户提交新一轮输入时上报 `working`；Codex 结束一轮时上报 `done`。不会自动上报生成过程中的「等用户授权」状态，因为该状态取决于 Codex 权限流程以及是否配置对应事件钩子。

若想测试钩子，可运行一次 Codex 任务并在手机上查看 Codex 伙伴状态。工具调用测试需确认 MCP `publish_state` 或 `list_companions` 成功。手机离开局域网、IP 改变、应用停止或通知权限关闭都会影响功能。

撤销 Codex 访问时，在手机「连接与管理」→「接入 AI」更换配对密钥，再更新启动 Codex 的环境变量。
