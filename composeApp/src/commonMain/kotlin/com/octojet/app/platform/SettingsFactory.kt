package com.octojet.app.platform

import com.russhwolf.settings.Settings

/** 各平台自己的偏好存储实现（不用 no-arg 工厂，避免 Context 初始化问题） */
expect fun createPlatformSettings(): Settings
