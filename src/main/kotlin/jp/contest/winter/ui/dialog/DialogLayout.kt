package jp.contest.winter.ui.dialog

import net.kyori.adventure.text.event.ClickCallback
import java.time.Duration

/**
 * Paper Dialog API 全画面（MVP 5画面＋カスタム設定）のレイアウト・サイズ・コスト調整定数。
 * 実機確認時の幅・カラム数・強化コスト微調整はこのファイル1箇所で行う。
 */
object DialogLayout {
    const val BUTTON_WIDTH_WIDE: Int = 180
    const val BUTTON_WIDTH_MEDIUM: Int = 135
    const val BUTTON_WIDTH_SMALL: Int = 110
    const val SLIDER_WIDTH: Int = 220

    const val COLUMNS_TWO: Int = 2
    const val COLUMNS_THREE: Int = 3

    const val HEARTH_UPGRADE_FIREWOOD_COST: Int = 3
    const val HEARTH_UPGRADE_SCRAP_COST: Int = 3
    const val HEARTH_UPGRADE_HP_BONUS: Double = 30.0
    const val HEARTH_UPGRADE_RADIUS_BONUS: Double = 2.0

    val CALLBACK_LIFETIME: Duration = Duration.ofMinutes(5)

    /**
     * ボタンごとに独立した ClickCallback.Options を生成する（共有消費を防止）。
     */
    fun freshOptions(): ClickCallback.Options =
        ClickCallback.Options.builder()
            .uses(1)
            .lifetime(CALLBACK_LIFETIME)
            .build()
}
