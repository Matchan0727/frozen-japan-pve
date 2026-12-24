# 互換性

調査日: 2026-12-23。**どのエンジンでも実機の動作は確認していない。** 下の「確認済み」は Blockbench 上での確認だけを指す。

## 確認済み(Blockbench 5.2.4)
- 全モデルを Blockbench 自身で開き、Blockbench の保存処理で再保存した。読み込まれたキューブ数とアニメーション数は生成値と一致。
- 形式は Generic Model(`free`)、`format_version` 5.0、面ごとの UV、テクスチャ埋め込み。
- アニメーションは Blockbench 上の描画で確認(静止画の連続フレーム)。

## このアセットの作り方(エンジン側の制限に合わせた点)
| 項目 | 内容 |
|---|---|
| 要素 | キューブとロケーターのみ。メッシュ不使用 |
| キューブ回転 | 単軸で 0 / ±22.5 / ±45 のみ |
| ボーン回転 | 自由角度 |
| キーフレーム | linear のみ(曲線はすべて20fpsで焼き込み後に削減)。MoLang・ベジェ不使用 |
| スケールキー | **使用している**(表情の差し替え、餅・雪玉の出し入れ) |

## 調査で分かったこと
BetterModel(BM):
- Generic Model とキューブが基本。Blockbench 4/5 対応。メッシュは BM 3.0.0 以上かつクライアント 26.1 以上が必要。
- README の対応バージョン表記は 1.21.4〜26.3.x。配布ページ間で表記が揺れている。
- 補間は Linear / Smooth / Bezier / Step。ループは Loop / Once / Hold。
- 組み込みで認識するアニメーション名: `idle`, `spawn`, `death`, `walk`, `idle_fly`, `walk_fly`, `jump`。

ModelEngine 4(MEG):
- Generic Model が起点。キューブ回転は単軸の 0 / ±22.5 / ±45。ボーン回転は無制限。
- Linear / Smooth / Step に対応。Bezier は linear 扱い。
- 26.3 への対応は読んだページに記載がない。

バニラ側:
- Java 26.3 のリソースパック形式は 97.1(データパック 121.0)。
- 要素の座標は -16〜32 の範囲。表示の拡大は4倍まで。

## 未検証(導入時に必ず確認すること)
1. **スケールキー**: 両エンジンの読んだページに記載がない。効かない場合、隠している部品が見える。`exports/model_spec.json` の `hidden_until_animated` のボーンをプラグインから非表示にする。
2. **大きいボーン**: 雪鬼の `chest`(54ユニット)と `snow_mound`(60ユニット)はバニラの要素範囲を超える。エンジン側の自動縮尺が必要。
3. **テクスチャサイズ** 512×512 / 512×256 の扱い。
4. **スケール**: 16ユニット=1ブロックで表示されるか。
5. **発光**: `yukioni_emissive.png` は任意の目のマスク。MEG は別テクスチャを Render Mode「Emissive」にする方式(1.21.2以上)だが、このマスクでの表示は試していない。なくても成立するように作ってある。
6. 部分的な重ね再生(歩きながら口を開く等)の可否はエンジン次第。各クリップは全身を動かす単独再生を前提にしている。
7. 26.3 クライアントでの見た目、サーバー負荷、FPS は測定していない。

## 出典
- https://github.com/toxicity188/BetterModel と同 wiki(BlockBench-support-range / Create-your-own-model-using-BlockBench / Animating-your-own-model / Configuring-bone-tag)
- https://github.com/toxicity188/BetterModel/releases 、 https://modrinth.com/plugin/bettermodel
- https://wiki.mythiccraft.io/modelengine/Modeling/Creating-a-Model (Bone-Behaviors / Animating-a-Model)
- https://minecraft.wiki/w/Model 、 https://minecraft.wiki/w/Java_Edition_26.3 、 https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3
