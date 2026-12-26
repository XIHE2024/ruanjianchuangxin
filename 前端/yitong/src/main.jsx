import React,{useEffect,useState,useRef} from 'react'
import {createRoot} from 'react-dom/client'
import {GlassTabs,GlassButton,GlassSlideToConfirm,GlassStyles} from './components/liquid-glass'
import {GlassInput} from './components/liquid-glass/glass-input'
import {ArrowRight,UserRound,LockKeyhole,Eye,EyeOff,ShieldCheck,CalendarDays,List,Plus,Check,ChevronLeft,ChevronRight,Settings as Gear,ImagePlus,MessagesSquare,ArrowUpRight,CalendarCheck2,Clock3,MapPin,X,Sparkles,Trash2,CheckCircle2,PenLine,FileText,LoaderCircle,ChevronDown,Video} from 'lucide-react'
import {readFiles} from './media'
import './style.css'
import Wechat,{useWechat} from './Wechat'
import {useUpdates} from './Updates'
import Settings from './Settings'
import Mobile from './Mobile'
import {RecordSource} from './Inbox'

const fmt=d=>new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Shanghai'}).format(d)
const isoTime=d=>new Intl.DateTimeFormat('en-GB',{hour:'2-digit',minute:'2-digit',timeZone:'Asia/Shanghai'}).format(d)
const today=()=>fmt(new Date())
const date=s=>new Date(s+'T12:00:00+08:00')
const shift=(s,n)=>fmt(new Date(+date(s)+86400000*n))
const week='日一二三四五六'
const label=s=>Number(s.slice(5,7))+'月'+Number(s.slice(8))+'日 · 周'+week[date(s).getUTCDay()]
const blank=day=>({title:'',clock:'',day,place:'',note:'',source:'手动',done:false,selected:true})
let receive=null
const phone=window.YitongPhone
const calls=new Map()
let requestNo=0
window.ytReply=(id,result)=>{
 const callback=calls.get(id)
 if(callback){calls.delete(id);callback(result)}
}
async function offlineRequest(path,method,body,token){
 if(body instanceof Blob)body={image:await new Promise((resolve,reject)=>{
   const reader=new FileReader()
   reader.onload=()=>resolve(reader.result.split(',')[1])
   reader.onerror=()=>reject(Error('读取图片失败'))
   reader.readAsDataURL(body)
 })}
 const id=++requestNo
 const data=await new Promise((resolve,reject)=>{
   const timer=setTimeout(()=>{calls.delete(id);reject(Error('手机处理超时，请重试'))},150000)
   calls.set(id,value=>{clearTimeout(timer);resolve(value)})
   phone.call(id,path,method,JSON.stringify(body||{}),token||'')
 })
 if(data.expired&&token&&token===sessionStorage.getItem('yt-session')){sessionStorage.removeItem('yt-session');window.dispatchEvent(new Event('expired'))}
 if(data.error)throw Error(data.error)
 return data
}
window.yitongReceive=text=>{if(receive)receive(text);else window.pendingShare=text}
async function api(path,method='GET',body){
 const token=sessionStorage.getItem('yt-session')
 if(phone)return offlineRequest(path,method,body,token)
 const raw=body instanceof Blob
 const headers={'X-Yitong':'1','Content-Type':raw?'image/jpeg':'application/json'}
 if(token)headers.Authorization='Bearer '+token
 let res
 try{res=await fetch('/api'+path,{method,headers,body:raw?body:body?JSON.stringify(body):undefined})}
 catch{throw Error('本机连接中断，请检查忆瞳服务后重试')}
 if(res.status===401&&token&&path!=='/login'){sessionStorage.removeItem('yt-session');window.dispatchEvent(new Event('expired'))}
 const data=await res.json().catch(()=>({detail:'服务暂时不可用'}))
 if(!res.ok)throw Error(data.detail||'请求失败')
 return data
}
const Logo=()=> <div className="brand"><img src="/icon.svg" alt=""/>忆瞳</div>
function Login({onLogin,shared}){
 const [signup,register]=useState(false), [visible,toggle]=useState(false), [name,setName]=useState(''), [pwd,setPwd]=useState(''), [error,setError]=useState(''),[busy,setBusy]=useState(false)
 async function submit(e){
  e.preventDefault()
  if(busy)return
  setBusy(true);setError('')
  try{
   const r=await api(signup?'/register':'/login','POST',{name,password:pwd})
   sessionStorage.setItem('yt-session',r.token)
   await onLogin()
  }catch(err){setError(err.message)}finally{setBusy(false)}
 }
 return <main className="login">
  <section className="scenery"><Logo/><div className="pitch"><h2>把散落的日常，<br/>放回时间里。</h2><p>聊天、照片与视频，汇成每天的待办。</p></div></section>
  <section className="access">
   <form className="frost loginForm" onSubmit={submit}>
    <div className="intro"><h1>{signup?'创建账号':'欢迎回来'}</h1>
    <p>{shared?'登录后继续整理分享的内容':signup?(phone?'在这部手机上创建你的忆瞳账号':'在这台电脑上创建你的忆瞳账号'):'登录忆瞳，查看你的每日待办'}</p></div>
    <div className="field"><label htmlFor="username">用户名</label>
    <GlassInput id="username" autoComplete="username" size="lg" className="w-full" value={name} onValueChange={setName} clearLabel="清除用户名" start={<UserRound size={18}/>} placeholder={signup?'2–32 个字符':'输入用户名'} maxLength={32} required /></div>
    <div className="field"><label htmlFor="password">密码</label><div className="pass">
    <GlassInput id="password" className="w-full" inputClassName="pr-10" size="lg" type={visible?'text':'password'} value={pwd} onValueChange={setPwd} clearable={false} start={<LockKeyhole size={18}/>} placeholder={signup?'至少 8 位，请使用独立密码':'输入密码'} autoComplete={signup?'new-password':'current-password'} maxLength={128} required/>
    <button type="button" className="peek" aria-label={visible?'隐藏密码':'显示密码'} onClick={()=>toggle(!visible)}>{visible?<EyeOff size={19}/>:<Eye size={19}/>}</button></div></div>
    {error&&<p role="alert">{error}</p>}
    <GlassButton type="submit" material="tinted" disabled={busy} size="lg" className="primary w-full bg-blue-600 text-white" icon={<ArrowRight/>}>{busy?'验证中…':signup?'注册并登录':'登录'}</GlassButton>
    <p className="mode">{signup?'已有账号？':'第一次使用忆瞳？'}<button type="button" onClick={()=>{register(!signup);setPwd('');toggle(false);setError('')}}>{signup?'返回登录':'创建账号'}</button></p>
   </form>
   <div className="privacy"><ShieldCheck size={15}/>{phone?'登录后本机保持登录，可在设置中退出':'本机账号 · 内容在这台电脑上处理'}</div>
  </section>
 </main>
}

function Calendar({day,select,items}){
 const start=day.slice(0,7)+'-01',offset=(date(start).getUTCDay()+6)%7
 function move(n){const d=date(start);d.setUTCMonth(d.getUTCMonth()+n);select(fmt(d))}
 const days=new Date(Date.UTC(+day.slice(0,4),+day.slice(5,7),0)).getUTCDate()
 return <section className="month frost">
 <div className="monthTop"><h2>{day.slice(0,4)} 年 {+day.slice(5,7)} 月</h2><div className="row">
 <button aria-label="上个月" onClick={()=>move(-1)}><ChevronLeft/></button><button onClick={()=>select(today())}>今天</button><button aria-label="下个月" onClick={()=>move(1)}><ChevronRight/></button></div></div>
 <div className="grid7">{'一二三四五六日'.split('').map(w=><small key={w}>{w}</small>)}
 {Array.from({length:Math.ceil((days+offset)/7)*7},(_,i)=>{
 const ds=shift(start,i-offset), group=items.filter(t=>t.day===ds)
 return <button key={ds} onClick={()=>select(ds)} aria-label={ds+'，'+group.length+' 项'} aria-pressed={day===ds} className={[(ds.slice(0,7)!==start.slice(0,7)?'outside':''),ds===today()?'today':'',ds===day?'picked':''].join(' ')}>{+ds.slice(8)}
 <span>{group.slice(0,3).map(t=><i key={t.id} className={t.done?'gray':''}/>)}</span></button>})}
 </div></section>
}

function Row({task,edit,complete}){
 return <div className={'task '+(task.done?'done':'')}>
 <button aria-label={task.done?'恢复待办':'标记完成'} className="circle" onClick={()=>complete(task)}>{task.done&&<Check size={15}/>}</button>
 <button className="taskBody" onClick={()=>edit(task)}><div><h3>{task.title}</h3>
 <div className="info"><Clock3/>{task.clock||'时间待定'}{task.place&&<><MapPin/>{task.place}</>}<small>{task.source}</small></div></div>
 <ChevronRight size={16}/></button></div>
}

function Fields({task,update}){
 return <div className="fields">
 <input aria-label="待办事项" placeholder="要做什么？" maxLength={120} value={task.title} onChange={e=>update({title:e.target.value})}/>
 <div className="pair"><label>日期<input type="date" value={task.day} onChange={e=>update({day:e.target.value})}/></label>
 <label>时间<input type="time" value={task.clock} onChange={e=>update({clock:e.target.value})}/></label></div>
 <input aria-label="地点" placeholder="地点（可选）" value={task.place} onChange={e=>update({place:e.target.value})} maxLength={160}/>
 <textarea aria-label="备注" placeholder="备注（可选）" rows={2} value={task.note} onChange={e=>update({note:e.target.value})} maxLength={500}/>
 </div>
}

function makeDraft(d,hint,reference,source){
 const when=d.starts_at||d.due_at,dt=when?new Date(when):null,known=dt&&Number.isFinite(dt.getTime())
 const other=d.assignee==='other',maybe=d.commitment==='tentative'
 const conflict=known&&hint.day&&fmt(dt)!==hint.day
 const day=hint.day||(known?fmt(dt):reference)
 return {...blank(day),clock:known?isoTime(dt):hint.clock||'',title:d.title,place:d.location||'',source,
  note:[d.detail,!conflict&&d.due_at?'截止 '+d.due_at:''].filter(Boolean).join(' · ').slice(0,500),selected:!other&&!maybe,
  attention:[conflict?'模型日期与原文不一致，已按消息日期推算，请核对':'',!known?(hint.day||hint.clock?'模型未给出完整时间，已按原文和参考日预填，请核对':'模型未确定时间，已预填参考日期，请核对'):'',other?'可能是他人的安排':'',maybe?'意向待定':''].filter(Boolean).join(' · '),
  evidence:[...new Set(d.evidence.map(e=>e.quote))].join(' / ')}
}

function Editor({entry,close,after,chosen,links=[]}){
 const suggestion=entry.mode==='suggestion'
 const manual=entry.mode==='manual',editing=entry.mode==='edit'
 const [text,put]=useState(entry.text||''),[reference,ref]=useState(today()),[source,from]=useState(entry.text?'分享文本':'聊天文本')
 const [pending,set]=useState(''),[err,warn]=useState(''),[review,preview]=useState(manual||editing||suggestion?[entry.task||blank(chosen)]:null)
 const [tags,tag]=useState([]),[notes,note]=useState(entry.item?.warnings||[]),[deleting,ask]=useState(false),[seconds,tick]=useState(0)
 const file=useRef(null)
 useEffect(()=>{if(!pending)return;tick(0);const id=setInterval(()=>tick(x=>x+1),1000);return()=>clearInterval(id)},[pending])
 useEffect(()=>{if(entry.mode==='media')file.current?.click()},[])
 async function load(files){
  if(!files.length)return
  warn('');set('正在读取')
  try{
   const r=await readFiles(files,api,set)
   put(t=>[t,r.text].filter(Boolean).join('\n'));from(r.source);tag(old=>[...new Set([...old,...r.tags])])
   if(!r.text)warn('没有读到文字，请补充画面中需要做的事。物体标签仅供参考。')
  }catch(e){warn(e.message)}finally{set('')}
 }
 async function analyze(){
  warn('');set('Qwen 正在整理')
  try{
   const r=await api('/extract','POST',{text,reference})
   if(!r.drafts.length){warn('未发现明确的待办，请补充行动和日期，或手动添加。');return}
   note(r.warnings)
   preview(r.drafts.map(d=>makeDraft(d,r.hint,reference,source)))
  }catch(e){warn(e.message)}finally{set('')}
 }
 const selected=review?.filter(x=>x.selected!==false)||[]
 const valid=selected.length>0&&selected.every(x=>x.title.trim()&&x.day)
 async function save(){
  if(!valid||pending)return
  warn('');set('正在保存')
  try{
   const r=editing?await api('/tasks/'+entry.task.id,'PUT',selected[0]):await api('/tasks','POST',{tasks:selected,suggestion:entry.item?.id})
   const msg=editing?'已更新待办':'已同步 '+r.added+' 条'+(r.added<selected.length?'，跳过 '+(selected.length-r.added)+' 条重复项':'')
   await after(selected[0].day,msg)
  }catch(e){warn(e.message);throw e}finally{set('')}
 }
 async function remove(){
  try{await api('/tasks/'+entry.task.id,'DELETE');await after(chosen,'待办已删除')}catch(e){warn(e.message)}
 }
 return <div className="veil"><section className="sheet frost" role="dialog" aria-modal="true" aria-label="整理待办">
 <div className="sheetTop"><h2>{editing?'编辑待办':manual?'新建待办':review?'核对待办':'导入内容'}</h2><button disabled={!!pending} aria-label="关闭" onClick={close}><X/></button></div>
 <div className="sheetScroll" key={review?'review':'input'}>
 {!review?<><div className="hint"><MessagesSquare size={18}/><span>粘贴微信聊天、通知或笔记，也可以选择截图、照片、视频和 TXT 文件。</span></div>
 <button className="drop" disabled={!!pending} onClick={()=>file.current.click()}><ImagePlus/><span>选择照片、视频或文本文件<small>一次最多 6 个 · 每段视频最多抽取 6 帧</small></span><ArrowUpRight size={17}/></button>
 <input type="file" accept="image/*,video/*,.txt,text/plain" multiple hidden ref={file} onChange={e=>{load([...e.target.files]);e.target.value=''}}/>
 {tags.length>0&&<div className="tags">可能的物体 · 点击加入备注{tags.map(t=><button key={t} onClick={()=>put(x=>x+'\n画面背景可能有 '+t+'，仅供参考。')}>{t} ＋</button>)}</div>}
 <div className="between"><label htmlFor="raw">原文与识别结果</label><button disabled={!!pending} onClick={()=>{put('明天下午三点在图书馆开组会。');from('示例');tag([])}}>试试示例</button></div>
 <textarea id="raw" disabled={!!pending} rows={5} placeholder="在这里粘贴聊天，或补充画面中的安排…" value={text} onChange={e=>put(e.target.value)}/>
 <div className="between minor"><span>每次最多提取 3 条待办</span><span>{text.length} / 5000</span></div>
 <label className="between">消息参考日期<input type="date" disabled={!!pending} value={reference} onChange={e=>ref(e.target.value)}/></label>
 <div className="hint"><ShieldCheck size={16}/>画面在本机识别，确认后只保存待办字段。</div>
 </>:<>
 {links.map(i=><details key={i.id}><summary>查看来源 · {i.origin?.kind||'微信'} · {i.received.slice(5,16).replace('T',' ')}</summary>
 <RecordSource item={i} api={api}/></details>)}
 {text&&<details><summary>对照原文 · {source}</summary><p className="original">{text}</p></details>}
 {notes.map((n,i)=><p key={i} className="attention">{n}</p>)}
 {review.map((task,i)=>{
 const change=part=>preview(old=>old.map((t,j)=>j===i?{...t,...part}:t))
 return <div key={i} className="draft">
 {!manual&&!editing&&<label className="check"><input type="checkbox" checked={task.selected} onChange={e=>change({selected:e.target.checked})}/>同步第 {i+1} 条</label>}
 {task.attention&&<p className="attention">{task.attention}</p>}
 {task.evidence&&<p className="quote">“{task.evidence}”</p>}
 <Fields task={task} update={change}/></div>})}
 {editing&&(deleting?<div className="between">确认删除这条待办？<button onClick={()=>ask(false)}>取消</button><button className="red" onClick={remove}>确认删除</button></div>:<button className="red row" onClick={()=>ask(true)}><Trash2 size={16}/>删除待办</button>)}
 </>}
 {err&&<p role="alert">{err}</p>}
 </div>
 <div className="sheetFoot">
 {pending&&<div className="working"><LoaderCircle size={17} className="spin"/>{pending} · {seconds} 秒</div>}
 {!review?<GlassButton className="primary w-full bg-blue-600 text-white" material="tinted" size="lg" icon={<Sparkles/>} onClick={analyze} disabled={!text.trim()||text.length>5000||!reference||!!pending}>用本机模型整理</GlassButton>
 :editing||manual?<GlassButton className="primary w-full bg-blue-600 text-white" material="tinted" size="lg" disabled={!valid||!!pending} onClick={()=>save().catch(()=>{})}>保存待办</GlassButton>
 :<><GlassSlideToConfirm size="lg" className="w-full" fillClassName="bg-blue-600 text-white" disabled={!valid} onConfirm={save} pendingLabel="同步中" successLabel="已同步" errorLabel="请重试">{'滑动同步 '+selected.length+' 条待办'}</GlassSlideToConfirm>
 <div className="between">{suggestion?<button disabled={!!pending} onClick={close}>返回收件箱</button>:<button disabled={!!pending} onClick={()=>{preview(null);warn('')}}>返回修改原文</button>}
 <button disabled={!valid||!!pending} onClick={()=>save().catch(()=>{})}>点击确认同步</button></div></>}
 </div>
 </section></div>
}

function Daily({user,tasks,remembered,refresh,logout,shared,clearShare}){
 const [view,change]=useState('calendar'),[day,select]=useState(today()),[entry,open]=useState(null),[msg,say]=useState(''),[status,setStatus]=useState(null)
 useEffect(()=>{if(shared&&!entry){open({mode:'text',text:shared});clearShare()}},[shared,entry])
 useEffect(()=>{if(!msg)return;const t=setTimeout(()=>say(''),3600);return()=>clearTimeout(t)},[msg])
 useEffect(()=>{const check=()=>api('/status').then(setStatus).catch(()=>setStatus(null));check();const id=setInterval(()=>{if(!document.hidden){check();refresh().catch(()=>{})}},12000);return()=>clearInterval(id)},[])
 const wx=useWechat(api,entry)
 const updates=useUpdates(api,entry,open)
 if(phone)return <Mobile {...{api,user,tasks,remembered,refresh,logout,day,select,entry,open,status,wx,updates,msg,say,toggle,view,change}}/>
 const dates=view==='calendar'?[day]:[...new Set(tasks.map(t=>t.day))]
 const dayTasks=tasks.filter(t=>t.day===day)
 const count=dayTasks.filter(t=>t.done).length
 async function toggle(t){
  try{await api('/tasks/'+t.id,'PUT',{...t,done:!t.done});await refresh()}catch(e){say(e.message)}
 }
 const renderTasks=ds=><section className="dayBlock" key={ds}><div className="between"><h3>{ds===today()?'今天 · ':''}{label(ds)}</h3><small>{tasks.filter(t=>t.day===ds&&!t.done).length} 项未完成</small></div>
 {tasks.filter(t=>t.day===ds).map(t=><Row key={t.id} task={t} complete={toggle} edit={task=>open({mode:'edit',task})}/>)}</section>
 return <main className="daily">
 <header><Logo/><button className="ytGear" title="设置" aria-label="设置" onClick={()=>open({mode:'settings'})}><Gear size={22}/>{(updates.data?.appNew||updates.data?.modelNew)&&<i/>}</button></header>
 {updates.prompt}
 {entry?.mode==='settings'&&<Settings {...{api,user,tasks,status,wx,updates,logout,entry,open}}/>}
 <div className="dashboard">
 <section className="activity"><div className="hero"><div><h1>每日待办</h1><p>{label(day)}　已完成 {count} / {dayTasks.length}</p></div>
 <GlassButton size="md" className="primary bg-blue-600 text-white" material="tinted" onClick={()=>open({mode:'text'})} iconPosition="start" icon={<Plus/>}>导入内容</GlassButton></div>
 <div className="actions"><button onClick={()=>open({mode:'text'})}><MessagesSquare/>聊天文本</button><button onClick={()=>open({mode:'media'})}><ImagePlus/>照片视频</button><button onClick={()=>open({mode:'manual'})}><PenLine/>手动添加</button></div></section>
 <Wechat wx={wx} api={api} open={open} entry={entry} convert={item=>makeDraft(item.draft,item.hint,item.received.slice(0,10),'微信')}/>
 <section className="switcher"><GlassTabs aria-label="展示方式" className="viewTabs" highlightClassName="bg-white" size="lg" value={view} onValueChange={change} options={[{value:'calendar',icon:<CalendarDays/>,label:'日历'},{value:'list',icon:<List/>,label:'时间列表'}]}/></section>
 {view==='calendar'&&<Calendar day={day} select={select} items={tasks}/>}
 <section className="schedule frost">
 {dates.map(renderTasks)}
 {!(view==='calendar'?dayTasks.length:tasks.length)&&<div className="empty"><div><CalendarCheck2 size={32}/></div><h3>{view==='calendar'?'这一天还没有安排':'还没有待办'}</h3><p>从聊天或照片里整理一件事吧</p><button onClick={()=>open({mode:'text'})}>导入内容 <ArrowRight size={15}/></button></div>}
 </section></div>
 {msg&&<div className="toast" role="status"><CheckCircle2 size={17}/>{msg}</div>}
 {entry&&!['wechat','settings'].includes(entry.mode)&&<Editor entry={entry} chosen={day} close={()=>open(entry.mode==='suggestion'?{mode:'wechat'}:null)} after={async(ds,message)=>{await refresh();open(null);select(ds);say(message)}}/>}
 </main>
}

export {today,label,fmt,isoTime,makeDraft,Calendar,Row,Fields,Editor,Logo}
function App(){
 const [state,set]=useState(null),[shared,share]=useState(window.pendingShare||''),[checking,check]=useState(!!phone||!!sessionStorage.getItem('yt-session'))
 async function refresh(){const token=sessionStorage.getItem('yt-session');const r=await api('/tasks');if(token===sessionStorage.getItem('yt-session'))set(r)}
 useEffect(()=>{
   const expire=()=>set(null)
   window.addEventListener('expired',expire);receive=share
   if(window.pendingShare)share(window.pendingShare)
   window.pendingShare=''
   async function start(){
     if(phone){
       sessionStorage.removeItem('yt-session')
       const saved=await api('/session')
       if(!saved.token)return
       sessionStorage.setItem('yt-session',saved.token)
     }
     await refresh()
   }
   if(checking)start().catch(()=>set(null)).finally(()=>check(false))
   return()=>{receive=null;window.removeEventListener('expired',expire)}
 },[])
 async function logout(){
  try{await api('/logout','POST',{})}catch(e){if(phone)throw e}
  sessionStorage.removeItem('yt-session');set(null);share('')
 }
 return <><GlassStyles/>{checking?<main className="wait"><Logo/></main>:state?<Daily user={state.name} remembered={state.remembered} tasks={state.tasks} refresh={refresh} logout={logout} shared={shared} clearShare={()=>share('')}/>:<Login shared={shared} onLogin={refresh}/>}</>
}
createRoot(document.getElementById('root')).render(<App/>)

