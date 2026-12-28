package com.velodl.app.player

/**
 * Pure Kotlin helpers for VideoPlayer queue navigation and YouTube-style
 * consecutive stacked double-tap seeking (10s -> 20s -> 30s -> ...).
 */
data class PlayerQueueItem(
    val uriString: String,
    val filePath: String? = null,
    val title: String
)

object PlayerQueueLogic {
    fun nextIndex(currentIndex: Int, totalSize: Int): Int? {
        if (totalSize <= 1) return null
        val candidate = currentIndex + 1
        return if (candidate in 0 until totalSize) candidate else null
    }

    fun prevIndex(currentIndex: Int, totalSize: Int): Int? {
        if (totalSize <= 1) return null
        val candidate = currentIndex - 1
        return if (candidate in 0 until totalSize) candidate else null
    }
}

class SeekAccumulator(
    private val stepSeconds: Int = 10,
    private val windowMs: Long = 750L
) {
    var direction: Int = 0
        private set
    var totalSeconds: Int = 0
        private set
    private var lastTapMs: Long = 0L

    /**
     * Registers a seek tap in [dir] (-1 rewind, +1 forward) at [nowMs].
     * Returns the signed accumulated seconds (e.g. +10, +20, +30 or -10, -20).
     */
    fun registerTap(dir: Int, nowMs: Long): Int {
        val safeDir = if (dir < 0) -1 else 1
        val step = stepSeconds.coerceAtLeast(1)
        if (safeDir == direction && (nowMs - lastTapMs) in 0..windowMs) {
            totalSeconds += step
        } else {
            direction = safeDir
            totalSeconds = step
        }
        lastTapMs = nowMs
        return direction * totalSeconds
    }

    fun isActive(nowMs: Long): Boolean =
        direction != 0 && (nowMs - lastTapMs) in 0..windowMs

    fun reset() {
        direction = 0
        totalSeconds = 0
        lastTapMs = 0L
    }
}
