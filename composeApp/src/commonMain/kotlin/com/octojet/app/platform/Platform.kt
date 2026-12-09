package com.octojet.app.platform

/** 各平台差异点统一走 expect/actual */
expect fun currentTimeMillis(): Long
expect fun openUrl(url: String)
expect fun copyToClipboard(text: String)
expect fun readClipboard(): String?
expect fun appVersionName(): String
expect fun downloadDirFor(): String

/** 让状态栏/导航栏图标颜色跟随应用深浅色（透明状态栏时避免白字白底看不见） */
expect fun setSystemBarsAppearance(dark: Boolean)
expect fun setStatusBarHidden(hidden: Boolean)
