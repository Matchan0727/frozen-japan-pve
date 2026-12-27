package jp.contest.winter.ui.dialog

import jp.contest.winter.api.SeasonStage
import jp.contest.winter.combat.WaveRules
import jp.contest.winter.core.LobbyVoteEngine
import jp.contest.winter.skill.SkillXpConfig
import jp.contest.winter.temp.TemperatureLogic
import jp.contest.winter.ui.engine.Overlay
import jp.contest.winter.ui.engine.UiClickRouter
import jp.contest.winter.ui.engine.UiScreen
import jp.contest.winter.ui.engine.field
import jp.contest.winter.ui.engine.guideTextWidth
import jp.contest.winter.ui.engine.screens
import jp.contest.winter.ui.engine.withSelection
import jp.contest.winter.world.HearthHealLimit
import org.bukkit.entity.Player
import java.math.BigDecimal
import java.text.BreakIterator
import java.util.Locale

internal data class GuideSettings(
    val limit: HearthHealLimit,
    val hearthLevel: Int,
    val skills: SkillXpConfig,
    val waves: Map<SeasonStage, WaveRules>
) {
    private fun number(value: Double) = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    fun healing(): String {
        val ratio = BigDecimal.valueOf(limit.maxHpRatio).movePointRight(2).stripTrailingZeros().toPlainString()
        val fixed = if (limit.maxAmount > 0) "・上限${number(limit.maxAmount)}HP" else ""
        return "直近${limit.windowSeconds}秒で最大HPの$ratio%まで$fixed"
    }

    fun timing(): String {
        val stages = listOf(SeasonStage.SHIWASU, SeasonStage.SHOGATSU, SeasonStage.SETSUBUN)
        return stages.joinToString(" → ") { stage -> waves.getValue(stage).let { "${it.grace}/${it.rest}" } }
    }
}

internal enum class GuideTab(val label: String, val tip: String) {
    FLOW("遊び方・流れ", "大囲炉裏を守ろう！ HPがゼロになると敗北"),
    HEAT("体温・防寒・救助", "ゲージが青くなる前に、暖を取ろう"),
    BASE("拠点・資源・移動", "薪を集め、仲間と分担して拠点を強化"),
    CRAFT("調理・クラフト・スキル", "まずは米を臼へ。餅は武器の弾にもなる"),
    COMBAT("武器・敵・戦闘", "雪鬼が口を開けたら、餅で大技を止めよう"),
    HELP("操作・Q&A", "迷ったら /winter guide でいつでも開ける");

    val action: String get() = name.lowercase()

    fun rows(s: GuideSettings): List<Pair<String, String>> = when (this) {
        FLOW -> listOf(
            "ロビー" to "時計を右クリック → 時間設定に投票 → 準備OK",
            "出撃" to "対象者の半数以上でカウント開始。全員で短縮",
            "師走" to "山で薪を集め、市街地の野盗から食材を入手",
            "正月" to "拠点への襲撃が始まる。柵と火を守ろう",
            "次の節へ" to "師走・正月は布団を右クリック。全員就寝か時間切れ",
            "節分" to "時間無制限。第1波を倒し、第2波の雪鬼を倒すと立春！",
            "襲撃" to "各波の敵を全滅させると休憩後に次の波",
            "各節の準備/休憩（秒）" to s.timing(),
            "途中参加" to "師走・正月は参戦、節分以降は観戦",
            "立春" to "散策や記念おみくじを楽しみ、結果画面で帰還投票"
        )
        HEAT -> listOf(
            "体温" to "暖かい橙 → 黄 → 水色 → 青。0で氷漬け",
            "危険" to "霜と移動低下、さらに冷えると震えと心音",
            "暖を取る" to "大囲炉裏に近づく・温かい大鍋料理を食べる",
            "洞窟" to "最奥の温泉は湯気が目印。地熱ドーム内で温まる",
            "カイロ" to "右クリックで耐寒力アップ。再使用で時間更新",
            "防寒着" to "右クリックか防具欄への装備で全身に反映",
            "氷漬け" to "氷を叩くか、温かい汁物を持って右クリックで解凍",
            "HP切れ" to "仲間の近くでスニークを続けるか、繰り返し右クリック",
            "凍結救助" to "町内会が${TemperatureLogic.NORMAL_RESCUE_TICKS / 20}秒で救助。全員行動不能なら${TemperatureLogic.FAST_RESCUE_TICKS / 20}秒",
            "町内会" to "ソロ・全員ダウン時は救急搬送で囲炉裏へ"
        )
        BASE -> listOf(
            "大囲炉裏" to "薪・スクラップなどを持ち右クリックで共同納品",
            "強化" to "Lv1～${s.hearthLevel}。空手で進捗確認。必要数が揃うと自動強化",
            "納品回復" to s.healing(),
            "回復" to "備長炭・湯の花を納品。強化時の回復と自然回復は別枠",
            "雪山" to "原木から薪、時々きのこ。市街地では野盗から資材",
            "洞窟" to "石炭鉱石から備長炭、鉄鉱石からスクラップ",
            "湯の花" to "金鉱石・真上に水のないマグマブロックを採掘",
            "軽トラ" to "右クリックで配備。キャビンで乗車、荷台で収納",
            "2人乗り" to "WASDで運転・薄雪を除雪。Spaceで制動、Shiftで降車",
            "賽銭箱" to "古銭などで右クリック抽選。空手かShift＋右で一覧",
            "立春" to "参加者は立ったまま空手で右クリック。一人一回無料"
        )
        CRAFT -> listOf(
            "サイドバー" to "料理Lv0～${s.skills.cookingCumulativeExp.lastIndex}・技術Lv0～${s.skills.techCumulativeExp.lastIndex}。成長でレシピ解放",
            "スキル効果" to "Lv毎 技術は採掘+4%／料理は鍋時間-3%、餅進捗+3.5%",
            "料理XP" to "臼・大鍋で完成品を受け取る、工房で餅弾を作る",
            "技術XP" to "伐採・採掘・囲炉裏や修復所への納品・囲炉裏強化",
            "技術XP" to "町内の防衛柵設置・工房の技術クラフトでも獲得",
            "餅つき臼" to "米や雪中野菜を持ち右クリック。空手なら材料一覧",
            "合図" to "右でつく、Shift＋右で返す。完成後は右で回収",
            "大鍋" to "雪中野菜や魚などを右クリックで投入。最大4枠・順不同",
            "混ぜる" to "合図で右クリック。完成後も右クリックで回収",
            "レシピ帳" to "鍋をShift＋右クリック。空の鍋なら空手でも開く",
            "作業場" to "分類と前後の矢印でページ移動 → 品を選択 → 製作"
        )
        COMBAT -> listOf(
            "近接" to "剣などを持つと副手に自動で盾。右クリックで防御",
            "餅ランチャー" to "右クリックで発射、Shift＋右クリックで弾を変更",
            "弾の順番" to "つきたて餅 → 焼き餅 → ずんだ餅 → 最初へ",
            "どすこい" to "左クリックで餅を消費。前方を衝撃波で押し返す",
            "口開き" to "開いた口を餅で狙う。雪鬼の大技も中断できる",
            "豆まきマシンガン" to "右長押しで福豆を連射。雪鬼・子分に特効",
            "福豆" to "工房・臼・野盗・子分・採取のおまけ・節分の支給",
            "野盗・子分" to "柵を壊される前に倒す。素早い子分を放置しない",
            "雪鬼" to "岩と飛び込みを横に避け、召喚された子分も迎撃",
            "冬熊" to "山の縄張りを守る。拠点は襲わないので離れよう"
        )
        HELP -> listOf(
            "本を開く" to "通常は本を手に持って右クリック。/winter guide でも開ける",
            "場所変更" to "本のある枠から所持欄の中だけで移動。クリックや数字キーで操作",
            "開始前" to "時計で準備OK。もう一度押すと取り消し",
            "手ぶらで" to "大囲炉裏で拠点管理、臼で材料の一覧を開く",
            "試合終了" to "/winter giveup で投票。参加者の過半数で終了",
            "結果を再表示" to "/winter result で成績を確認して帰還投票",
            "帰還" to "過半数で帰還。結果表示から${LobbyVoteEngine.RESULT_AUTO_RETURN_SECONDS}秒で自動帰還",
            "修復中" to "帰還や次の出撃はマップの修復完了まで待とう"
        )
    }
}

internal class RuleBookDialog(private val router: UiClickRouter, private val settings: () -> GuideSettings) {
    fun show(viewer: Player, selected: GuideTab = GuideTab.FLOW, page: Int = 0) {
        val view = render(selected, settings(), page)
        val tips = GuideTab.entries.associate { it.action to it.label }
        router.show(viewer, SCREEN, "冬の防衛 ルールブック", view.fields, tips, template = view.screen) { player, action ->
            when (action) {
                "close" -> player.closeDialog()
                "prev" -> show(player, selected, view.page - 1)
                "next" -> show(player, selected, view.page + 1)
                else -> GuideTab.entries.firstOrNull { it.action == action }?.let { show(player, it) }
            }
        }
    }

    internal data class Page(val screen: UiScreen, val fields: List<Overlay>, val page: Int, val total: Int)
    private data class BodyLine(val text: String, val indent: Int)

    companion object {
        private const val SCREEN = "rule_book"

        fun render(tab: GuideTab, settings: GuideSettings, requestedPage: Int): Page {
            val template = screens.getValue(SCREEN)
            val tip = template.slots.getValue("tip")
            val lineSlots = template.slots.keys.filter { it.startsWith("line_") }.sorted()
            val capacity = lineSlots.size
            val pages = mutableListOf(mutableListOf<BodyLine>())
            for ((title, body) in tab.rows(settings)) {
                val prefix = "$title　"
                val lines = wrap(prefix + body, tip.maxWidth, guideTextWidth(prefix))
                if (lines.size <= capacity && pages.last().size + lines.size > capacity) pages.add(mutableListOf())
                for (line in lines) {
                    if (pages.last().size == capacity) pages.add(mutableListOf())
                    pages.last().add(line)
                }
            }
            val page = requestedPage.coerceIn(pages.indices)
            val disabled = setOfNotNull("prev".takeIf { page == 0 }, "next".takeIf { page == pages.lastIndex })
            var screen = template.withSelection(tab.action)
            for (action in disabled) screen = screen.withSelection("${action}_off")
            screen = screen.copy(buttons = screen.buttons.filterNot { it.id in disabled })
            val fields = listOf(template.field("tip", tab.tip, 0x94391D, guideFont = true),
                template.field("page", "${page + 1} / ${pages.size}", guideFont = true)) +
                pages[page].mapIndexed { index, line ->
                    val slot = template.slots.getValue(lineSlots[index])
                    Overlay(slot.y / 9, slot.x + line.indent, line.text, guideFont = true)
                }
            return Page(screen, fields, page, pages.size)
        }

        private fun wrap(text: String, width: Int, indent: Int): List<BodyLine> = buildList {
            val breaks = BreakIterator.getLineInstance(Locale.JAPANESE).apply { setText(text) }
            var start = 0
            while (start < text.length) {
                var limit = start
                val lineIndent = if (start == 0) 0 else indent
                while (limit < text.length) {
                    val next = limit + Character.charCount(text.codePointAt(limit))
                    if (guideTextWidth(text.substring(start, next)) + lineIndent > width) break
                    limit = next
                }
                val boundary = if (breaks.isBoundary(limit)) limit else breaks.preceding(limit)
                var end = if (boundary > start) boundary else limit
                // 数文字だけが次行に残る場合は、行の後半にある文末で折り返す。
                if (end < text.length && guideTextWidth(text.substring(end)) < width / 6) {
                    val midpoint = start + (end - start + 1) / 2
                    val sentence = (end downTo midpoint).firstOrNull { it > start && text[it - 1] in "。！？" && breaks.isBoundary(it) }
                    if (sentence != null) end = sentence
                }
                add(BodyLine(text.substring(start, end), lineIndent))
                start = end
            }
        }
    }
}
