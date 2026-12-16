package com.octojet.app.platform

import java.awt.Desktop
import java.io.File

actual fun installOrOpenFile(path: String, isApk: Boolean): Boolean {
    return runCatching {
        Desktop.getDesktop().open(File(path))
        true
    }.getOrElse { false }
}

actual fun hasInstallPermission(): Boolean = true
actual fun openInstallPermissionSettings(): Boolean = false

actual fun apkPackageName(path: String): String? = null
actual fun isPackageInstalled(pkg: String): Boolean = false
actual fun uninstallPackage(pkg: String): Boolean = false
