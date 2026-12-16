# Stay 贡献指南

欢迎为 Stay 做出贡献！在提交 Issue 或 Pull Request 前，请先阅读本指南。

## 开发环境

- JDK 17
- Android SDK 37.1
- Gradle 9.9.2
- AGP 9.4.1
- Kotlin 2.4.20

## 构建

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

## 发布签名

Release 构建使用外置签名，不在仓库内保存密钥。在项目根目录创建 `keystore.properties`：

```properties
storeFile=keystore/stay-release.jks
storePassword=...
keyAlias=stay
keyPassword=...
```

没有该文件时，`assembleRelease` 会生成未签名 APK。

## 项目结构

| 目录 | 说明 |
| --- | --- |
| `app/src/main/java/com/stay/core` | 共享状态、配置与工具 |
| `app/src/main/java/com/stay/hook` | 微信 Hook 实现 |
| `app/src/main/java/com/stay/group` | 对话分组 |
| `app/src/main/java/com/stay/dex` | DexKit 符号解析 |
| `app/src/main/java/com/stay/liquidglass` | 液态玻璃底栏 |
| `app/src/main/java/com/stay/ui` | 模块 App 界面（Miuix / COUI） |

## 提交规范

- 提交信息使用中文，采用 `feat:` / `fix:` / `chore:` 等前缀
- 一个 PR 只做一件事，描述清楚改动范围和验证方式
- 改动后至少确保 `./gradlew :app:compileDebugKotlin` 编译通过
- 不要提交 `local.properties`、构建产物或本地调试文件

## 反馈问题

提交 Issue 时请附上：机型、Android 版本、微信版本、模块版本，以及复现步骤（可附导出的日志）。

Telegram 群组：<https://t.imem.me/QiuYestay>
