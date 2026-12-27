const info={
 snow:['召喚','固定砲台','上限 2体','橋や門前に設置。お餅を発射して敵を足止め。','薪 3','スクラップ 4','つきたて餅 4'],
 dog:['召喚','資材回収','上限 1体','氷漬けの仲間を助け、危険を吠えて知らせる。','薪 3','スクラップ 3','雪中野菜 2']
}
// 技術クラフトの標準設定。[id, 品名, タイルの短縮名, 必要Lv, 個数, 特徴, 説明, 素材]
const craftInfo=[
 ["hand_warmer","携帯カイロ","携帯カイロ",1,3,"防寒の道具","右クリックで60秒間、|耐寒 +12℃",{"湯の花":1,"備長炭":2,"スクラップ":2}],
 ["repair_kit","応急修復材","応急修復材",1,2,"拠点へ納品","修復資材置き場に|納品すると +5 ポイント",{"薪":1,"スクラップ":1}],
 ["winter_coat_t1","防寒着 T1","防寒着 T1",1,1,"耐寒 +8℃ / はんてん","はんてん/マフラー相当|（装備で耐寒+8℃）",{"薪":3,"スクラップ":3}],
 ["mochi_launcher","お餅ランチャー","お餅ランチャー",1,1,"つきたて餅・焼き餅弾対応","つきたて餅を射出する|対雪鬼・野盗兵器",{"薪":3,"スクラップ":5}],
 ["roasted_beans","福豆","福豆",1,64,"豆まきの弾薬","豆まきマシンガン用の福豆|（64個・雪鬼/子分に|1.5倍ダメージ）",{"雪中野菜":2}],
 ["bean_machine_gun","豆まきマシンガン","豆まきマシンガン",2,1,"弾薬：福豆 / 連射式","福豆を秒間10発で|高速連射する節分兵器|（鬼特効1.5倍）",{"薪":4,"スクラップ":8,"雪中野菜":2}],
 ["winter_coat_t2","防寒着 T2","防寒着 T2",2,1,"耐寒 +16℃ / 厚手ダウン","厚手ダウン相当|（装備で耐寒+16℃）",{"薪":4,"スクラップ":8,"防寒着 T1":1}],
 ["kotatsu_trap","魔性のこたつ","魔性のこたつ",2,1,"設置式 / 足止め","橋や門前に設置し、野盗・|子分を誘引して寝落ちさせる|罠（周囲に微弱な暖気）",{"薪":3,"スクラップ":3,"防寒着 T1":1}],
 ["karakuri_snowman_kit","カラクリ雪だるまキット","カラクリ雪だるま",1,1,"固定砲台 / 上限 2体","橋や門前に設置する固定|お餅砲台（同時上限2体・|足止め専用）",{"薪":3,"スクラップ":4,"つきたて餅":4}],
 ["rescue_dog_whistle","町内会の救助犬笛","救助犬の笛",1,1,"資材回収 / 上限 1体","氷漬け救助・資材回収・|索敵吠えを行う救助犬を召喚|（同時上限1体）",{"薪":3,"スクラップ":3,"雪中野菜":2}],
 ["snow_vehicle","雪上軽トラ","雪上軽トラ",2,1,"","橋・市街地を高速探索できる|雪上軽トラ（車内防寒|+9℃・荷台倉庫・除雪|バンパー / 同時上限2台）",{"薪":4,"スクラップ":6}]
]
// 標準設定。効果の | は語を分断しない改行位置で、固定・動的な表示に共用する。
const recipeInfo=[
 [1,"tonjiru","豚汁",1,5,"耐寒+10℃バフ。|氷漬け仲間への|右クリックで即時解凍",{"雪中野菜":2,"薪":1}],
 [1,"roasted_sweet_potato","焼き芋",0,4,"オフハンド所持で|耐寒+5℃。|食すと体温小回復",{"雪中野菜":1}],
 [1,"amazake","甘酒",1,4,"くしゃみ即時治癒・|短時間移動速度UP・|耐寒+6℃",{"雪中野菜":2}],
 [1,"nanakusa_gayu","七草粥",1,4,"体温+20・耐寒+7℃・|体力回復・短時間の再生能力",{"米":1,"雪中野菜":1}],
 [1,"grilled_fish","川魚の塩焼き",0,4,"体温+20・耐寒+5℃・|採掘速度上昇60秒",{"川魚":1,"薪":1}],
 [1,"kinoko_jiru","きのこ汁",1,4,"体温+25・耐寒+9℃・|暗視120秒・仲間の即時解凍",{"山きのこ":2,"薪":1}],
 [1,"yama_onigiri","山の幸おにぎり",1,6,"すばやく食べられ、|体温+10・耐寒+4℃・|体力小回復",{"米":2,"山きのこ":1}],
 [1,"kuma_kushi","熊肉の串焼き",1,4,"体温+15・耐寒+5℃・|攻撃力上昇30秒",{"熊肉":1,"薪":1}],
 [2,"oden","おでん",2,5,"HPと体温を大きく回復・|耐寒+12℃・即時解凍",{"雪中野菜":3,"薪":1}],
 [2,"ozoni","お雑煮",2,5,"体温+35・耐寒+11℃・|衝撃吸収・仲間の即時解凍",{"つきたて餅":1,"雪中野菜":1,"山きのこ":1}],
 [2,"ishikari_nabe","石狩鍋",2,5,"体温+45・耐寒+14℃・|体力回復・くしゃみ解除・|仲間の即時解凍",{"川魚":2,"雪中野菜":1,"薪":1}],
 [2,"kuma_nabe","熊鍋",2,5,"体温+50・耐寒+15℃・|体力回復・攻撃力上昇90秒・|くしゃみ解除・|仲間の即時解凍",{"熊肉":2,"雪中野菜":1,"薪":1}],
 [2,"supreme_nabe","極上鍋",3,4,"耐寒+18℃・体温全快・|HP回復・即時解凍",{"雪中野菜":2,"薪":1,"スクラップ":1}],
 [2,"yosenabe","寄せ鍋",3,5,"自分と8ブロック以内の|行動可能な仲間に体温+60・|耐寒+16℃。|仲間の即時解凍にも使える",{"川魚":1,"山きのこ":1,"雪中野菜":1,"米":1}],
 [2,"fresh_mochi","つきたて餅",1,16,"お餅ランチャーの|弾薬（16個）",{"雪中野菜":1,"薪":1}],
 [2,"roasted_mochi","焼き餅弾",1,12,"熱々の焼き餅弾|（追加ダメージ・|野盗の資材確定ドロップ・|対雪鬼高火力）",{"つきたて餅":2,"薪":1}],
 [2,"zunda_mochi","ずんだ餅弾",1,12,"ずんだ餅弾（着弾地点に|足止め＋持続ダメージの|ずんだエリアを展開）",{"つきたて餅":2,"雪中野菜":1}],
 [3,"chikara_ozoni","力餅雑煮",1,5,"体温+35・耐寒+11℃・|衝撃吸収・仲間の即時解凍",{"つきたて餅":2,"雪中野菜":1,"薪":1}],
 [3,"zunda_shiruko","ずんだ汁粉",1,5,"くしゃみ即時治癒・|短時間移動速度UP・|耐寒+6℃",{"ずんだ餅弾":2,"薪":1}],
 [3,"mame_onigiri","豆ご飯おにぎり",1,6,"すばやく食べられ、|体温+10・耐寒+4℃・|体力小回復",{"米":1,"福豆":1,"山きのこ":1}],
 [3,"setsubun_mame_nabe","節分豆鍋",2,5,"HPと体温を大きく回復・|耐寒+12℃・即時解凍",{"福豆":2,"雪中野菜":1,"薪":1}],
 [3,"kinchaku_oden","餅巾着おでん",2,6,"HPと体温を大きく回復・|耐寒+12℃・即時解凍",{"焼き餅弾":1,"雪中野菜":2,"薪":1}],
 [3,"yukimi_chanko","雪見ちゃんこ鍋",3,5,"自分と8ブロック以内の|行動可能な仲間に体温+60・|耐寒+16℃。|仲間の即時解凍にも使える",{"熊肉":1,"川魚":1,"雪中野菜":1,"つきたて餅":1}]
]
const book=document.body.id==='recipes'
const pageNo=Number(new URLSearchParams(location.search).get('page')||1)
const pageTitle=['ふだんの料理　1 / 3','ごちそう・お餅弾　2 / 3','みんなの鍋　3 / 3']
const pageSample=['tonjiru','yosenabe','setsubun_mame_nabe']
const recipeSampleStock={雪中野菜:2,薪:1,米:1,川魚:1}
if(book){
 document.querySelectorAll('nav button')[pageNo-1].classList.add('hot')
 const grid=document.querySelector('.grid')
 grid.querySelector('h2').textContent=pageTitle[pageNo-1]
 for(const [page,id,name] of recipeInfo){
  if(page!==pageNo)continue
  grid.insertAdjacentHTML('beforeend',`<button aria-pressed="false" data-ui-action="pick_${id}" data-ui-hover="${id}" aria-label="${name}">${name}</button>`)
 }
}
function recipePanel(id,hover){
 const [,,name,lv,amount,desc,cost]=recipeInfo.find(r=>r[1]===id)
 const rows=Object.entries(cost)
 const sources={雪中野菜:'野盗',薪:'原木採取',スクラップ:'野盗',川魚:'野盗',米:'野盗',山きのこ:'裏山伐採',熊肉:'冬熊',つきたて餅:'臼・大鍋',焼き餅弾:'臼・大鍋',ずんだ餅弾:'臼・大鍋',福豆:'工房・臼'}
 const slot=(key,val,align='left')=>`<span data-ui-slot="${key}" data-align="${align}" data-sample="${val}"></span>`
 const title=`${name} ×${amount}`
 const lines=desc.split('|')
 const locked=lv>1
 const action=document.querySelector('[data-ui-slot="action"]')
 const missing=rows.some(([item,n])=>(recipeSampleStock[item]||0)<n)
 action.dataset.sample=locked?'Lv不足':missing?'素材不足':'鍋に入れる'
 action.classList.toggle('blocked',locked||missing)
 document.querySelector('article').innerHTML=`
 <div class="book-name">${hover?title:slot('dish',title,'center')}</div>
 <div class="hero" data-ui-avoid="料理の挿絵" data-gap="4">${icon(id)}</div>
 <div class="rank${locked&&!hover?' locked':''}">${hover?`料理Lv.${lv}で解放`:slot('level',`料理Lv.${lv}で解放${locked?'（現Lv.1）':' ✓'}`)}</div>
 <div class="effect">${[0,1,2,3].map(i=>hover?`<span>${lines[i]||''}</span>`:slot('effect'+i,lines[i]||'')).join('')}</div>
 <div class="book-rule" data-ui-avoid="素材の罫線" data-gap="4"></div>
 <div class="book-materials">
 <div class="book-material-head" data-ui-avoid="素材の見出し"><span>必要素材</span><span>主な入手先</span><span>${hover?'必要数':'所持/必要'}</span></div>
 ${[0,1,2,3].map(i=>{
  const [item,n]=rows[i]||['',0]
  const source=sources[item]||''
  const have=recipeSampleStock[item]||0
  return `<div class="book-material-row${have<n?' missing':''}">${hover?`<span>${item}</span><span>${source}</span><span>${n||''}</span>`:
   slot('material'+i,item)+slot('source'+i,source)+slot('count'+i,n?`${have}/${n}`:'','right')}</div>`
 }).join('')}</div>`
}
function panel(n,hover=false){
 const id=n.dataset.uiHover
 if(book)return recipePanel(id,hover)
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
 if(book){
  const id=n.dataset.uiHover
  const [,,,lv,,,cost]=recipeInfo.find(row=>row[1]===id)
  const locked=lv>1
  const ready=Object.entries(cost).every(([item,need])=>(recipeSampleStock[item]||0)>=need)
  const mark=locked?'🔒':ready?'✓':''
  label.className='tile-name'
  label.dataset.uiAvoid=`${id} の品名`
  n.querySelector('img').dataset.uiAvoid=`${id} のアイコン`
  n.insertAdjacentHTML('beforeend',`<span class="tile-badge${locked?' locked':''}" data-ui-slot="badge_${id}" data-align="center" data-sample="${mark}"></span>`)
 }
 n.onclick=()=>{document.querySelectorAll('[aria-pressed]').forEach(b=>b.setAttribute('aria-pressed',String(b===n)));panel(n)}
}
const craft=document.body.id==='craft'
// 工房で扱う全レシピ。技術クラフトの後に料理・弾を並べる。
const craftItems=[...craftInfo.map(([id,name,short,lv,amount,trait,desc,cost])=>({id,name,short,skill:'技術',lv,amount,trait,desc,cost})),
 ...recipeInfo.map(([,id,name,lv,amount,desc,cost])=>({id,name,short:name,skill:'料理',lv,amount,trait:'',desc,cost}))]
function tileContent(r){
 return `${icon(r.id)}<span class="label${['カラクリ雪だるま','豆まきマシンガン'].includes(r.short)?' small':''}">${r.short}</span>`
}
function craftPanel(id,hover){
 const r=craftItems.find(r=>r.id===id)
 const slot=(key,val,align='left',cls='')=>`<span class="${cls}" data-ui-slot="${key}" data-align="${align}" data-sample="${val}"></span>`
 const lines=[r.trait,...r.desc.split('|')].filter(Boolean)
 const costs=Object.entries(r.cost)
 document.querySelector('article').innerHTML=`
 <div class="name">${hover?`${r.name} ×${r.amount}`:slot('dish',`${r.name} ×${r.amount}`,'center')}</div>
 <div class="big">${icon(id)}</div>
 <div class="rank">${hover?`${r.skill}Lv.${r.lv}で解放`:slot('level',`${r.skill}Lv.${r.lv}で解放 ✓`)}</div>
 <div class="effect">${[0,1,2,3].map(i=>{
  const cls=r.trait&&i===0?'trait':''
  return hover?`<span class="${cls}">${lines[i]||''}</span>`:slot('effect'+i,lines[i]||'','left',cls)
 }).join('')}</div>
 ${hover?'<div class="craft-head" style="top:99px"><span>必要素材</span><span>必要数</span></div>':''}
 <div class="costs">${[0,1,2,3].map(i=>{
  const [item,n]=costs[i]||['','']
  return `<div>${hover?`<span>${item}</span><span>${n}</span>`:slot('material'+i,item)+slot('count'+i,n?`${n}/${n}`:'','right')}</div>`
 }).join('')}</div>`
}
// 選択状態と品目を除いた、背景として焼き込む部分だけに戻す。
function craftBaseline(){
 document.querySelectorAll('.grid button').forEach(b=>b.replaceChildren())
 document.querySelectorAll('[aria-pressed]').forEach(b=>b.setAttribute('aria-pressed','false'))
}
// タイルの絵と品名だけを透明な背景に並べる。
function craftTiles(){
 document.body.className='hub art'
 const grid=document.querySelector('.grid')
 document.body.replaceChildren(grid)
 grid.innerHTML=craftItems.map(r=>`<button data-tile="${r.id}">${tileContent(r)}</button>`).join('')
}
if(craft){
 document.querySelectorAll('.grid button').forEach((b,i)=>{
  b.innerHTML=tileContent(craftItems[i])+`<span class="slot badge" data-ui-slot="badge_${i}" data-align="center" data-sample="${craftItems[i].lv>1?'':'✓'}"></span>`+
   `<span class="slot plain" data-ui-slot="name_${i}" data-align="center"></span>`
 })
 document.querySelector('[data-ui-action=cat_all]').setAttribute('aria-pressed','true')
 document.querySelector('[data-ui-action=pick_3]').setAttribute('aria-pressed','true')
 craftPanel('mochi_launcher')
}
document.querySelector(book?`[data-ui-hover="${pageSample[pageNo-1]}"]`:'[data-ui-hover="snow"]')?.click()
document.body.classList.add('sample')
