package com.octojet.app.platform

/** 打开已下载文件；.apk 走系统安装器 */
expect fun installOrOpenFile(path: String, isApk: Boolean): Boolean

/** APK installation permission helpers (no-op on platforms that do not install APK files). */
expect fun hasInstallPermission(): Boolean
expect fun openInstallPermissionSettings(): Boolean
