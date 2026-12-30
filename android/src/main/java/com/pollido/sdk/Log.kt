package com.pollido.sdk

import android.util.Log as AndroidLog

internal object Log {
    private const val TAG = "Pollido"

    @Volatile var enabled = false

    fun debug(message: String) {
        if (enabled) AndroidLog.d(TAG, message)
    }

    fun warn(message: String) {
        AndroidLog.w(TAG, message)
    }
}
