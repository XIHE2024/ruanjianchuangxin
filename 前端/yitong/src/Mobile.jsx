import Assistant from './Assistant'
import React,{useState,useRef,useEffect} from 'react'
import {Sun,Inbox,CalendarDays,Plus,ChevronRight,Clock3,MapPin,Settings as Gear,MessagesSquare,ImagePlus,PenLine,Sparkles,Check,X,ArrowRight,LoaderCircle} from 'lucide-react'
import {Calendar,Logo,Row,Editor,label,today} from './main'
import {InboxList,RecordPage} from './Inbox'
import Settings from './Settings'
import {readFiles} from './media'
import './mobile.css'

function Today({tasks,wx,open,go,toggle,add}){
 const now=today()
 const all=tasks.filter(t=>t.day===now)
 const done=all.filter(t=>t.done),todo=all.filter(t=>!t.done)
 const first=todo[0]
 const item=t=><Row key={t.id} task={t} complete={toggle} edit={task=>open({mode:'edit',task})}/>
 const date=new Intl.DateTimeFormat('en-GB',{timeZone:'Asia/Shanghai',hour:'2-digit',minute:'2-digit',hourCycle:'h23'}).format(new Date())
 const overdue=tasks.filter(t=>!t.done&&t.day<now)
 return <>
  <div className="mBetween"><h1>今天</h1><small>{label(now)}</small></div>
  <p className="mCaption">还剩 {todo.length} 件 · 已完成 {done.length} 件</p>
  {first?<section className="mHero">
    <div className="mBetween"><span><Clock3/> {first.clock?(first.clock<date?'已过时间':'接下来'):'时间待定'}</span>
    <button className="circle" aria-label="完成待办" onClick={()=>toggle(first)}/></div>
    <button className="mNext" onClick={()=>open({mode:'edit',task:first})}>
     {first.clock&&<b>{first.clock}</b>}<h2>{first.title}</h2>
     <span>{first.place&&<><MapPin/>{first.place} · </>}{first.source}</span>
    </button>
  </section>:<button className="mHero mNone" onClick={add}><h2>{done.length?'今天的待办都完成了':'今天还没有安排'}</h2><span>添加待办 <ArrowRight/></span></button>}
  {!!(wx.count||wx.queued)&&<button className="mHint" onClick={()=>go('inbox')}><Sparkles/>
    {wx.count?wx.count+' 条待确认'+(wx.items.some(x=>x.draft.rescheduled)?' · 有日程可能改期':''):wx.queued+' 条正在整理'}<ChevronRight/></button>}
  {todo.length>1&&<><h3 className="mSub">稍后安排</h3><section className="mPanel mTasks">{todo.slice(1).map(item)}</section></>}
  {!!overdue.length&&<details className="mDone"><summary>之前未完成 · {overdue.length}</summary><div className="mPanel mTasks">{overdue.map(t=><div key={t.id}><small>{t.day}</small>{item(t)}</div>)}</div></details>}
  {!!done.length&&<details className="mDone"><summary>已完成 · {done.length}</summary><div className="mPanel mTasks">{done.map(item)}</div></details>}
 </>
}

function Schedule({tasks,day,select,view,change,toggle,open,add}){
 const month=view==='calendar'
 const dates=month?[day]:[...new Set(tasks.map(t=>t.day))]
 return <>
  <div className="mBetween"><h1>日程</h1><button className="mLink" onClick={()=>{select(today());change('calendar')}}>回到今天</button></div>
  <div className="mFilters"><button aria-pressed={month} onClick={()=>change('calendar')}>月历</button><button aria-pressed={!month} onClick={()=>change('list')}>时间列表</button></div>
  {month&&<Calendar day={day} select={select} items={tasks}/>}
  {dates.map(ds=>{
   const rows=tasks.filter(t=>t.day===ds)
   return <section key={ds}><h3 className="mSub">{ds===today()?'今天 · ':''}{ds.slice(0,4)} 年 {label(ds)}</h3>
    <div className="mPanel mTasks">{rows.map(t=><Row key={t.id} task={t} complete={toggle} edit={task=>open({mode:'edit',task})}/>)}
     {!rows.length&&<button className="mEmpty" onClick={add}>这一天还没有安排 · 点击添加</button>}</div></section>
  })}
  {!dates.length&&<button className="mEmpty" onClick={add}>暂无待办 · 点击添加</button>}
 </>
}

function AddPanel({api,open,done,setLock,lock,initial}){
 const [text,put]=useState(initial),[ref,date]=useState(today()),[error,warn]=useState(''),[pending,status]=useState('')
 const files=useRef(null)
 async function add(selected){
  if(lock||!ref||selected.length>6){warn('请填写参考日期，一次最多选择 6 个文件');return}
  warn('');setLock(true)
  let count=0,failed=[]
  try{
   for(const file of selected.length?selected:[null]){
    const origin={kind:'文本',name:file?.name||'聊天文本'}
    let input=text
    try{
     if(file){
      const r=await readFiles([file],api,status,origin)
      input=r.text
      if(!input.trim()&&origin.kind==='文本')throw Error('没有可读取的文本')
     }
     status('本机正在整理'+(selected.length>1?' · '+file.name:''))
     const r=await api('/inbox/import','POST',{text:input.slice(0,5000),reference:ref,origin})
     count+=r.ids.length
    }catch(e){failed.push((file?file.name+' · ':'')+e.message)}
   }
   if(count)await done(count,failed.length?'，另有 '+failed.length+' 个文件读取失败':'')
   else warn(failed.join('；')||'请检查输入')
  }finally{status('');setLock(false)}
 }
 return <div className="veil"><section className="sheet frost mAdd" role="dialog" aria-label="快速添加" aria-modal="true">
  <div className="sheetTop"><h2>快速添加</h2><button disabled={lock} aria-label="关闭" onClick={()=>open(null)}><X/></button></div>
  <div className="sheetScroll">
   <div className="mOptions">
    <button disabled={lock} onClick={()=>open({mode:'manual'})}><PenLine/>手动添加</button>
    <button disabled={lock} onClick={()=>files.current.click()}><ImagePlus/>照片 / 视频 / TXT</button>
   </div>
   <input type="file" hidden multiple accept="image/*,video/*,.txt,text/plain" ref={files} onChange={e=>{const fs=[...e.target.files];e.target.value='';if(fs.length)add(fs)}}/>
   <label className="between">内容参考日期<input disabled={lock} type="date" value={ref} onChange={e=>date(e.target.value)}/></label>
   <div className="between"><span className="row"><MessagesSquare size={16}/>聊天文本</span><button disabled={lock} onClick={()=>put('明天下午三点在图书馆开组会。')}>试试示例</button></div>
   <textarea aria-label="聊天文本" value={text} maxLength={5000} rows={4} disabled={lock} onChange={e=>put(e.target.value)} placeholder="粘贴消息或输入安排…"/>
   <p className="hint">文字和所选文件分别整理，结果需在收件箱确认。每份最多分析 5000 字。来源节选、缩略图和可用的拍摄时间、GPS 坐标仅在本机保留 7 天。</p>
   {error&&<p role="alert">{error}</p>}
   <button className="mPrimary" disabled={lock||!text.trim()||!ref} onClick={()=>add([])}>{lock?<><LoaderCircle className="spin"/>{pending}</>:<><Sparkles/>整理文本到收件箱</>}</button>
  </div>
 </section></div>
}
export default function Mobile(props){
 const {api,entry,open,day,select,wx,updates,refresh,tasks,msg,say,change}=props
 const [page,setPage]=useState('assistant'),[source,sourceFor]=useState(null),[filter,setFilter]=useState('全部'),[archive,setArchive]=useState(false)
 const [lock,setLock]=useState(false),[undo,remember]=useState(null)
 const go=n=>{setPage(n);open(null);window.scrollTo(0,0)}
 function add(){open({mode:'quick'})}
 function bring(item){sourceFor(item);go('assistant')}
 function pending(){setFilter('全部');setArchive(false);go('inbox')}
 useEffect(()=>{
  window.ytPageBack=()=>{
   if(lock)return true
   if(entry){open(null);return true}
   if(page!=='assistant'){go('assistant');return true}
   return window.ytAssistantBack?.()||false
  }
  return ()=>{delete window.ytPageBack}
 })
 useEffect(()=>{if(!msg)remember(null)},[msg])
 useEffect(()=>{if(entry?.mode==='record'){window.scrollTo(0,0);say('')}},[entry?.mode])
 async function decide(item,action,task,target){
  if(lock)return
  setLock(true)
  try{
   await api('/inbox/decide','POST',{id:item.id,action,task,target:target?.id,before:target})
   open(null)
   await Promise.all([wx.update(),refresh()])
   if(action==='restore'){pending();remember(null);say('已恢复待确认')}
   else{
    remember(item)
    if(action==='accept')select(task.day)
    say(action==='ignore'?'建议已忽略':target?'已修改原日程':'已加入 '+task.day.slice(5)+' 的待办')
   }
  }finally{setLock(false)}
 }
 const editor=entry&&['edit','manual'].includes(entry.mode)
 return <main className="daily mobile13">
  <header><Logo/><button className="ytGear" aria-label="设置" onClick={()=>open({mode:'settings'})}><Gear/>{(updates.data?.appNew||updates.data?.modelNew)&&<i/>}</button></header>
  {updates.prompt}
  {entry?.mode==='settings'&&<Settings {...props}/>}
  <div className="mContent" hidden={page!=='assistant'||entry?.mode==='record'}>
   <Assistant {...props} active={page==='assistant'&&entry?.mode!=='record'} source={source} clearSource={()=>sourceFor(null)} after={async(ds,n)=>{await refresh();select(ds);change('calendar');go('schedule');say(n?'已加入 '+n+' 项日程':'相同日程已存在')}}/>
  </div>
  {(page!=='assistant'||entry?.mode==='record')&&<div className="mContent">
  {entry?.mode==='record'?<RecordPage key={entry.item.id} item={entry.item} {...{api,tasks,open,decide,bring,busy:lock}}/>:
   page==='today'?<Today {...props} go={pending} add={add}/>:page==='inbox'?
   <InboxList {...{wx,open,archive,setArchive,filter,setFilter}}/>:<Schedule {...props} add={add}/>}
  </div>}
  {entry?.mode!=='record'&&<nav className="mBar">
   {[['assistant','助理',Sparkles],['today','今天',Sun],['inbox','收件箱',Inbox],['schedule','日程',CalendarDays]].map(([id,name,Icon])=>
    <button key={id} aria-pressed={page===id} onClick={()=>id==='inbox'?pending():go(id)}><Icon/>{name}
     {id==='inbox'&&wx.count>0&&<sup>{wx.count>99?'99+':wx.count}</sup>}</button>)}
   <button onClick={add} aria-label="快速添加"><Plus/></button>
  </nav>}
  {['quick','text'].includes(entry?.mode)&&<AddPanel api={api} open={open} lock={lock} setLock={setLock} initial={entry.text||''} done={async(n,extra)=>{await wx.update();pending();say(n+' 条已放入收件箱'+extra)}}/>}
  {editor&&<Editor entry={entry} chosen={page==='schedule'?day:today()} close={()=>open(null)}
   links={wx.history.filter(i=>i.taskId&&i.taskId===entry.task?.id)}
   after={async(ds,message)=>{await refresh();open(null);select(ds);say(message);if(page!=='today'||ds!==today()){change('calendar');go('schedule')}}}/>}
  {msg&&<div className="toast" role="status"><Check size={16}/>{msg}
    {undo&&<button disabled={lock} onClick={()=>decide(undo,'restore').catch(e=>{remember(null);say(e.message)})}>撤销</button>}</div>}
 </main>
}
