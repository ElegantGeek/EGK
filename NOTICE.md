# NOTICE

EGK — Elegant Geek Keep 3.1.0

- 本项目的纯通知驱动保活框架（前台服务、通知补发、退避重启、看门狗、ColorOS 设置引导）为独立实现；早期保活思路参考本机 WPSNoteMcp 项目，3.0 已移除其音频保活实现。
- `libs/libxposed-api-102.jar` 为 libxposed API 102 编译期依赖，版权归 libxposed 项目所有（Apache-2.0），仅用于编译 `EgkXposed` 与示例，不打包进核心库产物。
- Android SDK 的 `android.jar` 仅作为编译期依赖，不随 SDK 分发。