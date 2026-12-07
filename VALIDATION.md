# 验证记录

更新：2026-12-07（Asia/Hong_Kong）。当前源码构建为 0.2.0。

详细功能矩阵和真机截图见 [2026-12-07 测试报告](docs/TEST-REPORT-2026-12-07.md)。

- 核心状态测试：18 项断言通过。
- Android 4.0.3 / API 15 和 Android 16 / API 36 模拟器：0.2.0 调试 APK 安装、启动，6 组 HTTP / MCP 测试通过；包含三种钩子模拟事件通过真实 Android 接收服务、聊天隔离和等待状态保护。
- Android 4.0.3 / API 15 模拟器：正式签名 0.1.0 可覆盖升级到 0.2.0，升级后应用和 HTTP 健康检查正常。
- GREE G0111 / Android 4.4.4 / API 19 真机：正式签名 0.2.0 安装并启动，Wi-Fi 接收服务可访问；6 组 HTTP / MCP 接口测试通过。模拟 Codex、Claude 和 Hermes 上报，以及两个环境共三个聊天的界面分组、工作和等待状态均已验证；测试聊天已移除。系统记录了使用默认声音和震动的通知，实际声音及震动效果尚未由人确认。
- 新钩子适配器测试：状态映射、身份隔离、隐私过滤及 HTTP 请求通过。真实 Claude Code、Hermes 客户端未在本机安装或端到端验证；当前统一 Codex 适配器已在 Codex CLI 0.167.0-alpha.3.2 的临时会话实际触发 UserPromptSubmit 和 Stop，并由本机测试服务收到 working 和 done；该次对已审阅钩子临时跳过信任检查，没有修改用户配置。
- 历史 0.1.0：vivo X5Pro L / Android 5.0.2 真机通过 4 组接口测试；Codex CLI 0.167.0-alpha.3.2 曾使用旧版适配器验证 UserPromptSubmit、Stop 和 MCP 调用。

尚未验证 Android 4.0.0 / API 14、Android 17、各种通知模式的实际声音及震动、Codex 桌面客户端自动接入。系统版本声明不代表在所有设备实测；厂商后台限制与通知权限可能影响接收和提醒。
