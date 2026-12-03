# 验证记录

更新：2026-12-03（Asia/Hong_Kong）。当前构建为 0.1.0。

- 核心状态测试：18 项断言通过，涵盖多身份、焦点、重复事件、有效期和输入校验。
- Android 4.0.3 / API 15 x86 模拟器：正式签名 APK 安装、启动，HTTP 状态上报与读取、MCP 工具列表通过；同版调试 APK 的 4 组 HTTP / MCP 集成测试通过。
- Android 16 / API 36 x86_64 模拟器：调试 APK 安装、启动，前台服务运行；4 组 HTTP / MCP 集成测试通过。授权通知后系统记录了带声音和震动设置的通知渠道。
- vivo X5Pro L，Android 5.0.2 / API 21：调试 APK 保留数据覆盖安装；4 组 HTTP / MCP 集成测试通过。此前曾验证窗口常亮、亮度切换和实际局域网 MCP 访问。
- Codex CLI 0.167.0-alpha.3.2：在一次临时会话中配置 HTTP MCP 及 `UserPromptSubmit`、`Stop` 命令钩子；实际 MCP `list_companions` 调用成功，手机依次收到 `working` 和 `done`。该次测试仅对经过检查的脚本跳过钩子信任检查，未将配置写入全局，也未验证当前桌面会话的自动加载。

尚未验证 Android 4.0.0 / API 14、Android 17、所有四种通知模式的实际声音及震动，亦未完成 Codex 桌面会话的持久接入验证。Android 设备厂商的后台限制、勿扰模式和通知权限可能影响接收与提醒。目标 API 36 不等同于已验证所有新版系统；minimum API 14 也不代表 API 14 已经实测。
