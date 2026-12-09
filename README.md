# OctoJet（Kotlin Multiplatform 重构版）

GitHub 加速下载器 —— 用 **Kotlin Multiplatform + Compose Multiplatform** 从零重构，
共享一套 Kotlin 代码，可编译到 **Android / iOS / 桌面(JVM)** 三端。

## 技术栈

| 分类 | 选型 |
|------|------|
| 语言 | Kotlin 2.0.20 |
| UI | Compose Multiplatform 1.6.11 + Material 3 |
| 网络 | Ktor 2.3.12（请求 + 流式下载） |
| 序列化 | kotlinx.serialization |
| 持久化 | multiplatform-settings |
| 异步 | kotlinx.coroutines |

## 架构（分层）

```
composeApp/
├── commonMain/kotlin/com/octojet/app/
│   ├── models/     数据模型（DownloadTask / Mirror / Release / Repo / UserProfile）
│   ├── data/       GitHubApi（Ktor）、Settings（持久化）
│   ├── state/      AppState / DownloadState / MirrorState / UserState
│   ├── platform/   跨平台抽象（下载引擎 / 文件 IO / 剪贴板 / 打开链接）expect
│   └── ui/         Compose 界面（下载 / 节点 / 用户 / 任务详情）+ 主题
├── androidMain/    Android 实现（actual）+ MainActivity
├── desktopMain/    JVM 桌面实现 + 入口
└── iosMain/        iOS 实现（actual）+ MainViewController
```

## 已实现

- 下载页：输入链接/仓库名 → 搜索仓库（`in:name`）→ Release 列表 → 资产下载
- 下载引擎：Ktor 流式下载 + 进度/速度 + 暂停/续传（Range）+ 删除/打开
- 节点页：镜像增删改、开关、状态着色、直链加速前缀替换
- 用户页：GitHub/GitLab/Gitee 令牌登录、星标、主题色/深色/Material 切换
- 平台抽象：文件写入、剪贴板、打开链接、下载目录

## 构建

### 桌面（JVM，最快验证）
```bash
./gradlew :composeApp:run          # 或 desktopRun
```

### Android
用 Android Studio 打开本目录，或：
```bash
./gradlew :composeApp:assembleDebug
```
产物在 `composeApp/build/outputs/apk/debug/`。签名配置见 `android/app/build.gradle.kts`。

### iOS（仅 macOS + Xcode）
1. 打开 `iosApp/iosApp.xcodeproj`（首次由 KMP 插件生成或手动创建）
2. 先执行 `./gradlew :composeApp:embedAndSignAppleFrameworkForXcode`
3. 在 Xcode 里运行

## 说明

- 下载引擎当前为「单连接流式 + Range 续传」，分段并发（多线程）留待下一版；
- iOS 目标只能在 macOS 上编译（需要 Xcode）。

## 反馈

Siyyane9527@gmail.com
