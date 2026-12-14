package com.octojet.app.platform

/** 各平台差异点统一走 expect/actual */
expect fun currentTimeMillis(): Long
expect fun openUrl(url: String)
expect fun copyToClipboard(text: String)
expect fun readClipboard(): String?
expect fun appVersionName(): String

/**
 * 把当前日志镜像到公开可见的 `Download/OctoJet/logs/octojet.log`，返回该路径（失败返回 null）。
 * 应用启动与导出时各调一次，保证文件管理器里那份是最新的。
 */
expect fun publishLogToPublic(): String?

/** 把升级前散落在旧位置的日志迁到新目录，只做一次，失败不影响启动 */
expect fun migrateLegacyLog()
expect fun downloadDirFor(): String

/** 让状态栏/导航栏图标颜色跟随应用深浅色（透明状态栏时避免白字白底看不见） */
expect fun setSystemBarsAppearance(dark: Boolean)
expect fun setStatusBarHidden(hidden: Boolean)
