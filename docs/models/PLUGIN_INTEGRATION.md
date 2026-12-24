# プラグイン組み込みメモ

このアセットはモデル・テクスチャ・アニメーションだけを含む。AI、当たり判定、ダメージ、出現、アイテム落下、移動はすべてプラグイン側で作る。
エンジンは固定していない。互換性の注意は `COMPATIBILITY.md`。

## 読み込むファイル
- `models/<id>/<id>.bbmodel`(テクスチャ埋め込み)。共有の小物は `shared/`。
- 寸法、ボーン、ロケーター、クリップの秒と tick、イベント時刻: `exports/model_spec.json`。

## 共通の規約
- 原点は足元中央、地面は y=0、正面は -Z、キャラクターの右手は +X、16ユニット=1ブロック。
- 移動クリップはその場で足を動かす。エンティティの移動はプラグインが行う。`ANIMATION_LIST.md` の備考に足滑りしない移動速度がある。
- 頭を視線に追従させる場合: MEG/BM の `h_` / `hi_` 接頭辞を `head` ボーンに付ける(Blockbench で改名するとアニメーション側も追従する)。今の名前は `head`。
- BM の組み込み名は `idle` と `walk` が一致する。出現(`spawn_start` など)と倒れる動き(`defeat`)は名前を明示して再生する。
- 当たり判定ボーン(`hitbox` 等)は入れていない。

## 状態遷移の目安
| 状況 | 再生 |
|---|---|
| 待機 / 移動 | `idle` / `walk` / `run` |
| 口の弱点 | `mouth_open_start` → `mouth_open_loop` → `mouth_open_end`(冬熊は `roar` 中) |
| 口に餅 | `MOUTH_MECHANISM.md` の順 |
| つきたて餅(足) | `mochi_stuck`(移動を止める) |
| ずんだ餅 | `zunda_stuck`(ソリ本体を除く全敵) |
| 焼き餅 | `mochi_hot` |
| 鏡餅キャノン | `blown_away`(ソリ本体を除く全敵。その場で再生する。エンティティの移動はプラグイン) |
| 撃退 | `defeat`(雪鬼は `defeat_start` → `defeat_kneel` → `defeat_collapse` → `defeat_end`) |

`1回` は終了後に待機へ戻す。`最終姿勢を保持` は次のクリップが来るまで姿勢を保つ。

## 雪鬼の雪玉
1. `snow_collect_start` → `snow_collect_loop` → `snow_collect_end`(雪玉が現れる)→ `snowball_form` → `snowball_lift` → `snowball_aim`(向きを合わせる間ループ)→ `snowball_throw` → `snowball_recover`。
2. `snowball_throw` の `release` イベントでプラグインが弾を生成し、モデル側の雪玉は消える。生成位置はそのクリップの備考にある原点基準の座標。
3. 弾の見た目は `shared/snowball/giant_snowball.bbmodel`。持ち上げ時の雪玉はこの1.3倍で描いているので、弾も同じ倍率にすると大きさがつながる。

## 持ち物と着脱
- 薪・食料・戦利品・武器・ソリの積み荷は専用ボーンにまとめてある(`BONE_STRUCTURE.md`)。非表示にすれば外した状態になる。
- 落とした荷は `shared/` の小物を別エンティティで出す。
- ソリと引き手は別モデル。引き手のロケーター `rope_end`(ボーン `rope_tail_end`)とソリの `rope_attach`(ボーン `tow_rope`)を合わせて配置する。`pull_*` 中の `rope_end` の高さはおよそ8〜9.5(1/16ブロック)で、`rope_attach`(8.25)に近い。
- 引き手側の引き縄(`rope_grip`=両肩の縄 + `rope_tail` → `rope_tail_end`=後ろへ伸びる2節の引き綱と木の留め具)は `pull_*` の時だけ表示され、その間は背中の予備の縄束(`rope_coil`)が消える。`release_rope` は引き綱が垂れてから0.35秒で、`fall_down` は0.25秒で消える(マーカー `rope_gone`)。この2つの再生中は縄束も出さない(次の通常クリップで戻る)。雪の上に残る縄はソリ側の `tow_rope` が受け持つ。
- 薪泥棒・食料泥棒の `blown_away` で飛んだ荷は、`recover` の1.3秒以降モデル上では非表示になる。ゲーム側でそのタイミングに落下アイテム(別エンティティ)を置く。
- 野盗4種の `pickup` の荷(`loot`)は手が届くまで(0.52秒まで)非表示。地面に置いた荷を拾わせる場合は、その時刻までゲーム側のアイテムを表示しておく。
- 落とした荷や縄はクリップ内の位置がそのまま見た目の目安になる。`drop_food`・`drop_firewood`・`unload` の後は `state_unloaded` などの状態クリップに切り替える。

## 隠し部品
`model_spec.json` の `hidden_until_animated` は、アニメーションがないときは体内や地面下に収納してある部品。スケールキーが効かないエンジンでは、プラグインから非表示にする。

## 倒れる演出
流血はない。雪鬼の `defeat_end` は穏やかな寝顔で止まる。ここで立春の演出へつなぐ想定。
