export const modes=[
 ['find','找回记忆','查时间、地点与原话','想找哪一段记忆？'],
 ['reply','帮我回消息','起草一条合适的回复','选择消息，告诉我想怎么回复…'],
 ['compare','帮我选一选','看配料、比价格','写下选项和偏好，或添加标签照片…'],
 ['plan','安排出行','串起约定和路程','想去哪儿？有哪些时间限制？']
]
export function inferMode(q){
 if(/帮我回|回复|回一句|怎么回|婉拒/.test(q))return 'reply'
 if(/比较|对比|更少|便宜|划算|选哪|哪[一杯个款家].*更|怎么选/.test(q))return 'compare'
 if(/安排|规划|行程|路线/.test(q))return 'plan'
 if(/总结|整理|提炼/.test(q))return 'summary'
 if(/之前|记得|上次|提取|找出|约在|说的|地址/.test(q))return 'find'
 return 'chat'
}
export function library(items,saved,tasks){
 const seen=new Set()
 const sources=[]
 for(const item of items){
  const o=item.origin||{},title=o.sender||o.name||o.group||o.title||'微信通知'
  const text=[o.excerpt||item.draft?.evidence?.[0]?.quote,o.group&&'群聊 '+o.group,o.shot&&'拍摄 '+o.shot,o.gps&&'坐标 '+o.gps].filter(Boolean).join('\n')
  const key=JSON.stringify([item.received,title,text])
  if(!text||seen.has(key))continue
  seen.add(key)
  sources.push({id:item.id,title,text,source:item.source==='android'?'微信':o.kind||'文本',at:Date.parse(item.received),item})
 }
 for(const m of saved)sources.push({...m,source:({wx:'微信',note:'笔记',answer:'对话'})[m.kind]})
 const days=tasks.filter(t=>!t.done).map(t=>({id:t.id,title:t.title,text:[t.day,t.clock,t.title,t.place,t.note].filter(Boolean).join(' '),source:'日程',task:t}))
 return [...sources.sort((a,b)=>b.at-a.at),...days]
}
export function rank(q,mem){
 const chars=q.replace(/[^一-龥a-zA-Z0-9]/g,'').toLowerCase()
 const keys=[...new Set([...chars].slice(1).map((_,i)=>chars.slice(i,i+2)))]
 return mem.filter(m=>m.kind!=='answer').map(m=>[m,keys.reduce((sum,k)=>sum+((m.title+m.text).toLowerCase().includes(k)?1:0),0)])
   .filter(x=>x[1]>0).sort((a,b)=>b[1]-a[1]).slice(0,2).map(x=>x[0])
}
export function promptFor(kind,q,sources,last){
 const part=Math.floor((last?870:1190)/Math.max(1,sources.length))
 const refs=sources.map(m=>(m.source+' '+m.title+' '+(m.at?new Date(m.at).toLocaleDateString('zh-CN'):'')+'：'+m.text).slice(0,part))
 if(last)refs.push('上轮问题：'+last.q.slice(0,85)+'\n上轮回答：'+last.text.slice(0,190))
 const context=refs.join('\n')
 if(kind==='compare'&&/糖.*少|低糖|少糖/.test(q)){
  const budget=Number(q.match(/预算\s*(\d+(?:\.\d+)?)/)?.[1]??Infinity)
  const offers=[...(sources.map(s=>s.text).join('\n')+'\n'+q).matchAll(/([一-龥A-Za-z]+)\s*(\d+(?:\.\d+)?)\s*元[，,\s]*每杯含糖\s*(\d+(?:\.\d+)?)\s*克/g)]
    .map(([,name,price,sugar])=>({name,price:+price,sugar:+sugar})).sort((a,b)=>a.sugar-b.sugar||a.price-b.price)
  if(offers.length>=2){
   const best=offers.find(o=>o.price<=budget)
   const calc=best?'预算内按每杯含糖量排序，首选'+best.name:'所有选项都超过预算'
   return {kind:'compare',q:'用一句话解释本机比较结果：'+calc+'。不虚构口味。',context,offers,best,calc}
  }
 }
 return {kind,q,context}
}
export function validate(task,raw){
 let text=raw.trim(),note=''
 if(task.offers){
  const amounts=task.offers.map(x=>x.name+' · '+x.price+' 元 · 每杯含糖 '+x.sugar+' 克').join('\n')
  if(!task.best||!text.includes(task.best.name)||task.offers.some(x=>x!==task.best&&text.includes(x.name))||/\d/.test(text))text=task.calc
  note='按标注的每杯含糖量排序，请核对标签'
  text+='\n\n'+amounts
 }
 if(task.kind==='reply'&&/晚到|迟到/.test(task.q)&&/你.{0,3}(晚到|迟到)/.test(text))note='可能混淆说话人，请先核对再复制'
 return {text,note}
}
export function toEvents(text,question,today){
 const ref=new Date(today+'T12:00:00Z')
 const weekday=question.match(/(下周|周|星期)([一二三四五六日天])/)
 if(/明天|后天/.test(question))ref.setUTCDate(ref.getUTCDate()+(question.includes('后天')?2:1))
 else if(weekday){
  const day='一二三四五六日天'.indexOf(weekday[2].replace('天','日')),now=(ref.getUTCDay()+6)%7
  ref.setUTCDate(ref.getUTCDate()+(weekday[1]==='下周'?7+day-now:(day-now+7)%7))
 }
 const date=ref.toISOString().slice(0,10)
 const parsed=text.replace(/\*+/g,'').split(/[\n；;]/).map(line=>line.trim().match(/^(?:\d+[.、] ?|[-•] )?(\d{1,2})[:：](\d\d)(?:\s*[-至~—–]\s*\d{1,2}[:：]\d\d)?[\s:：，,、-]*(.+)/)).filter(a=>a&&+a[1]<24&&+a[2]<60).slice(0,6)
 const slots=parsed.map(a=>({day:date,clock:a[1].padStart(2,'0')+':'+a[2],title:a[3].slice(0,100)}))
 return slots.length?slots:[{day:date,clock:text.match(/(?:[01]\d|2[0-3]):[0-5]\d/)?.[0]||'',title:text.split('\n')[0].slice(0,80)}]
}
