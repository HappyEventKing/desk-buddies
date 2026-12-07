# HTTP 接口

手机应用监听 TCP `8765`，请求必须来自可信局域网。除 `GET /health` 外，请求需包含：

```http
Authorization: Bearer <配对密钥>
Content-Type: application/json
```

服务使用明文 HTTP；不要通过公网暴露。

## 路由

| 方法和路径 | 作用 | 身份验证 |
|---|---|---|
| `GET /health` | 返回应用名称和版本 | 不需要 |
| `GET /v1/agents` | 返回伙伴及状态 | 需要 |
| `POST /v1/events` | 创建或更新伙伴状态 | 需要 |
| `POST /v1/remove` | 移除伙伴记录 | 需要 |
| `POST /mcp` | MCP Streamable HTTP JSON-RPC | 需要 |

## 状态事件

```json
{
  "agent_id": "hermes.home.session-1",
  "environment_id": "home-hermes",
  "environment_name": "家里电脑 · Hermes",
  "name": "整理日程",
  "state": "working",
  "emotion": "curious",
  "task": "整理明天的安排",
  "message": "正在核对会议时间。",
  "task_id": "calendar-42",
  "event_id": "calendar-42-001",
  "lease_seconds": 86400
}
```

| 字段 | 要求 |
|---|---|
| `agent_id` | 必填，1–64 个字母、数字或 `_ . : -`；每个 AI 会话使用独立 ID |
| `state` | 必填：`idle`、`working`、`waiting`、`done`、`error`、`interrupted`、`ended`、`offline`；`interrupted`、`ended` 需要 0.2.0 或更高版本 |
| `environment_id` | 可选，1–64 个字母、数字或 `_ . : -`；同一电脑或运行环境下的聊天使用相同 ID；省略时每个聊天独立成组 |
| `environment_name` | 可选，1–48 个字符；环境建议显示名，可在手机管理界面修改；省略时沿用伙伴名 |
| `name` | 可选，1–48 个字符；聊天/会话显示名，新身份默认使用 `agent_id` |
| `emotion` | 可选：`neutral`、`focused`、`curious`、`happy`、`confused`、`sleepy`；默认值按状态确定 |
| `task` | 可选，最多 120 个字符 |
| `message` | 可选，最多 600 个字符 |
| `task_id` | 可选，最多 100 个字符 |
| `event_id` | 可选，最多 100 个字符；同一身份最近 256 个重复 ID 会被忽略 |
| `event_kind` | 可选：`state`（默认）或 `activity`；当原状态有效且为 `waiting` 时，`activity` 类型的 `working` 更新被忽略，避免普通活动覆盖待回应 |
| `lease_seconds` | 可选，30–86400 秒，默认 86400 秒；为兼容旧客户端，短于 86400 秒的租约仍接受，但离线判定至少等待 24 小时 |

省略 `environment_id`、`environment_name`、`name`、`task`、`message`、`task_id` 时沿用已有值；可清空任务、消息和任务 ID。环境 ID、环境名和聊天名不能为空。手机端重命名的环境显示名优先于发送方提供的建议名。事件的完成状态代表一轮结束，不保证任务成功。`GET /v1/agents` 中 `state` 是最后被接受的状态，`effective_state` 会在至少 24 小时无更新后显示离线。记录在 15 天无有效更新后清理；300 条满时新记录替换最后更新最早的记录。

`POST /v1/remove` 正文：

```json
{"agent_id":"hermes.home.session-1"}
```

## MCP 工具

- `publish_state`：使用上表字段发送状态。
- `list_companions`：查看当前 AI 身份与状态。
- `remove_companion`：删除指定 AI 身份。

服务器支持 MCP Streamable HTTP 的 `2025-03-26` 和 `2025-06-18` 协议版本，使用无会话 JSON 响应，不提供 SSE 或旧版 `/sse` 传输。

不要发送思维链、密钥或敏感日志。消息会直接显示在手机屏幕上，也会进入 Android 通知。

## 接收限制

请求正文最大 16 KiB，头部总计最大 8 KiB；使用两个工作线程和有界队列，不接受 chunked 请求体。客户端应发送有 `Content-Length` 的 JSON 请求。
