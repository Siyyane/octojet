<div align="center">

# OctoJet

**GitHub 加速搜索 · 资源下载 · 应用内安装，一个 App 搞定**

多源镜像自动换源 · 下载完整性门禁 · 分片并发 · 断点续传

[![Release](https://img.shields.io/github/v/release/Siyyane/octojet?style=flat-square&color=2ea043&label=release)](https://github.com/Siyyane/octojet/releases/latest)
[![Platform](https://img.shields.io/badge/platform-Android%20%7C%20Desktop%20%7C%20iOS-3b82f6?style=flat-square)](#-支持平台)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.20-7f52ff?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Compose%20Multiplatform-1.6.11-4285f4?style=flat-square)](https://www.jetbrains.com/compose-multiplatform/)
[![Stars](https://img.shields.io/github/stars/Siyyane/octojet?style=flat-square&color=f5b94a)](https://github.com/Siyyane/octojet/stargazers)
[![PRs](https://img.shields.io/badge/PRs-welcome-22d3ee?style=flat-square)](#-贡献)

[**⬇️ 下载最新版**](https://github.com/Siyyane/octojet/releases/latest) · [**节点说明**](#-加速节点) · [**常见问题**](#-常见问题) · [**反馈**](#-反馈)

</div>

---

> **免责声明**
> 本项目仅为个人学习与技术研究使用。App 只做「把公开仓库的公开文件下载得更快」这一件事，不破解、不分发受版权保护的内容。
> 所有加速节点均为第三方公开服务，与本项目无隶属关系，可用性与安全性由节点提供方负责。
> 使用本项目下载的任何内容，请自行确认其授权与合法性；因使用本项目产生的后果由使用者自行承担。

---

## 📸 截图

<div align="center">

| 下载页 | 加速节点 | 用户中心 |
| :---: | :---: | :---: |
| <img src="preview/dark_home.png" width="240"/> | <img src="preview/dark_nodes.png" width="240"/> | <img src="preview/dark_user.png" width="240"/> |

</div>

---

## ✨ 功能

<details open>
<summary><b>🔍 搜索与下载</b></summary>

- 粘贴 GitHub 链接、`owner/repo` 或仓库名即可；链接与 `owner/repo` 走直连解析，不消耗搜索配额
- 中文关键字自动改搜 `name/description/readme` 并按相关度排序，拉丁关键字按星标排序
- Release 列表 → 资产直链 → 一键下载，资产体积与 `digest` 一并读取
- 搜索与仓库详情带缓存（10 分钟），同一关键字重复搜索秒回；详情页两个请求并发拉取
- 进度、速度、剩余字节实时显示；支持暂停、续传、删除、应用内安装

</details>

<details open>
<summary><b>🛡️ 下载完整性门禁</b></summary>

镜像能把三种「不是包」的东西塞给你：几十字节的错误页、限流 JSON、被改写过的包。这里逐个拦：

| 环节 | 做法 |
| --- | --- |
| 传输层 | 只写 `名称.任务ID.part`，`fsync` 后过校验才改名；`Accept-Encoding: identity` 保证长度可信 |
| 协议层 | 非 2xx 直接判失败并回显状态码与响应片段；`206` 必须带匹配的 `Content-Range`；回 `200` 就截断重下 |
| 分片层 | 每段独立校验起点，段内字节数精确匹配，缺口（零字节但长度正确）当场作废 |
| 交付层 | 形态嗅探 + zip EOCD 自洽 + 逐条 CRC + `sha256` 对照 GitHub `digest`，不过不许进安装入口 |
| 换源 | 任一环节失败自动换下一个节点，末位兜底直连 GitHub，全失败才报错并写明原因 |

</details>

<details open>
<summary><b>⚡ 下载性能（1.0.5 新增）</b></summary>

- **按体积分段**：不再固定按线程数切，改成约 8 MB 一段再受线程数封顶。40 MB 的包装 16 条连接只是互相抢带宽，5 段反而更快；小包自动退回单连接
- **攒批写盘**：每段先在内存攒 256 KB 再一次进锁落盘，替代原来每 64 KB 抢一次互斥锁 + 一次 `seek`
- **去重换源**：同一 host 只保留一条备用源；首选源不再出现在自己的兜底列表里，省掉一次必然失败的重试
- **DNS 抖动重试**：`Unable to resolve host` / 连接中断这类抖动重试同一个节点，不再一失败就把所有节点瞬间判死

</details>

<details open>
<summary><b>⚡ 内置 Gopeed 下载核心（1.0.6 新增）</b></summary>

- Android 端接入 Gopeed 原生核心 `libgopeed.so`（arm64）：只保留 HTTP 下载器 + REST，裁掉扩展系统、解压、脚本等用不到的部分，30 MB → 8.4 MB
- Kotlin 侧经本机 `127.0.0.1` 的 REST 驱动任务：创建 / 暂停 / 继续 / 删除；暂停恢复复用同一个任务，断点续传
- **多通道下载**：节点页可设并发连接数（单通道 / 8 / 16 / 32，默认 16）；连接超时 8s、读超时 12s
- 核心收尾前逐条补齐缺失分片，补齐后才标 `done`——镜像对并发连接 403 限流时不再交出缺字节的半成品
- 校验按核心实际写入的文件名查找；启动时清理遗留任务，创建任务前清掉同名 `(1)` 变体
- 低能耗：进度刷新 1s、空闲 2s 休眠、进度落盘每秒最多一次、本机 REST 连接复用

</details>

<details open>
<summary><b>🧭 跟随滚动的沉浸式界面（1.0.5 新增）</b></summary>

- 下滑浏览时状态栏与底部导航一起收起，上滑或回到顶部自动回来
- 位移阈值分正反向（下滑 6 px 响应、上滑 6 px 恢复），手指微颤不会让界面反复闪
- 打开配色面板时状态栏自动放回，退出面板按当前滚动位置还原

</details>

<details open>
<summary><b>🧾 网络路径留痕与复制（1.0.5 新增）</b></summary>

下载记录里每条任务都能点「路径」看到它实际走过的每一次请求，并可一键复制：

- 请求地址（节点前缀 + 完整直链）、HTTP 状态码、响应类型、耗时、字节数
- 被节点重定向过时额外记下落地地址——同一条链路上出现重定向，说明这个节点在中间转手
- 失败的节点也留痕并标出原因（404、回的是网页、sha256 不符），反馈问题直接贴这段文本

</details>

<details open>
<summary><b>📂 已下载文件管理（1.0.6 新增）</b></summary>

- 用户页「已下载文件」列出下过的文件：文件名、大小、来源节点
- 启动与打开面板时扫描 `Download/OctoJet/downloads`，旧文件也会出现在列表里
- APK 条目按安装状态显示「安装」/「打开」+「卸载」；删除会一并清掉公开目录、暂存文件与任务记录
- 同名文件原地覆盖，不再因 MediaStore 唯一约束导致列表为空
- 没有进行中的任务时「正在下载」整块隐藏

</details>

<details open>
<summary><b>🌐 加速节点</b></summary>

- 内置 ghproxy.net / ghfast.top / fastgit.cc / gh-proxy.com / gh.monlor.com / ghp.ci 等常用前缀
- 节点前缀自动归一：带路径、带 query 的脏地址统一收敛成 `https://host/`，避免拼出 `…/go/xxx/https://…` 这种必 404 的地址
- 一键测速：探的是一段真实 `Range` 请求而不是首页，并且回 `text/html` 直接判不可用（首页 200 的站点下不动文件）
- 两轮分级测速：首轮 2.2s 短超时全量快筛，未通过的再用 7s 长超时复测，既不会拖十几秒也不冤枉慢节点
- 列表按「可用 / 待测速 / 不可用」分组，可用的按延迟升序置顶；单行紧凑卡片，44dp 行高
- 从网页抓取镜像时逐个实测一遍，只收真能取出 GitHub 内容的地址；站点内页（`/docs`、`.js`、`.css`）不再被当成节点
- **「一键抓取推荐源」**：内置 `git.hiwiki.org/zh-CN/mirrors` 镜像页，那页把 60+ 个节点放在结构化清单（`proxyNodeKeys`）里，一次可导入全部；实测 66 个候选里 38 个可用
- 增删改、启用开关、批量导入

</details>

<details>
<summary><b>👤 账号与同步</b></summary>

- GitHub / GitLab / Gitee 令牌登录，令牌与账号信息本地持久化，冷启动先恢复再后台校准
- 星标项目同步与管理，点条目直接跳到下载页打开该仓库
- 退出登录只清本地凭据，不动远端任何数据

</details>

<details>
<summary><b>🎨 外观</b></summary>

- 主题色：预设色板 + 色相/鲜艳度自定义调色，全界面即时生效
- 深色 / 浅色，顶栏图标随当前模式切换（浅色太阳 / 深色月亮）
- Material 材质卡片、自定义背景图（相册选择）；浅色模式下加强高光、冷调雾面与底缘反光
- 紧凑单行顶栏；下滑时状态栏与底栏一起收起，上滑或回顶一起回来
- 浮层按内容自适应高度：内容短时不留底部空白，超出上限才在内部滚动
- 输入框整框可点（点空白也聚焦并拉起键盘）+ 一键清除

</details>

---

## 📱 支持平台

| 平台 | 状态 | 说明 |
| --- | :---: | --- |
| Android 8.0+（API 26+） | ✅ 主力 | 分片并发下载、应用内安装、FileProvider 交付 |
| Desktop（JVM） | ✅ 可用 | 开发调试与快速验证；`./gradlew :composeApp:run` |
| iOS | 🧪 实验 | 代码已适配，需 macOS + Xcode 自行编译；`java.util.zip` 缺失，逐条 CRC 校验由 Android / Desktop 承担 |

---

## 🚀 使用

1. 从 [Releases](https://github.com/Siyyane/octojet/releases/latest) 下载 APK 安装（首次安装需允许「安装未知应用」）
2. 打开 App → 粘贴仓库链接或输入仓库名 → 搜索
3. 选中仓库 → 选 Release 与资产 → 选加速节点（或直接点下载自动选）
4. 下载完成后点「安装」；文件同时保存在 `Download/OctoJet/downloads/`，用户页「已下载文件」里可以再次打开或删除
5. 觉得慢就在「节点」页测速，或自己加一条镜像前缀

> 升级提示：1.0.4 起换了签名密钥，与 1.0.2 及更早版本**不能覆盖安装**；1.0.4 → 1.0.6 同密钥可直接升级。跨签名版本请先卸载旧版，或自行用同一把 keystore 重新签名后再发布。

---

## 🧱 技术栈

| 分类 | 选型 |
| --- | --- |
| 语言 | Kotlin 2.0.20 |
| UI | Compose Multiplatform 1.6.11 + Material 3 |
| 网络 | Ktor 2.3.12（请求 + 流式下载 + Range 续传） |
| 序列化 | kotlinx.serialization 1.7.1 |
| 持久化 | multiplatform-settings 1.1.1 |
| 异步 | kotlinx.coroutines 1.8.1 |
| 校验 | 自实现 SHA-256（三端一致）+ `java.util.zip` 逐条 CRC |
| 解压 | 自实现按 `Content-Encoding` 解 gzip / deflate / br（`org.brotli:dec`） |
| 原生核心 | Gopeed 1.9.3（Go，arm64 只保留 HTTP 下载器 + REST，`libgopeed.so`） |
| 构建 | Gradle 8.7 + AGP 8.3.0 |

### 分层

```
composeApp/
├── commonMain/kotlin/com/octojet/app/
│   ├── models/     数据模型（DownloadTask / DownloadSource / Mirror / Release / Repo）
│   ├── data/       GitHubApi（Ktor）、Settings（持久化）
│   ├── state/      AppState / DownloadState / MirrorState / UserState
│   ├── platform/   下载引擎、交付门禁（DownloadVerify / ArtifactGate / Sha256）、文件 IO
│   └── ui/         Compose 界面（下载 / 节点 / 用户 / 任务详情）+ 主题
├── androidMain/    Android 实现（actual）+ MainActivity + Gopeed 核心（cpp / jniLibs）
├── desktopMain/    JVM 桌面实现 + 入口 + 离屏预览渲染器
└── iosMain/        iOS 实现（actual）+ MainViewController
```

---

## 🔧 构建

### 环境要求

- JDK 17
- Android SDK 34（`platforms;android-34`、`build-tools;34.0.0`）
- Gradle 8.7（或直接用仓库自带 wrapper）

### Android

```bash
./gradlew :composeApp:assembleRelease   # 产物：composeApp/build/outputs/apk/release/
./gradlew :composeApp:assembleDebug     # 调试包
```

> debug 与 release 都开着 R8 + 资源裁剪：`material-icons-extended` 有上万枚图标而项目只用到 30 余枚，不裁剪时单个 `classes.dex` 就有 43 MB、APK 18 MB；裁剪后 dex 约 8 MB、APK 约 4 MB（1.0.6 起内置 arm64 原生核心 8.4 MB，整包约 11 MB）。

### 桌面（最快的验证方式）

```bash
./gradlew :composeApp:run
```

### iOS（仅 macOS + Xcode）

```bash
./gradlew :composeApp:embedAndSignAppleFrameworkForXcode
# 然后用 Xcode 打开 iosApp/ 运行
```

### 界面走查（离屏渲染）

```bash
./gradlew :composeApp:renderPreview -Doctojet.previewDir=preview
# 输出 light_* / dark_* / material_* 共 7 张 PNG，不进 APK
```

### 在 ARM64 Linux（含 Termux / proot）上构建

官方 `build-tools` 里的 `aapt2`、`zipalign` 是 x86_64 ELF，在 arm64 上会报 `Exec format error`。用发行版提供的 arm64 版本替换即可：

```bash
apt-get install -y android-sdk-build-tools
cp /usr/lib/android-sdk/build-tools/debian/zipalign $ANDROID_HOME/build-tools/34.0.0/zipalign
# gradle.properties 里加：
# android.aapt2FromMavenOverride=/usr/lib/android-sdk/build-tools/debian/aapt2
```

国内网络建议在 `settings.gradle.kts` 里把阿里云镜像放到 `google()` / `mavenCentral()` 前面。

---

## ❓ 常见问题

<details>
<summary><b>下载显示完成，安装却提示「解析包时出现问题」</b></summary>

1.0.2 及更早的版本不看 HTTP 状态码，镜像返回的几十字节错误页会被当成成品存成 `.apk`。1.0.4 起下载完成即做形态、结构、CRC、sha256 四道校验，不通过会标红并自动换源；旧版留下的坏文件请删掉重下。

</details>

<details>
<summary><b>某个节点一直失败 / 特别慢</b></summary>

节点是第三方公开服务，随时可能限流或下线。到「节点」页点「测速」，按延迟排序即可；也可以手动添加 `https://你的前缀/`，App 会自动归一成根路径并参与换源。

</details>

<details>
<summary><b>为什么不能覆盖安装新版本</b></summary>

Android 要求同一包名的 APK 使用同一把签名密钥。如果你手上的旧包不是用当前发布的密钥签的，就需要先卸载，或者用同一把 keystore 自己重签。

</details>

<details>
<summary><b>下载的文件存在哪里</b></summary>

`/storage/emulated/0/Download/OctoJet/downloads/`。App 内部保留一份 staging 副本用于安装（FileProvider 授权），删除任务时两处一起清理；用户页「已下载文件」也会扫描这个目录。

</details>

---

## 🤝 贡献

欢迎 Issue 与 PR。提交前请确保：

- `./gradlew :composeApp:assembleDebug` 能过
- 涉及下载链路的改动，请附上「坏响应的复现方式」或对应的校验用例
- 不引入闭源依赖，不把第三方节点的密钥/凭据写进仓库

## 🙏 致谢

- [JetBrains Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) · [Ktor](https://ktor.io/) · [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines)
- 各类公开的 GitHub 加速节点提供方

## 📄 授权

代码公开供学习与技术参考。仓库暂未附带开源许可证文件，转载、二次分发或商用前请先联系作者。

---

<div align="center">

**[⬆ 回到顶部](#octojet)** · [反馈](mailto:Siyyane9527@gmail.com)

</div>
