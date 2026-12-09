package com.octojet.app.platform

import androidx.compose.runtime.Composable

/** 系统返回键（Android）；其他平台为空实现 */
@Composable
expect fun AppBackHandler(enabled: Boolean, onBack: () -> Unit)
