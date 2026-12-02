# 桌面伙伴 / Desk Buddies

把 Android 手机变成多个 AI 共用的桌面状态屏。应用在手机上运行 HTTP 和 MCP 接收端；AI 所在的电脑或服务器只需能访问手机的局域网地址，不需要运行常驻中转程序。

> 当前版本：0.1.0。仓库提供可安装的调试 APK；正式签名发布流程已预留，尚未发布正式签名 APK。最低 SDK 声明为 Android 4.0（API 14），已验证的版本范围见[验证记录](VALIDATION.md)。

## 功能

- 横屏桌面界面、时钟、表情、工作状态和任务消息。
- 支持多个电脑/运行环境及其并行聊天；底部按环境分组，可查看活跃聊天并修改环境显示名。
- 可自动聚焦等待回应的聊天，也可手动固定查看。
- 应用显示在前台时保持屏幕常亮，可调暗屏幕。
- 任务完成、等待回应或出错时发送通知，支持静音、声音、震动、声音加震动。
- 手机直接接收带配对密钥的 HTTP 或 MCP 请求，无云端服务。

屏幕常亮仅在应用可见时生效。通知权限、勿扰模式、厂商后台管理和设备硬件会影响通知与后台网络。应用不自动读取 AI 的内部状态，AI 客户端或事件钩子需要主动上报。

## 快速开始

1. 安装并打开 APK。已有调试版本时使用相同调试签名覆盖安装，可以保留伙伴记录与配对密钥。
2. 让手机和 AI 运行设备连接到同一个可信局域网。
3. 在应用中打开「连接与管理」，查看 MCP 地址和配对密钥；把配对密钥作为秘密保存。
4. 在 AI 客户端配置手机的 MCP 服务，或使用 HTTP 接口发送状态。
5. 在「伙伴与环境管理」查看聊天、修改环境显示名或移除记录；在通知设置中选择提醒方式。

详细安装、接入和使用说明：

- [完整使用指南](docs/USAGE.md)
- [HTTP 接口与事件格式](docs/HTTP-API.md)
- [Codex MCP 与生命周期钩子](docs/CODEX.md)
- [构建、签名与发布](docs/BUILDING.md)
- [复制给 AI 的自动配置指令](docs/AI-SETUP-PROMPT.md)
- [兼容性和验证记录](VALIDATION.md)

## 仓库结构

```text
app/                  Android 应用源码与资源
docs/                 使用、接口、Codex 和发布文档
scripts/build.sh      APK 构建和签名
scripts/send.py       单次 HTTP 状态上报，不驻留运行
scripts/codex-hook.py Codex 生命周期事件适配器
scripts/test-core.sh  核心状态逻辑测试
tests/test_device.py  已安装应用的 HTTP/MCP 集成测试
```

## 构建与验证

需要 JDK 17 和 Android SDK 36。已配置本地 SDK 时，运行：

```bash
bash scripts/build.sh debug
bash scripts/test-core.sh
```

APK 输出到 `build/desk-buddies-debug.apk`。真机集成测试需要已安装并打开的**调试包**，因为测试通过 Android `run-as` 读取应用私有测试密钥：

```bash
ANDROID_SERIAL=<adb-device-id> python3 tests/test_device.py
```

构建变量、正式签名和安装方法见[构建指南](docs/BUILDING.md)。不要将配对密钥或正式签名密钥提交到仓库。

### 获取可安装 APK

当前提供的是调试签名 APK，用于个人安装试用：[`dist/desk-buddies-0.1.0-debug.apk`](dist/desk-buddies-0.1.0-debug.apk)。手机安装时允许系统安装器安装 APK；后续更新需继续使用同一调试签名。正式签名 APK 需要使用发布者自己的密钥构建，当前没有随仓库提供的正式签名包。

## 网络与安全

接收服务只适用于可信局域网，使用明文 HTTP。不要把端口暴露到互联网或配置公网端口转发。任何持有配对密钥的客户端都可以读取、更新和移除伙伴；更换配对密钥会立即撤销旧客户端访问。卸载应用会删除密钥和本机记录。

## 许可证

仓库当前未声明开源许可证；在增加许可证之前，请勿假定该代码可按开源许可证再分发。
