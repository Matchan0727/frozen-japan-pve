const info={
 winter_coat_t1:['技術 1','耐寒 +8℃','はんてん','最初の雪道に。装備して寒さをやわらげよう。','薪 2','スクラップ 2'],
 winter_coat_t2:['技術 3','耐寒 +16℃','厚手ダウン','防寒着 T1 を強化。厳しい吹雪に備えよう。','薪 2','スクラップ 5','防寒着 T1 1'],
 kotatsu_trap:['技術 2','設置式','足止め','橋や門前で野盗や子分を誘い、眠らせる。','薪 3','スクラップ 2','防寒着 T1 1'],
 tonjiru:['料理 1','耐寒 +10℃','大鍋で調理','凍った仲間に使うとすぐに解凍できる。','雪中野菜 2','薪 1'],
 oden:['料理 2','耐寒 +12℃','大鍋で調理','熱々の具で HP と体温を回復。仲間の解凍にも。','雪中野菜 3','薪 1'],
 mochi_launcher:['技術 2','弾薬：つきたて餅','焼き餅弾対応','餅を撃ち出し、野盗や雪鬼の足を止める。','薪 2','スクラップ 4'],
 karakuri_snowman_kit:['技術 1','固定砲台','上限 2体','橋や門前に設置。お餅を発射して敵を足止め。','薪 2','スクラップ 3','つきたて餅 2'],
 rescue_dog_whistle:['技術 1','資材回収','上限 1体','氷漬けの仲間を助け、危険を吠えて知らせる。','薪 2','スクラップ 2','雪中野菜 2'],
 roasted_mochi:['料理 1','一度に 6発','大鍋で調理','熱々の強化弾。雪鬼に大きなダメージを与える。','つきたて餅 1','薪 1']
}
info.snow=['召喚',...info.karakuri_snowman_kit.slice(1)]
info.dog=['召喚',...info.rescue_dog_whistle.slice(1)]
function panel(n,hover=false){
 const id=n.dataset.uiHover
 const [lv,c,d,desc,...cost]=info[id]
 const slot=(key,val)=>`<span data-ui-slot="${key}" data-align="${key.startsWith('material')?'left':'right'}" data-sample="${val}"></span>`
 document.querySelector('article').innerHTML=`<div class="hero">${n.textContent} <small>[${lv.replace(' ','Lv.')}]</small>${icon(id)}</div>
 <div class="traits">${c}　/　${d}</div><p>${desc}</p>
 <div class="needs">必要素材${hover?'':slot('level',lv==='召喚'?'':'Lv 3')}
 ${[0,1,2].map(i=>`<div>${hover?(cost[i]||''):slot('material'+i,cost[i]?.split(' ').slice(0,-1).join(' ')||'')+slot('count'+i,cost[i]?'✓ '+cost[i].split(' ').at(-1)+'/'+cost[i].split(' ').at(-1):'')}</div>`).join('')}</div>`
}
for(const n of document.querySelectorAll('[data-ui-hover]')){
 const label=document.createElement('span')
 label.textContent=n.textContent
 n.replaceChildren(label)
 n.insertAdjacentHTML('afterbegin',icon(n.dataset.uiHover))
 n.onclick=()=>{document.querySelectorAll('[aria-pressed]').forEach(b=>b.setAttribute('aria-pressed',String(b===n)));panel(n)}
}
document.querySelector('[data-ui-hover="mochi_launcher"],[data-ui-hover="snow"]')?.click()
document.body.classList.add('sample')
