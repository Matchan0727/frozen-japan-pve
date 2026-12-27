// インベントリ用モデルの layer0 と一致することを生成時に照合する。
function icon(id) {
  // 料理名だけを変えたレシピは、完成品と同じ絵を使う（recipes.yml の result-item と一致させる）。
  const item = {snow:'karakuri_snowman_kit', dog:'rescue_dog_whistle',
    chikara_ozoni:'ozoni', zunda_shiruko:'amazake', mame_onigiri:'yama_onigiri',
    setsubun_mame_nabe:'oden', kinchaku_oden:'oden', yukimi_chanko:'yosenabe'}[id] || id
  return `<img class="item" alt="" src="../resourcepack/assets/winter/textures/item/${item}.png">`
}
