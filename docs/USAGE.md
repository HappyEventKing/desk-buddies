# 使用指南

## 安装应用

[GitHub Release](https://github.com/HappyEventKing/desk-buddies/releases/latest) 提供已发布的安装包。自行构建的调试 APK 位于 `build/desk-buddies-debug.apk`。Android Studio / Gradle 项目也可构建安装包；本仓库脚本构建说明见[构建指南](BUILDING.md)。

使用 ADB 安装：

```bash
adb install -r build/desk-buddies-debug.apk
adb shell am start -n local.deskbuddies/.MainActivity
```

部分厂商会拦截 ADB 安装。可以把 APK 复制到手机后，用系统安装器完成安装，并在设备提示时允许本次安装。覆盖安装需使用原来的签名；调试包不能直接覆盖由其他密钥签名的版本。

正式包与调试包签名不同，不能直接覆盖；切换前卸载旧版会清除手机中的伙伴记录及配对密钥。正式版后续更新应使用同一签名。

## 首次连接

1. 将手机和 AI 所在的电脑或服务器接入同一可信局域网。不要使用访客网络或公共 Wi-Fi。
2. 打开「桌面伙伴」，点「连接与管理」→「接入 AI」。手机会显示当前局域网 IP、MCP 地址和配对密钥。
3. 下载 Release 中的 AI 接入包并交给目标电脑的 AI，按[配置指令](AI-SETUP-PROMPT.md)安装 hooks。也可在 AI 客户端添加 Streamable HTTP MCP 服务，地址为 `http://手机IP:8765/mcp`，认证方式为 `Authorization: Bearer <配对密钥>`。Codex 配置示例见[Codex 接入指南](CODEX.md)。
4. 若使用 MCP，重新打开或刷新 AI 客户端的工具列表，确认出现 `publish_state`、`list_companions` 和 `remove_companion`。
5. 通过 hooks 或让 AI 调用 `publish_state` 上报状态。每个聊天使用独立的 `agent_id`；同一电脑/运行环境的聊天共用 `environment_id`。环境名称可以在手机「连接与管理」→「管理伙伴与环境名称」中重命名。

应用首次打开时会启动手机上的接收服务。关闭应用进程或厂商系统限制后台运行时，消息可能暂时无法送达；回到应用前台可重新启动服务。无需在电脑上运行本仓库的常驻程序。

### MCP 客户端通用配置

各客户端字段名称可能不同，客户端需支持 MCP Streamable HTTP 和自定义 Authorization 请求头：

```json
{
  "url": "http://手机IP:8765/mcp",
  "headers": {
    "Authorization": "Bearer 手机配对密钥"
  }
}
```

## 发送状态

状态包括 `idle`（待机）、`working`（工作中）、`waiting`（等你回应）、`done`（本轮结束）、`error`（遇到问题）、`interrupted`（已中断）、`ended`（会话已结束）和 `offline`（暂无更新）。可以选择 `neutral`、`focused`、`curious`、`happy`、`confused` 或 `sleepy` 表情。

也可通过附带脚本发送单个 HTTP 事件：

```bash
export DESK_BUDDIES_TOKEN='从手机连接页面复制的配对密钥'
python3 scripts/send.py \
  --url http://手机IP:8765 \
  --agent hermes.home.session-1 \
  --environment-id home-hermes --environment-name '家里电脑 · Hermes' \
  --name '整理日程' \
  --state working --emotion curious \
  --task '整理明天的安排' --message '正在核对会议时间。'
```

这个脚本只发送一次请求并退出。要获得任务开始、结束等自动更新，需要 AI 客户端主动调用 MCP，或配置它支持的生命周期事件钩子。

## 界面与管理

- 应用处于前台可见时保持屏幕常亮；电源键仍可手动关闭屏幕。
- 点「调暗」降低应用窗口亮度，再点一次恢复系统亮度。
- 底部横条按运行环境分组，点击可查看该环境的主要聊天；长按可修改环境名。「活跃」按钮会列出工作中、等你回应或遇到问题的聊天，点选后固定查看。
- 打开「连接与管理」→「管理伙伴与环境名称」查看会话身份与任务、重命名环境、固定查看或移除本地聊天记录。移除记录不会禁止该 AI 再次上报。
- 如需撤销所有已配置客户端的访问，在「接入 AI」中更换配对密钥，并更新每个客户端的凭据。
- 通知可按需要回应、本轮结束和遇到问题分别设置为静音、声音、震动或声音加震动。Android 13 及以上需要授权通知；Android 8 及以上也可在系统通知渠道中单独修改声音和震动。

手机至少 24 小时没有收到聊天的有效状态更新时显示离线，不代表电脑一定关机。为兼容旧客户端，仍接受 30–86400 秒的租约，但小于 86400 秒也按 24 小时判断。钩子没有持续心跳，长时间工作或等待回应可能显示离线。

最多保存 300 条聊天状态。距最后一次有效更新满 15 天的记录会在应用运行或收到请求时自动移除；达到上限时，新聊天会替换最后更新最早的记录，即使该记录尚未离线。移除仅影响手机上的状态；聊天再次上报会重新出现。同一环境的最后一条聊天被移除后，环境不再显示；本机保存的环境重命名在该环境重新上报时仍会使用。

## 网络安全

服务监听手机所有网络接口的 8765 端口，使用明文 HTTP；同一网络中的监听者可能读取请求和配对密钥。只在可信、受控的局域网使用，不要做公网端口映射。配对密钥有权读取、更新和删除所有 AI 身份，目前不支持为每个 AI 分别授权。

更换密钥后旧密钥立即失效。卸载应用会清除配对密钥及伙伴记录。不要把密钥复制到公开聊天、日志、截图或版本库。
