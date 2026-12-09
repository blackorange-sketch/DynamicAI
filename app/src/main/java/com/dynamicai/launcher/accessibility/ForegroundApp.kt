package com.dynamicai.launcher.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Пакет активного додатка за подіями служби спецможливостей (порожньо — невідомо). */
object ForegroundApp {
    private val _pkg = MutableStateFlow("")
    val pkg: StateFlow<String> = _pkg.asStateFlow()
    fun set(p: String) { if (_pkg.value != p) _pkg.value = p }
}
