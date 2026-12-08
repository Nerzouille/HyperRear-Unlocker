// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear

/** Debug logging under one tag, on in debug builds or when turned on in About. Messages are built only when on. */
object Log {
    const val TAG = "HyperRear"

    @Volatile
    var enabled: Boolean = BuildConfig.DEBUG

    inline fun d(message: () -> String) {
        if (enabled) android.util.Log.d(TAG, message())
    }

    fun w(
        message: String,
        error: Throwable? = null,
    ) {
        android.util.Log.w(TAG, message, error)
    }
}
