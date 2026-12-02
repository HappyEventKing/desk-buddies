# 构建、签名与发布

## 环境

- JDK 17 或更高版本（脚本使用 Java 8 字节码）。
- Android SDK Platform 36。
- Android Build Tools 36.0.0。
- 项目使用 Android Gradle Plugin 8.9.1；仓库的轻量构建脚本无需安装 Gradle。

默认 SDK/JDK 位置为 `~/.local/share/android-dev/sdk` 和 `~/.local/share/android-dev/jdk`。可用 `ANDROID_SDK_ROOT`、`ANDROID_HOME`、`DESK_JDK_HOME` 或 `JAVA_HOME` 指定其他安装位置。

## 构建调试 APK

```bash
bash scripts/build.sh debug
```

输出：`build/desk-buddies-debug.apk`。开发签名保存在 `~/.local/share/android-dev/keys/desk-debug.keystore`。调试 APK 可被 `tests/test_device.py` 使用 `run-as` 验证。

## 构建正式签名 APK

正式签名密钥应由发布者自己生成、备份并安全保管。丢失密钥会阻止后续对同一应用身份进行签名更新。不要把密钥或密码提交到仓库、命令历史或共享聊天。

通过环境变量向构建脚本提供密钥文件、别名和密码：

```bash
export DESK_RELEASE_KEYSTORE='/安全位置/desk-buddies-release.jks'
export DESK_RELEASE_KEY_ALIAS='desk-buddies'
read -rsp 'Keystore password: ' DESK_RELEASE_STORE_PASSWORD; echo
export DESK_RELEASE_STORE_PASSWORD
read -rsp 'Key password: ' DESK_RELEASE_KEY_PASSWORD; echo
export DESK_RELEASE_KEY_PASSWORD
bash scripts/build.sh release
unset DESK_RELEASE_STORE_PASSWORD DESK_RELEASE_KEY_PASSWORD
```

输出：`build/desk-buddies-release.apk`。脚本会使用 `apksigner` 签名并验证 APK。发布前还需检查应用 ID、版本号、权限、设备兼容性、许可证、隐私说明和安装流程。

## 版本号

更新 `app/build.gradle` 中的 `versionCode` 与 `versionName`，同时更新 `scripts/build.sh` 中 aapt2 链接步骤使用的版本号，确保 Gradle 与轻量脚本产物一致。当前版本为 `0.1.0` / version code `1`。

## 安装和更新

通用设备可使用：

```bash
adb install -r build/desk-buddies-debug.apk
```

手机不允许 ADB 安装时，将 APK 推送到手机下载目录后使用系统安装器：

```bash
adb push build/desk-buddies-debug.apk /sdcard/Download/DeskBuddies.apk
adb shell am start -a android.intent.action.VIEW \
  -d file:///sdcard/Download/DeskBuddies.apk \
  -t application/vnd.android.package-archive
```

正式签名包不能覆盖由不同调试密钥签名的 APK。切换签名之前先备份所需数据；不要为安装正式包而卸载现有调试包，除非接受伙伴记录和配对密钥被清除。

## 检查

```bash
bash scripts/test-core.sh
ANDROID_SERIAL=<adb-device-id> python3 tests/test_device.py
```

设备集成测试只能针对调试签名应用运行，因为它通过 `adb run-as` 读取测试认证信息。发布 APK 不应提供这种测试接口。
