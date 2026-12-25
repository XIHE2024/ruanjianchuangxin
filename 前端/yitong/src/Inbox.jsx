import React,{useEffect,useState} from 'react'
import {ArrowLeft,CalendarClock,Camera,ChevronRight,History,Images,Inbox as Tray,MessageCircle,MessagesSquare,NotebookText,RefreshCw,ScanLine,ShieldCheck,Sparkles,Users,ZoomIn} from 'lucide-react'
import {makeDraft,Fields,fmt,isoTime} from './main'
import {matchChange} from './matchChange'

const stamp=s=>s?.slice(0,19).replace('T',' ')||'未提供'
const typeOf=i=>i.origin?.kind||'微信'
const nameOf=i=>i.origin?.sender||i.origin?.name||i.origin?.title||i.origin?.group||'微信通知'
const excerpt=i=>i.origin?.excerpt||i.draft.evidence?.[0]?.quote||''
function Badge({item}){
 const kind=typeOf(item)
 const Icon=kind==='群聊'?Users:kind==='文本'?NotebookText:item.source==='import'?Images:MessageCircle
 return <span className={'mBadge '+(item.source==='import'?'file':'')}><Icon/>{kind==='微信'?'类型未知':kind}</span>
}
export function RecordSource({item,api}){
 const o=item.origin||{},wechat=item.source==='android'
 const [preview,set]=useState(''),[big,zoom]=useState(false)
 useEffect(()=>{
  let ok=true
  if(item.hasPreview)api('/inbox/preview','POST',{id:item.id}).then(r=>{if(ok)set(r.preview)}).catch(()=>{})
  return ()=>{ok=false}
 },[item.id])
 return <div className="mSource">
  <div className="mBetween"><strong>{nameOf(item)}</strong><Badge item={item}/></div>
  {wechat&&<p>{o.group?'群聊 · '+o.group:o.kind==='私聊'?'微信私聊':o.sender?'微信通知 · 会话类型未提供':'微信通知 · 未提供明确的发送人'}</p>}
  {preview&&<button className={'mPic '+(big?'big':'')} onClick={()=>zoom(!big)} type="button" aria-label="缩放来源图片"><img src={preview} alt="来源缩略图"/><ZoomIn/></button>}
  {excerpt(item)&&<blockquote>{!wechat&&o.kind!=='文本'&&<ScanLine/>}{excerpt(item)}</blockquote>}
  <div className="mMeta">
   {wechat?<div>消息时间<small>{o.sent?stamp(new Date(o.sent+28800000).toISOString()):'通知未提供'}</small></div>
     :o.kind==='图片'?<div>拍摄时间<small>{o.shot?o.shot+(o.offset?' '+o.offset:''):'未提供'}</small></div>:null}
   <div>{wechat?'通知发布时间':'导入时间'}<small>{stamp(item.received)}</small></div>
  </div>
  {o.kind==='图片'&&<p><Camera size={14}/> 拍摄地点 · {o.gps||'无可用 GPS 信息'}</p>}
 </div>
}

export function InboxList({wx,open,archive,setArchive,filter,setFilter}){
 const pool=archive?wx.history:wx.items
 const kinds=['全部','私聊','群聊','图片','视频','文本','微信']
 const visible=pool.filter(i=>filter==='全部'||typeOf(i)===filter)
 return <>
  <div className="mBetween"><h1>{archive?'已处理':'收件箱'} <small>{pool.length}</small></h1>
   <button className="mLink" onClick={()=>{setArchive(!archive);setFilter('全部')}}>{archive?<Tray/>:<History/>}{archive?'待确认':'已处理 '+wx.history.length}</button></div>
  <div className="mBetween mChannel"><button onClick={()=>open({mode:'settings',page:'wechat'})}><MessagesSquare/> 微信 · {wx.access} <ChevronRight/></button>
   <button className="mLink" onClick={wx.update}><RefreshCw/>刷新</button></div>
  {(wx.issue||wx.queued>0||wx.enabled&&wx.status)&&<p className="mCaption">{wx.issue||(wx.queued?wx.queued+' 条整理中':wx.status)}</p>}
  <div className="mFilters">{kinds.filter((k,j)=>j<4||filter===k||pool.some(i=>typeOf(i)===k)).map(k=>
    <button key={k} aria-pressed={filter===k} onClick={()=>setFilter(k)}>{k==='微信'?'未知会话':k}</button>)}</div>
  <div className="mPanel mRecords">
   {visible.map(i=>{
    const o=i.origin||{},kind=typeOf(i),file=i.source==='import'
    return <button key={i.id} className="mRecord" onClick={()=>open({mode:'record',item:i})}>
     <span className={'mAvatar '+(file?'file':kind==='私聊'?'direct':'')}>{file?(kind==='文本'?<NotebookText/>:<Images/>):o.sender?Array.from(o.sender)[0]:<MessageCircle/>}</span>
     <span className="mCopy">
      <span className="mBetween"><b>{nameOf(i)}</b><Badge item={i}/></span>
      <small>{i.state?(i.state==='accepted'?'已确认':'已忽略')+' · ':''}{o.group?o.group+' · ':''}{file?'导入 ':o.sent?'消息 ':'通知 '}{stamp(o.sent?new Date(o.sent+28800000).toISOString():i.received).slice(5,16)}</small>
      <span>{i.after?.title||i.draft.title||excerpt(i)||'请补充待办信息'}</span>
     </span><ChevronRight/>
    </button>
   })}
   {!visible.length&&<div className="mEmpty"><Tray/><strong>{archive?'暂无已处理记录':'暂无待确认事项'}</strong><p>{filter!=='全部'?'切换分类查看其他记录':archive?'近 7 天处理的记录会显示在这里':'可通过 ＋ 导入文字或照片，也可在设置中开启微信通知接收。'}</p></div>}
  </div>
  <p className="mPrivacy"><ShieldCheck/>本机保存来源 7 天 · 已确认待办保留</p>
 </>
}

export function RecordPage({item,tasks,open,api,decide,bring,busy}){
 const d=item.draft,o=item.origin||{}
 const suggested=makeDraft(d,item.hint||{},item.received.slice(0,10),item.source==='android'?'微信':typeOf(item))
 const [original]=useState(()=>d.rescheduled&&!item.state?matchChange(d,tasks,suggested,fmt,isoTime):null)
 const [target,pick]=useState(original)
 const [task,edit]=useState(()=>item.after||merge(original))
 const [error,warn]=useState('')
 function merge(t){
  return t?{...suggested,title:t.title,place:suggested.place||t.place,note:[t.note,suggested.note].filter(Boolean).join(' · ').slice(0,500)}:suggested
 }
 async function submit(action){
  warn('')
  try{await decide(item,action,task,target)}catch(e){warn(e.message)}
 }
 return <>
  <div className="mBetween"><button className="mLink" disabled={busy} onClick={()=>open(null)}><ArrowLeft/>收件箱</button><small>{item.state==='accepted'?'已确认':item.state?'已忽略':'待确认'}</small></div>
  <section className="mPanel"><RecordSource {...{item,api}}/><button className="mLink" onClick={()=>bring(item)}><Sparkles/>交给忆瞳助理</button></section>
  <section className="mPanel mReview">
   <div className="mBetween"><h3><Sparkles/> {item.state?'待办记录':'待办建议'}</h3><small>{d.engine||'本机整理'}</small></div>
   {d.rescheduled&&!item.state&&<label className="mTarget">检测到改期，请核对原日程
    <select value={target?.id||''} onChange={e=>{const t=tasks.find(x=>x.id===e.target.value);pick(t);edit(merge(t))}}>
     <option value="">不修改原日程，单独新增</option>
     {tasks.filter(t=>!t.done).map(t=><option key={t.id} value={t.id}>{t.day} {t.clock} · {t.title}</option>)}
    </select></label>}
   {!item.state&&<>
    {item.warnings?.map((w,i)=><p key={i} className="attention">{w}</p>)}
    {(!d.starts_at||(!o.sent&&item.source==='android')||d.commitment==='tentative')&&<p className="mCaption">请核对事项、日期和时间。{item.source==='android'&&!o.sent?'相对日期按通知发布时间推算。':''}</p>}
   </>}
   <fieldset disabled={busy||!!item.state}><Fields task={task} update={p=>edit(t=>({...t,...p}))}/></fieldset>
   {error&&<p role="alert">{error}</p>}
   {item.state?<button className="mPrimary" disabled={busy} onClick={()=>submit('restore')}>{item.state==='accepted'?'撤销本次保存并恢复建议':'恢复待确认'}</button>
    :<div className="mActions"><button disabled={busy} onClick={()=>submit('ignore')}>忽略</button>
    <button className="mPrimary" disabled={busy||!task.day||!task.title.trim()} onClick={()=>submit('accept')}><CalendarClock/>{target?'确认改期':'加入每日待办'}</button></div>}
  </section>
 </>
}
