package jp.contest.winter.ui.hud

import jp.contest.winter.api.ZoneId

internal enum class ZoneDisplayMeta(val title: String, val short: String, val color: Int, val description: String) {
    BASE_TOWN("山麓の町（拠点）", "拠点", 0x3DC48C, "大囲炉裏の暖かさがある安全地帯"),
    MOUNTAIN("雪山エリア", "雪山", 0x7CC3E8, "薪や山の幸が豊富な冷える山道"),
    BRIDGE_RIVER("凍河の大橋", "大橋", 0x4DA6FF, "冷たい風が吹き抜ける橋"),
    CITY("凍てついた市街地", "市街地", 0xF05A28, "極寒＆吹雪の野盗が徘徊する危険地帯"),
    CAVE("極寒の採掘洞窟", "洞窟", 0xA78BFA, "鉱脈が眠る坑道・奥の底冷えに注意"),
    FIELD("雪原", "雪原", 0x94A3B8, "");

    companion object {
        fun of(zone: ZoneId?) = zone?.let { valueOf(it.name) } ?: FIELD
    }
}

internal class PlayerZoneTracker {
    var current = ZoneDisplayMeta.FIELD
        private set
    private var lastCheck = -10L
    fun shouldCheck(tick: Long, contextChanged: Boolean): Boolean {
        if (!contextChanged && tick - lastCheck < 10L) return false
        lastCheck = tick
        return true
    }

    private var initialized = false
    private var pending: ZoneDisplayMeta? = null
    private var since = 0L
    private var notified: Long? = null

    /** 確定した現在地は通知のクールダウン中も更新する。 */
    fun observe(zone: ZoneId?, tick: Long, silent: Boolean = false): Boolean {
        val next = ZoneDisplayMeta.of(zone)
        if (!initialized || silent || next == current) {
            initialized = true
            current = next
            pending = null
            return false
        }
        if (pending != next) {
            pending = next
            since = tick
            return false
        }
        if (tick - since < 20) return false
        current = next
        pending = null
        if (notified?.let { tick - it < 80 } == true) return false
        notified = tick
        return true
    }
}
