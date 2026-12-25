// インベントリ用モデルの layer0 と一致することを生成時に照合する。
function icon(id) {
  const item = {snow:'karakuri_snowman_kit', dog:'rescue_dog_whistle'}[id] || id
  return `<img class="item" alt="" src="../resourcepack/assets/winter/textures/item/${item}.png">`
}
