package jp.contest.winter.display.bettermodel

/**
 * アニメーションの再生ループ種別。
 */
enum class PlaybackLoopMode {
    LOOP,
    HOLD,
    ONCE
}

/**
 * [AnimationPlaybackTracker.recordPlayAttempt] の判定結果。
 */
data class PlayDecision(
    val shouldPlay: Boolean,
    val previousAnimationToStop: String? = null
)

/**
 * 同一ループ/HOLDアニメーションの毎tick再始動防止、遷移時の旧カスタムアニメ停止、
 * および未存在アニメーション警告の重複抑止を管理する純粋ロジック。
 */
class AnimationPlaybackTracker {

    private data class PlaybackState(
        var activeAnimation: String? = null,
        var activeMode: PlaybackLoopMode? = null
    )

    private val states = mutableMapOf<String, PlaybackState>()
    private val warnedMissing = mutableSetOf<Pair<String, String>>()

    /**
     * 再生すべきかと、再生前に停止すべき旧カスタムアニメ名を返す。
     */
    fun recordPlayAttempt(
        targetKey: String,
        animationName: String,
        mode: PlaybackLoopMode,
        forceRestart: Boolean = false
    ): PlayDecision {
        val state = states.getOrPut(targetKey) { PlaybackState() }
        val current = state.activeAnimation
        val currentMode = state.activeMode

        // 同一 LOOP / HOLD アニメーションが再生中なら再始動しない
        if (
            !forceRestart &&
            (mode == PlaybackLoopMode.LOOP || mode == PlaybackLoopMode.HOLD) &&
            current == animationName &&
            currentMode == mode
        ) {
            return PlayDecision(shouldPlay = false, previousAnimationToStop = null)
        }

        val isOverlayPair = current != null &&
            current.startsWith("expr_") &&
            animationName.startsWith("expr_")
        val prevToStop = if (
            current != null &&
            current != animationName &&
            !isOverlayPair &&
            !animationName.startsWith("expr_")
        ) {
            current
        } else {
            null
        }

        if (!animationName.startsWith("expr_")) {
            state.activeAnimation = animationName
            state.activeMode = mode
        }
        return PlayDecision(shouldPlay = true, previousAnimationToStop = prevToStop)
    }

    /**
     * 既存呼び出し互換用ヘルパー。
     */
    fun shouldPlay(
        targetKey: String,
        animationName: String,
        effectiveLoop: Boolean,
        forceRestart: Boolean = false
    ): Boolean = recordPlayAttempt(
        targetKey = targetKey,
        animationName = animationName,
        mode = if (effectiveLoop) PlaybackLoopMode.LOOP else PlaybackLoopMode.ONCE,
        forceRestart = forceRestart
    ).shouldPlay

    /**
     * ワンショット（ONCE）再生が完了した際にアクティブ状態をクリアし、
     * 次の AI tick で idle / walk ループへ確実に復帰できるようにする。
     */
    fun onOneShotFinished(targetKey: String, animationName: String) {
        val state = states[targetKey] ?: return
        if (state.activeAnimation == animationName && state.activeMode == PlaybackLoopMode.ONCE) {
            state.activeAnimation = null
            state.activeMode = null
        }
    }

    fun onStopped(targetKey: String, animationName: String) {
        val state = states[targetKey] ?: return
        if (state.activeAnimation == animationName) {
            state.activeAnimation = null
            state.activeMode = null
        }
    }

    fun getActiveAnimation(targetKey: String): String? = states[targetKey]?.activeAnimation

    fun getActiveMode(targetKey: String): PlaybackLoopMode? = states[targetKey]?.activeMode

    /**
     * 未存在アニメーション警告を (modelId, animationName) ごとに1回だけ許可する。
     */
    fun shouldWarnMissing(modelId: String, animationName: String): Boolean =
        warnedMissing.add(modelId to animationName)

    fun clearTarget(targetKey: String) {
        states.remove(targetKey)
    }

    fun clearAll() {
        states.clear()
        warnedMissing.clear()
    }
}
