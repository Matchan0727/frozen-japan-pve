package jp.contest.winter.cooking

/**
 * 鍋ステーション（DisplayEntity + TextDisplay）の座標オフセット・描画定数。
 */
object NabeLayout {
    const val TICK_INTERVAL: Long = 5L
    const val TEXT_OFFSET_Y: Double = 2.05
    const val TEXT_VIEW_RANGE: Float = 1.25f
    const val INTERACTION_WIDTH: Float = 1.4f
    const val INTERACTION_HEIGHT: Float = 1.3f

    const val ITEM_BASE_Y: Double = 0.92
    const val ITEM_RING_RADIUS: Double = 0.24
    const val ITEM_BOB_AMPLITUDE: Double = 0.04
    const val ITEM_SCALE: Float = 0.42f

    // nabe_bg.png の送り幅（UiGlyphs.PLATE_NABE_BG）
    const val PLATE_BG_WIDTH_PX: Int = 140
}
