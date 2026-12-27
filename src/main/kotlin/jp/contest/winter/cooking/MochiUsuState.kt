package jp.contest.winter.cooking

import jp.contest.winter.skill.SkillPassiveBonus
import java.util.UUID
import kotlin.math.roundToInt

enum class MochiUsuStatus { IDLE, POUNDING, READY }
enum class MochiUsuPhase { POUND, TURN }
enum class MochiUsuHit { IGNORED, MISS, JUST, COOPERATIVE_JUST }

/**
 * 餅つきの進行状態。時刻はステーション共通スケジューラの経過 tick で扱う。
 */
class MochiUsuState {
    companion object {
        const val BEAT_TICKS = 25L
        const val JUST_TICKS = 10L
        const val BASE_AMOUNT = 8
        const val MAX_AMOUNT = 16
    }

    var status = MochiUsuStatus.IDLE
        private set
    var phase = MochiUsuPhase.POUND
        private set
    private var progressPoints = 0.0
    val progressPercent: Int get() = if (status == MochiUsuStatus.READY) 100 else progressPoints.roundToInt().coerceAtMost(99)
    val progress: Double get() = progressPoints / 100.0
    var combo = 0
        private set
    private var bonusAmount = 0
    val qualityMultiplier: Double get() = (BASE_AMOUNT + bonusAmount).toDouble() / BASE_AMOUNT
    /** 今つき始めている一臼の完成品。 */
    var product = MochiUsuProduct()
        private set
    /** コンボと協力の成績（0〜8）を、完成品ごとの最低〜最高個数に割り当てる。 */
    val completedAmount: Int
        get() = product.amount.first +
            (product.amount.last - product.amount.first) * bonusAmount / (MAX_AMOUNT - BASE_AMOUNT)
    var lastOperatorId: UUID? = null
        private set

    private var firstBeatTick = 0L
    private var acceptedBeat = -1L
    private var successfulHits = 0
    private var progressMultiplier = 1.0
    private var cooperationUntilTick = 0L

    fun start(now: Long, product: MochiUsuProduct = MochiUsuProduct(), cookingLevel: Int = 0) {
        if (status != MochiUsuStatus.IDLE) return
        this.product = product
        progressMultiplier = SkillPassiveBonus.mochiProgressMultiplier(cookingLevel)
        status = MochiUsuStatus.POUNDING
        firstBeatTick = now + BEAT_TICKS
    }

    fun isJustWindow(now: Long): Boolean {
        val elapsed = now - firstBeatTick
        return status == MochiUsuStatus.POUNDING && elapsed >= 0 &&
            elapsed % BEAT_TICKS < JUST_TICKS && elapsed / BEAT_TICKS != acceptedBeat
    }

    fun isCooperationVisible(now: Long): Boolean = now < cooperationUntilTick

    fun operate(playerId: UUID, input: MochiUsuPhase, now: Long): MochiUsuHit {
        if (status != MochiUsuStatus.POUNDING) return MochiUsuHit.IGNORED
        val elapsed = now - firstBeatTick
        val beat = elapsed / BEAT_TICKS
        // 同じ拍の追加入力は、成功やミスとして再判定しない。
        if (elapsed >= 0 && beat == acceptedBeat) return MochiUsuHit.IGNORED
        val previousOperator = lastOperatorId
        lastOperatorId = playerId
        if (input != phase || !isJustWindow(now)) {
            combo = 0
            cooperationUntilTick = 0
            return MochiUsuHit.MISS
        }

        val cooperative = combo > 0 && previousOperator != null && previousOperator != playerId
        acceptedBeat = beat
        successfulHits++
        combo++
        var gain = 10
        if (combo % 3 == 0) bonusAmount++
        if (cooperative) {
            gain += 4
            bonusAmount += 2
            cooperationUntilTick = now + BEAT_TICKS
        }
        bonusAmount = bonusAmount.coerceAtMost(MAX_AMOUNT - BASE_AMOUNT)
        progressPoints = (progressPoints + gain * progressMultiplier).coerceAtMost(100.0)
        phase = if (successfulHits % 3 == 2) MochiUsuPhase.TURN else MochiUsuPhase.POUND
        if (progressPoints >= 100.0) complete()
        return if (cooperative) MochiUsuHit.COOPERATIVE_JUST else MochiUsuHit.JUST
    }

    fun complete() {
        status = MochiUsuStatus.READY
        progressPoints = 100.0
    }

    fun reset() {
        status = MochiUsuStatus.IDLE
        product = MochiUsuProduct()
        phase = MochiUsuPhase.POUND
        progressPoints = 0.0
        progressMultiplier = 1.0
        combo = 0
        bonusAmount = 0
        lastOperatorId = null
        firstBeatTick = 0
        acceptedBeat = -1
        successfulHits = 0
        cooperationUntilTick = 0
    }
}
