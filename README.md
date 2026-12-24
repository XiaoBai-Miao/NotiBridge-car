# NotiBridge

## Introduction

NotiBridge is an Android application designed to read notifications from an iOS device using the Apple Notification Center Service (ANCS) over Bluetooth Low Energy (BLE). It can then display these notifications or forward them to other iOS devices using the [Bark](https://github.com/Finb/Bark) notification service. This project allows an Android device to act as a bridge for ANCS notifications.

---

## 简介

NotiBridge 是一个 Android 应用程序，旨在使用苹果通知中心服务（ANCS）通过低功耗蓝牙（BLE）读取来自 iOS 设备的通知。它可以显示这些通知，或使用 [Bark](https://github.com/Finb/Bark) 通知服务将它们转发到其他 iOS 设备。该项目允许 Android 设备作为 ANCS 通知的桥梁。

## Features

-   **Scan for BLE Devices:** Discover nearby Bluetooth Low Energy peripherals.
-   **Connect to iOS:** Establish a connection with an iOS device that is advertising the ANCS service.
-   **Receive Notifications:** Capture and parse notifications sent from the iOS device.
-   **Notification Forwarding:** Forwards incoming notifications to other iOS devices via the Bark service.

---

## 功能

-   **扫描 BLE 设备:** 发现附近的低功耗蓝牙外围设备。
-   **连接至 iOS:** 与正在广播 ANCS 服务的 iOS 设备建立连接。
-   **接收通知:** 捕获并解析从 iOS 设备发送的通知。
-   **通知转发:** 通过 Bark 服务将接收到的通知转发到其他 iOS 设备。

## How to Build

1.  Clone this repository.
2.  Open the project directory in Android Studio.
3.  The IDE should automatically sync the project with the Gradle files.
4.  Select the `ancs` run configuration and build the project.

---

## 如何构建

1.  克隆此仓库。
2.  在 Android Studio 中打开项目目录。
3.  IDE 应自动与 Gradle 文件同步项目。
4.  选择 `ancs` 运行配置并构建项目。

## Acknowledgements

This project is based on and inspired by the work of [brookwillow/ANCSReader](https://github.com/brookwillow/ANCSReader). Many thanks to the original author for their contribution.
Also thanks to [Bark](https://github.com/Finb/Bark) for providing the notification forwarding service.

---

## 致谢

该项目基于 [brookwillow/ANCSReader](https://github.com/brookwillow/ANCSReader) 并受其启发。非常感谢原作者的贡献。
同时也感谢 [Bark](https://github.com/Finb/Bark) 提供了通知转发服务。

## Disclaimer

This application has been primarily tested on a Redmi K60 device. Long-term stability has not been thoroughly evaluated, and it is currently considered a functional test version. Contributions and Pull Requests are highly welcome!

---

## 免责声明

本应用程序主要在 Redmi K60 设备上进行过测试。尚未进行长时间稳定性评估，目前属于功能测试版本。欢迎提交贡献和 Pull Request！

---

## Car Head Unit Edition / 车机版增强功能

针对 Android 9 车机（仪表盘悬浮通知）的定制版本，基于纯 Java/View 实现，APK 约 4.8 MB：

- **悬浮通知气泡**：收到 iPhone ANCS 通知后以悬浮窗显示，可自定义显示屏幕（`displayId`）、X/Y 位置、宽/高、自动消失时长（0 = 不消失）
- **未连接蓝牙也可配置**：点击右上角 🔧 打开悬浮通知设置，支持实时 5 秒预览；长按 🔧 进入 Bark API Key 设置
- **蓝牙设备名优化**：优先从广播 `ScanRecord` 读取 UTF-8 中文名；无名称设备按 ANCS UUID / MAC 后缀标注为 `iPhone (ANCS) · xxxx` 或 `BLE 设备 · xxxx`；GATT 连接后读取 `0x2A00` 设备名并回填
- **开机自启与保活**：`BootReceiver` 监听 `BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`，断线自动重连上次设备，前台服务 + 请求电池优化豁免
- **车机平台签名**：若本机存在 platform keystore 则自动使用平台签名构建；可通过 `-PplatformKeyStore=<path>` 或环境变量 `NOTIBRIDGE_PLATFORM_KEYSTORE` 指定，否则自动回退 debug 签名
- **车机化 UI（v1.9）**：标题栏、列表、卡片、对话框全部放大字号与触控区域（按钮 ≥60dp 高），所有可点击按钮集中在**左侧**便于驾驶位盲操；新增深色「状态/保活」自检页
- **强化保活与自启（v1.9）**：前台服务 + `PARTIAL_WAKE_LOCK` + 30 秒 `AlarmManager.setAndAllowWhileIdle` 心跳看门狗 + 断线指数退避重连 + 开机/解锁/蓝牙开启/ACL 连接触发 + `onTaskRemoved` / 服务被杀后定时自动拉起；状态页可一键检查悬浮窗、电池白名单、自启动、蓝牙与通知权限并手动重启服务
- **音频与 ANCS 同地址连接（v1.10）**：双模车机同时存在经典蓝牙（A2DP/通话，音乐）与 BLE（ANCS 通知）两个蓝牙身份；App 优先采用当前 A2DP/HEADSET 已连设备的 MAC 发起 `TRANSPORT_LE` 连接，让 iPhone 把通知与音频视为同一台设备，避免「通知能显示但蓝牙音乐无声」；若该地址无法建立 ANCS，自动回退到用户选择的 BLE 地址
- **大屏自适应气泡（v1.11）**：按目标屏幕像素宽度自动缩放字号/内边距/关闭按钮（1920×720 车机屏约 2 倍，标题 34sp、正文 28sp、卡片宽约 700~900px），并保护旧的过小宽高设置；设置面板新增「气泡整体缩放 %」和「一键适配 12.3寸 1920×720 车机屏」预设按钮
- **强制音频蓝牙开关（v1.12）**：「状态/保活」页新增开关「强制只连正在播放音频的蓝牙设备」；开启后 ANCS 严格锁定当前 A2DP/HEADSET 设备地址，绝不回退到 BLE 备用地址，音频设备变化时自动切换重连，彻底避免通知弹出时蓝牙音乐无声；关闭时恢复 v1.10 的自动优先 + 回退策略

### 构建

```bash
./gradlew assembleRelease
```

输出位于 `ancs/build/outputs/apk/release/ancs-release.apk`。
