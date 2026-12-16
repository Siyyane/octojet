package com.octojet.app.platform

actual fun installOrOpenFile(path: String, isApk: Boolean): Boolean = false

actual fun hasInstallPermission(): Boolean = true
actual fun openInstallPermissionSettings(): Boolean = false

actual fun apkPackageName(path: String): String? = null
actual fun isPackageInstalled(pkg: String): Boolean = false
actual fun uninstallPackage(pkg: String): Boolean = false
