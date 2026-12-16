package com.octojet.app.platform

/** 打开已下载文件；.apk 走系统安装器 */
expect fun installOrOpenFile(path: String, isApk: Boolean): Boolean

/** APK installation permission helpers (no-op on platforms that do not install APK files). */
expect fun hasInstallPermission(): Boolean
expect fun openInstallPermissionSettings(): Boolean

/** 读 APK 内的应用包名；解析失败返回 null */
expect fun apkPackageName(path: String): String?

/** 这个包是否已经安装在本机 */
expect fun isPackageInstalled(pkg: String): Boolean

/** 拉起系统的卸载确认框 */
expect fun uninstallPackage(pkg: String): Boolean
