package org.akanework.gramophone.logic.utils.exoplayer

import android.content.Context

/**
 * PoToken & VisitorData generation moved to the Go backend (ytm_playback.go).
 * Kept as a no-op stub for binary/call-site compatibility.
 */
object PoTokenProvider {
    fun initAsync(context: Context) {
        // No-op: handled on Go backend
    }
}
