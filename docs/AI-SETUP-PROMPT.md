# 交给 AI 的配置指令

把下面整段发给能操作你电脑配置的 AI。先替换手机地址、配对密钥和源码目录；配对密钥是秘密，只发给你信任的本机 AI，不要放进代码仓库、公开聊天或日志。

```text
请帮我把这台电脑上的 Codex 接入 Android 应用“桌面伙伴”，并在可行时配置 Codex 生命周期钩子。

手机局域网地址：<手机IP，例如 192.168.1.25>
手机配对密钥：<从桌面伙伴“连接与管理 → 接入 AI”复制>
桌面伙伴源码目录：<desk-buddies 仓库的绝对路径；其中有 scripts/codex-hook.py>
这个运行环境的显示名称：<例如 Windows 工作电脑、WSL Ubuntu、家中 Mac>

请按以下要求完成配置：
1. 先确认本机能访问 http://<手机IP>:8765/health；如果不通，告诉我检查手机和电脑是否在同一可信 Wi-Fi、手机应用是否打开以及手机 IP 是否变化。不要尝试公网转发。
2. 检查当前 Codex 版本和实际使用的配置位置。备份将要修改的配置；保留其他 MCP、hooks 和设置，合并配置，不要覆盖整个文件。
3. 添加名为 desk_buddies 的 MCP 服务，地址为 http://<手机IP>:8765/mcp，认证头为 Authorization: Bearer <配对密钥>。优先用 Codex 支持的 bearer-token 环境变量机制；确保 Codex 桌面/CLI 和钩子进程实际能读取该变量。不要把密钥写入仓库或输出到终端日志。
4. 为这个运行环境使用稳定且唯一的 environment_id，并设置上述显示名称。该环境内每个 Codex 聊天必须有不同的 agent_id，这样手机能按电脑分组并分别显示并行聊天。
5. 如果当前 Codex 版本支持 UserPromptSubmit 和 Stop hooks，安装/引用仓库中的 scripts/codex-hook.py，并合并这两个事件的命令钩子。脚本路径必须是绝对路径。确认钩子进程继承 DESK_BUDDIES_URL（手机根地址，不带 /mcp）、DESK_BUDDIES_TOKEN、DESK_BUDDIES_ENVIRONMENT_ID 和 DESK_BUDDIES_ENVIRONMENT_NAME。不要启用跳过所有钩子信任检查的选项；按 Codex 正常提示审阅并信任这个脚本。如果客户端不支持某项，请说明限制并完成支持的部分。
6. 重新加载或重启 Codex，然后验证 MCP 工具列表出现 publish_state、list_companions、remove_companion。调用 list_companions 验证连通；再发送一条标记为“working”的短测试状态，确认手机显示后将该测试聊天移除。不要删除手机上的其他聊天。
7. 最后告诉我改了哪些配置文件、环境变量怎样持久生效、如何撤销配置，以及手机上如何移除聊天。不要把配对密钥回显给我。
```

Android 应用只接收并展示上报状态，不会自行读取 AI 的任务。Codex MCP 可让 AI 主动更新状态；hooks 会在新一轮输入和一轮生成结束时自动上报。Codex hook 当前上报租约为 1 小时，通用 MCP/HTTP 上报默认是 5 分钟；超过租约没有更新时，手机显示离线。详见[Codex 接入指南](CODEX.md)和[使用指南](USAGE.md)。
