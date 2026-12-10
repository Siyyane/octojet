package com.octojet.app.platform

actual fun installOrOpenFile(path: String, isApk: Boolean): Boolean = false

actual fun hasInstallPermission(): Boolean = true
actual fun openInstallPermissionSettings(): Boolean = false
