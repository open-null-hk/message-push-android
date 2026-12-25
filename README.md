# Message Push Android

基于 Cloudflare Workers 与 WSS 的轻量级 Android 消息推送客户端。支持二进制协议、设备自动注册、前台长连接、断线重连、高优先级通知、SQLite 消息缓存和 GitHub Releases 更新检查。

[![Android CI](https://github.com/open-null-hk/message-push-android/actions/workflows/android.yml/badge.svg)](https://github.com/open-null-hk/message-push-android/actions/workflows/android.yml)
[![Latest Release](https://img.shields.io/github/v/release/open-null-hk/message-push-android)](https://github.com/open-null-hk/message-push-android/releases/latest)

## 下载

前往 [GitHub Releases](https://github.com/open-null-hk/message-push-android/releases/latest)：

- `app-release.apk`：正式构建，使用独立密钥完成 v1、v2、v3 签名。
- `app-debug.apk`：调试构建，使用 Android 调试密钥签名，包含调试能力。

两个 APK 使用不同签名密钥，覆盖安装前请确认签名一致。正式版本的后续更新应继续使用 `app-release.apk`。

## 功能

- Android 13（API 33）及以上，当前 `targetSdk` 为 36。
- 首次启动由 Cloudflare Worker 分配不可预测的 32 字节设备 ID。
- WSS 二进制协议，OkHttp 前台长连接与指数退避重连。
- 连接中、已连接、断开和重连状态同步到界面及前台通知。
- 消息通知使用 `IMPORTANCE_HIGH`、`PRIORITY_MAX`、声音、振动和锁屏公开显示。
- 通知点击后定位并高亮对应消息，不弹出额外对话框。
- SQLite 本地保存消息内容、服务端消息 ID、接收时间和已读状态。
- 浅色短信式消息列表，最新消息置顶。
- 独立连接管理页，支持 Worker 地址配置和设备 ID 复制。
- 每 6 小时检查一次 GitHub Releases，也可手动检查更新。
- 新版本通过 GitHub 官方 APK 地址下载，不涉及第三方更新服务。

## 系统架构

```text
GitHub Pages 控制台
        │ 二进制 HTTP API
        ▼
Cloudflare Worker
        │
        ▼
Durable Object（连接、短期缓存、ACK、回执）
        │ WSS 二进制帧
        ▼
Android 前台服务
        ├── 设备身份本地保存
        ├── 高优先级系统通知
        └── SQLite 消息数据库
```

默认 Worker 地址：

```text
wss://message-push-worker.shanxuns.workers.dev/v1/device
```

后端仓库：[open-null-hk/message-push-worker](https://github.com/open-null-hk/message-push-worker)

前端仓库：[open-null-hk/message-push-web](https://github.com/open-null-hk/message-push-web)

## 设备身份

- 首次连接生成 16 字节随机 Nonce 并发送 `REGISTER` 帧。
- 服务端返回 32 字节设备 ID、16 字节证明和密钥版本。
- 后续连接使用设备 ID 与证明恢复身份。
- 卸载应用或清除数据会删除本地身份，再次启动将分配新的设备 ID。
- 当前系统面向公开、低频、无鉴权场景，设备 ID 不属于登录凭证。

## 本地数据

| 数据 | 保存方式 |
| --- | --- |
| 设备 Nonce、设备 ID、证明 | `SharedPreferences` |
| Worker 地址 | `SharedPreferences` |
| 当前连接状态 | `SharedPreferences` 与界面广播 |
| 已收到消息 | SQLite `messages.db` |
| 更新检查时间 | `SharedPreferences` |

消息数据库位于应用私有目录，卸载应用后由系统删除。

## 构建

### 环境

- JDK 17
- Android SDK 36
- Gradle Wrapper（无需单独安装 Gradle）

```bash
./gradlew assembleDebug assembleRelease
```

构建产物：

```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release-unsigned.apk
```

本地 `assembleRelease` 默认生成未签名 APK。GitHub Actions 会使用正式密钥签名并输出 `app-release.apk`。

## 正式签名

CI 使用 `apksigner` 显式启用：

- v1（JAR signing）
- v2（APK Signature Scheme v2）
- v3（APK Signature Scheme v3）

GitHub 仓库需要配置以下 Secrets：

| Secret | 内容 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | PKCS12 签名密钥的 Base64 |
| `ANDROID_KEYSTORE_PASSWORD` | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 密钥别名 |
| `ANDROID_KEY_PASSWORD` | 私钥密码 |

本地签名备份保存在 `signing/`，该目录已加入 `.gitignore`。请勿将密钥库、密码或 Base64 密钥提交到公开仓库。

## 自动构建与发布

推送 `main`：

- 构建 debug 和 release APK。
- 使用正式密钥签名 release APK。
- 校验 v1、v2、v3 签名。
- 上传 `message-push-apks` 构建产物。

推送 `v*` 标签：

- 执行上述构建和签名流程。
- 创建对应 GitHub Release。
- 自动生成发布说明。
- 同时上传 `app-debug.apk` 和 `app-release.apk`。

发布新版本前，更新 `app/build.gradle.kts` 中的 `versionCode` 和 `versionName`：

```bash
git tag v0.1.3
git push origin v0.1.3
```

标签版本应与 `versionName` 一致，`versionCode` 必须递增。

## GitHub 更新机制

应用请求：

```text
GET https://api.github.com/repos/open-null-hk/message-push-android/releases/latest
```

更新流程：

1. 比较最新标签与当前 `versionName`。
2. 在 Release assets 中查找 `app-release.apk`。
3. 发现新版本后显示更新卡片。
4. 点击“GitHub 下载”打开官方 APK 下载地址。
5. 下载完成后由 Android 系统处理安装确认。

更新检查使用公开 GitHub API，不需要账号或 Token。频繁检查会受到 GitHub API 限流，因此自动检查间隔为 6 小时。

## 权限

| 权限 | 用途 |
| --- | --- |
| `INTERNET` | WSS、推送和 GitHub 更新检查 |
| `POST_NOTIFICATIONS` | Android 13+ 消息通知 |
| `FOREGROUND_SERVICE` | 保持前台推送服务 |
| `FOREGROUND_SERVICE_DATA_SYNC` | 数据同步类型前台服务 |
| `WAKE_LOCK` | 推送连接需要的基础能力 |
| `RECEIVE_BOOT_COMPLETED` | 系统启动后恢复服务 |

通知权限由用户在系统弹窗中授权。通知等级、锁屏显示和后台运行仍受系统设置及厂商策略控制。

## 投递策略

- 在线消息尽力送达，不承诺可靠到达。
- 离线消息由服务端短期缓存，超时删除。
- ACK 仅用于投递状态观测。
- 不使用 FCM 或任何厂商推送通道。
- 应用被强制停止后，需要用户重新打开才能恢复连接。
- 无用户登录、无独立账号体系、无长期消息可靠性承诺。

## 主要代码

```text
app/src/main/java/hk/nullmessage/push/
├── MainActivity.kt          # 短信式消息列表与 GitHub 更新入口
├── ConnectionActivity.kt    # WSS 与设备身份管理
├── MessagePushService.kt    # 前台服务、注册、重连、ACK、通知
├── MessageDatabase.kt       # SQLite 消息存储
├── MessageStore.kt          # 界面状态与广播
├── DeviceCredentials.kt     # 设备身份本地保存
├── Protocol.kt              # 二进制帧与 Varint
└── UpdateChecker.kt         # GitHub Releases 更新检查
```

## 相关链接

- [Android Releases](https://github.com/open-null-hk/message-push-android/releases)
- [Cloudflare Worker 后端](https://github.com/open-null-hk/message-push-worker)
- [Cloudflare Pages 控制台](https://github.com/open-null-hk/message-push-web)
- [open-null-hk 组织](https://github.com/open-null-hk)
