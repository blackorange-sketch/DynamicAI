package com.dynamicai.launcher.overlay

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Швидкість прокрутки списків лаунчера (px/мс) — для «нахилу» персонажа в острові
 * (за мотивами Island: капсула відхиляється від швидкості скролу і пружно вирівнюється).
 */
object ScrollPulse {
    private val _v = MutableSharedFlow<Float>(extraBufferCapacity = 8)
    val velocity: SharedFlow<Float> = _v.asSharedFlow()
    private var lastT = 0L

    fun feed(dy: Float) {
        if (dy == 0f) return
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastT).coerceIn(8L, 48L)
        lastT = now
        _v.tryEmit(dy / dt)
    }
}
