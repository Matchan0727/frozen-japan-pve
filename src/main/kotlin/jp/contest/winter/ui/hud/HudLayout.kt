package jp.contest.winter.ui.hud

import net.kyori.adventure.bossbar.BossBar

/**
 * カスタムフォント HUD 4スロットのピクセル配置・色・更新間隔定数。
 * 実機スクリーンショットを見ながらの微調整はこのファイル1箇所で行う。
 */
object HudLayout {
    // ---- BossBar 共通設定（リソースパックで透明化した白バーを使用） ----
    val BOSSBAR_COLOR: BossBar.Color = BossBar.Color.WHITE
    val BOSSBAR_OVERLAY: BossBar.Overlay = BossBar.Overlay.PROGRESS
    const val BOSSBAR_PROGRESS: Float = 0.0f

    // ---- BossBar #1: 上部常時トップバー ----
    // topbar_left.png / topbar_right.png は各 190px × 16px（内側枠線なし）。
    // bitmap 送り幅 +1px を -1px で相殺すると、重なりも隙間もゼロで 380px（全体送り幅 381px）の継ぎ目なし背景になる。
    const val TOPBAR_HALF_ADVANCE_PX: Int = 191
    const val TOPBAR_JOIN_SHIFT_PX: Int = -1
    const val TOPBAR_TOTAL_WIDTH_PX: Int = TOPBAR_HALF_ADVANCE_PX * 2 + TOPBAR_JOIN_SHIFT_PX
    const val TOPBAR_MIN_SIDE_PAD_PX: Int = 8
    const val TOPBAR_SECTION_GAP_PX: Int = 10
    const val TOPBAR_RIGHT_GAP_PX: Int = 10

    // ---- BossBar #2: 警告 / イベントトースト ----
    // toast_left.png / toast_right.png は各 170px × 16px（内側枠線なし）。
    // bitmap 送り幅 +1px を -1px で相殺すると、継ぎ目なしの 340px（全体送り幅 341px）背景になる。
    const val TOAST_HALF_ADVANCE_PX: Int = 171
    const val TOAST_JOIN_SHIFT_PX: Int = -1
    const val TOAST_TOTAL_WIDTH_PX: Int = TOAST_HALF_ADVANCE_PX * 2 + TOAST_JOIN_SHIFT_PX
    const val TOAST_MIN_SIDE_PAD_PX: Int = 8
    const val TOAST_ICON_GAP_PX: Int = 4

    // ---- グリフ送り幅（動的中央揃え計算用） ----
    const val ICON_ADVANCE_PX: Int = 11
    const val BAR_ADVANCE_PX: Int = 65

    // ---- ActionBar: 下部常時ステータス ----
    const val ACTIONBAR_SECTION_GAP_PX: Int = 10
    const val ACTIONBAR_BAR_GAP_PX: Int = 4
    const val ACTIONBAR_ICON_GAP_PX: Int = 2
    const val ACTIONBAR_REFRESH_INTERVAL_TICKS: Long = 20L
    const val DEFAULT_MOCHI_AMMO_CAP: Int = 16

    // ---- Sidebar: 右端常時スコアボード ----
    const val SIDEBAR_TITLE_MINI: String = "<gold><bold>【拠点状況】</bold></gold>"
    const val REPAIR_POOL_DISPLAY_CAP: Int = 50
    const val SIDEBAR_LINE_COUNT: Int = 3

    // ---- 共通スケジューラ周期 ----
    const val HUD_TICK_INTERVAL: Long = 5L

    /**
     * Minecraft デフォルトフォント（日本語含む）の描画幅をピクセル単位で概算する。
     */
    fun estimateTextWidthPx(text: String): Int = text.sumOf { ch ->
        when {
            ch == ' ' -> 4
            ch == ':' || ch == '.' || ch == '!' || ch == 'i' || ch == 'l' -> if (ch == 'i' || ch == 'l') 4 else 2
            ch == '1' -> 4
            ch.code < 128 -> 6
            else -> 9
        }
    }
}
