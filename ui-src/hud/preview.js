// ブラウザで開いたときだけゲーム値の例を重ねる。生成時は各素材を個別に撮影する。
if (!location.search.includes("parts")) {
  document.body.className = "mock";
  const part = id => document.querySelector('[data-part="' + id + '"]');
  const place = (id, x, y, value = "", dx = 0, dy = 0) => {
    const node = part(id);
    Object.assign(node.style, { display: "block", left: x + "px", top: y + "px" });
    if (value) {
      const label = document.createElement("span");
      label.textContent = value;
      Object.assign(label.style, { left: (x + dx) + "px", top: (y + dy) + "px" });
      document.body.append(label);
    }
  };
  place("top", 176, 0, "840/1000", 65, 3);
  place("stage_shogatsu", 296, 2);
  place("hp", 204, 12);
  place("warning", 176, 19, "野盗接近中！", 117, 3);
  place("side_title", 504, 81);
  place("side_pad", 504, 94);
  ["repair","damage","snow","dog","sleep","goal"].forEach((id, i) =>
    place("side_" + id, 504, 103 + i * 18, ["24/50","0","1/2","1/1","2/4人","大囲炉裏を守ろう"][i],
      [99,119,109,109,101,53][i]));
  for (let i = 0; i < 5; i++) {
    const gap = part("side_gap").cloneNode();
    Object.assign(gap.style, {display:"block", left:"504px", top:(112+i*18)+"px"});
    document.body.append(gap);
  }
  place("action", 192, 288, "体温 78%", 10, 4);
  place("heat", 202, 301);
  place("safe", 284, 290);
  place("fresh", 329, 290, "餅弾　×12", 19, 2);
  place("celsius", 438, 3);
  for (const [x, value] of [[370, "03:42"], [420, "-18"]]) {
    const label = document.createElement("span");
    label.textContent = value;
    Object.assign(label.style, {left: x + "px", top: "3px"});
    document.body.append(label);
  }
}
