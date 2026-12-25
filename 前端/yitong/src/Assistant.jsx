import React,{useEffect,useRef,useState} from 'react'
import {ArrowUp,ArrowUpRight,ArrowLeft,BookOpen,ChevronRight,ImagePlus,MessagesSquare,Image,Clipboard,CalendarPlus,Bookmark,History,X,Check,Trash2,Search,LoaderCircle,Link2,NotebookPen,RotateCw,CheckCircle2,Circle,Sparkles,Plus,CalendarDays} from 'lucide-react'
import {GlassButton,GlassSlideToConfirm} from './components/liquid-glass'
import {library,rank,promptFor,validate,toEvents,modes,inferMode} from './life'
import {readFiles} from './media'
import {today,label} from './main'
import {RecordSource} from './Inbox'
import Crystal from './LifeCrystal'
import './life.css'

function Row({m,click,selected}){
 const Icon=m.source==='微信'?MessagesSquare:m.source==='日程'?CalendarDays:m.source==='图片'?Image:NotebookPen
 return <button className="lifeRow" onClick={click}>
  <span className="lifeIcon" data-kind={m.source}><Icon/></span>
  <span><b>{m.title}</b><small>{m.source} · {m.task?.day||(m.at?new Date(m.at).toLocaleString('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit',hour12:false}):'本轮使用')}</small></span>
  {selected==null?<ChevronRight/>:selected?<CheckCircle2 color="#3860de"/>:<Circle/>}
 </button>
}
function Panel({title,close,children}){
 const ref=useRef()
 useEffect(()=>{const el=ref.current;el.showModal();return()=>el.close()},[])
 return <dialog ref={ref} className="lifePanel" aria-label={title} onCancel={e=>{e.preventDefault();close()}}>
  <div className="lifeTop"><h2>{title}</h2><button aria-label="关闭" onClick={close}><X/></button></div>
  <div className="lifeBody">{children}</div>
 </dialog>
}
function Events({initial,save}){
 const [list,set]=useState(initial),[error,warn]=useState(''),[working,wait]=useState(false)
 const change=(i,k,v)=>set(list.map((a,j)=>j===i?{...a,[k]:v}:a))
 return <>
 <p>根据文字预填，请核对每一项日期、时间和内容。确认后加入本机日程。</p>
 {list.map((a,i)=><div className="lifeEvent" key={i}>
 <input placeholder="事项" aria-label="事项名称" value={a.title} onChange={e=>change(i,'title',e.target.value)} maxLength={110}/>
 <div className="row"><input type="date" aria-label="日期" value={a.day} onChange={e=>change(i,'day',e.target.value)}/><input type="time" aria-label="时间" value={a.clock} onChange={e=>change(i,'clock',e.target.value)}/>{list.length>1&&<button aria-label="移除此项" onClick={()=>set(list.filter((_,j)=>j!==i))}><X/></button>}</div></div>)}
 {list.length<8&&<button className="mLink" onClick={()=>set([...list,{day:list[0].day,clock:'',title:''}])}><Plus/>再加一项</button>}
 {error&&<p role="alert">{error}</p>}
 <GlassSlideToConfirm className="w-full" size="lg" disabled={working||list.some(x=>!x.title.trim()||!x.day)} onConfirm={async()=>{wait(true);try{await save(list)}catch(e){wait(false);warn(e.message);throw e}}} pendingLabel="保存中" successLabel="已保存" errorLabel="请重试">滑动确认加入日程</GlassSlideToConfirm>
 </>
}

export default function Assistant({api,wx,tasks,open,entry,status,active,source,clearSource,after,say}){
 const [notes,setNotes]=useState([]),[turns,T]=useState([]),[q,Q]=useState(''),[mode,setMode]=useState(''),[busy,B]=useState(''),[error,E]=useState('')
 const [panel,M]=useState(''),[picked,P]=useState([]),[search,F]=useState(''),[detail,D]=useState(null),[note,N]=useState(''),[auto,match]=useState(true)
 const file=useRef(),input=useRef(),version=useRef(0),working=useRef(false)
 const mem=library([...wx.items,...wx.history],notes,tasks)
 const messages=mem.filter(x=>x.kind==='answer')
 const chosenMode=modes.find(x=>x[0]===mode)
 const history=panel==='history'
 const matches=(history?messages:mem.filter(x=>x.kind!=='answer')).filter(x=>(x.title+x.text+x.source).toLowerCase().includes(search.trim().toLowerCase()))
 const close=()=>M('')
 const focus=()=>requestAnimationFrame(()=>input.current?.focus())
 const clear=()=>{T([]);Q('');setMode('');P([]);E('');close();window.scrollTo(0,0)}
 const query=async()=>{
  const i=++version.current
  try{const r=await api('/life');if(i===version.current)setNotes(r.items||[])}
  catch(e){if(i===version.current)E(e.message)}
 }
 useEffect(()=>{if(active)query()},[active,wx.health?.last,wx.queued,wx.status,panel])
 useEffect(()=>{if(active&&source&&!busy){
  clear();P(library([source],[],[]));clearSource();focus()
 }},[active,source,busy])
 useEffect(()=>{
  if(!active)return
  window.ytAssistantBack=()=>{
   if(panel){close();return true}
   if(busy)return true
   if(turns.length||mode||picked.length||q){clear();return true}
   return false
  }
  return ()=>{delete window.ytAssistantBack}
 })
 useEffect(()=>{if(active&&!panel&&turns.length)document.querySelector('.lifeTurn:last-child')?.scrollIntoView({block:'start'})},[turns,active])
 function choose(m){
  if(picked.some(x=>x.id===m.id))P(picked.filter(x=>x.id!==m.id))
  else if(picked.length<3)P([...picked,m])
  else E('最多选择 3 条资料')
 }
 async function photo(list){
  if(!list.length||working.current)return
  if(picked.length+list.length>3){E('每次最多引用 3 条资料，请减少选择');return}
  E('');working.current=true;B('正在本机识别照片')
  try{
   const items=[]
   for(const f of list){
    const o={name:f.name}
    const r=await readFiles([f],api,B,o)
    const text=[r.text.trim(),o.shot&&'拍摄时间 '+o.shot,o.gps&&'GPS '+o.gps].filter(Boolean).join('\n')
    if(!text)throw Error('未识别出文字或拍摄信息，请选清晰的标签、票据或截图')
    items.push({id:'photo-'+Date.now()+'-'+items.length,title:f.name||'所选照片',source:'图片',text:text.slice(0,1500),preview:o.preview})
   }
   P([...picked,...items]);if(!q)Q(mode==='compare'?'请比较这些照片里的商品，说明各自特点和选择建议。':'请提炼照片里的关键信息。')
  }catch(e){E(e.message)}finally{B('');working.current=false}
 }
 async function ask(opts={}){
  const question=(opts.q??q).trim()
  if(!question||working.current)return
  const prior=opts.fresh?[]:opts.redo?turns.slice(0,-1):turns
  const last=prior.at(-1)
  const kind=opts.kind||mode||inferMode(question)
  let sources=opts.sources??(picked.length?picked:auto?rank(question,mem):[])
  if(!sources.length&&auto&&kind==='plan')sources=mem.filter(x=>x.task&&x.task.day>=today()).slice(0,2)
  if(!sources.length&&kind==='find'&&!last&&question.length<28&&!/[，：。\n]/.test(question)){E('没有匹配的资料，请换个关键词，或点「引用记忆」选择原文。');return}
  const request=promptFor(kind,question,sources,last)
  E('');close();working.current=true;B('Qwen 正在本机生成…')
  const turn={q:question,sources,kind}
  T([...prior,turn]);Q('');setMode('');P([]);input.current?.blur()
  try{
   const raw=await api('/life/ask','POST',{q:request.q,kind:request.kind,context:request.context})
   const answer=validate(request,raw.text)
   T([...prior.slice(-7),{...turn,...answer,ms:raw.ms}])
   try{await api('/life','POST',{title:question,text:answer.text,kind:'answer'});await query()}catch{E('本次回答未保存到最近对话')}
  }catch(e){T(prior);Q(question);setMode(kind);P(sources);E(e.message)}
  finally{working.current=false;B('')}
 }
 async function saveNote(){
  if(!note.trim())return
  try{
   const r=await api('/life','POST',{text:note,kind:'note'})
   if(picked.length<3)P([...picked,{id:r.id,source:'笔记',title:note.slice(0,18),text:note}])
   await query();close();say('已存入记忆库')
  }catch(e){E(e.message);close()}
 }
 async function add(list){
  const r=await api('/tasks','POST',{tasks:list.map(t=>({...t,source:'忆瞳助理',place:'',note:''}))})
  await after(list[0].day,r.added);close()
 }
 const show=m=>{D(m);M('detail')}
 const browse=p=>{F('');M(p)}
 const hour=new Date().getHours()
 const title=hour<6?'夜深了':hour<11?'早上好':hour<14?'中午好':hour<18?'下午好':'晚上好'
 const ready=!!status?.model
 return <div className="life" hidden={!active}>
 {!turns.length?<div className="lifeHero">
 <small>{label(today())}　·　{ready?'Qwen 本机':'生活助理'}</small>
 <h1>{title}，<br/>今天想<span>聊点什么</span>？</h1></div>:<>
 <div className="lifeTop"><button aria-label="新对话" onClick={clear} disabled={!!busy}><ArrowLeft/>新对话</button><button onClick={()=>browse('history')}><History/>最近对话</button></div>
 <div>{turns.map((t,i)=><section className="lifeTurn" key={i}>
 <p>{t.q}</p>
 <article className="frost"><div className="row"><img src="/icon.svg" width="28" alt=""/><b>忆瞳</b><small>Qwen3-0.6B {t.ms?'· '+(t.ms/1000).toFixed(1)+' 秒':''}</small></div>
 {t.text&&<p className="lifeOutput">{t.text.replace(/\*\*/g,'')}</p>}
 {t.note&&<small>{t.note}</small>}
 {!!t.sources.length&&<div className="lifeChips">{t.sources.map(m=><button key={m.id} onClick={()=>show(m)}><Link2/>{m.title.slice(0,18)}</button>)}</div>}
 {t.text&&<div className="lifeActions">
 <button onClick={async()=>{try{await navigator.clipboard.writeText(t.text);say('已复制')}catch{N(t.text);M('copy')}}}><Clipboard/>复制</button>
 <button onClick={()=>{N(t.text);M('note')}}><Bookmark/>保存笔记</button>
 <button onClick={()=>{D(toEvents(t.text,t.q,today()));M('events')}}><CalendarPlus/>加入日程</button>
 {i===turns.length-1&&<button disabled={!!busy} aria-label="重新生成" onClick={()=>ask({...t,redo:true})}><RotateCw/></button>}</div>}
 </article></section>)}</div></>}
 <div className="frost lifeInput">
 {chosenMode&&<button className="lifeMode" onClick={()=>setMode('')}>{chosenMode[1]} <X/></button>}
 {!!picked.length&&<div className="lifeChips">{picked.map(m=><button key={m.id} onClick={()=>choose(m)}><Link2/>{m.title.slice(0,16)}<X/></button>)}</div>}
 <textarea rows={2} maxLength={750} ref={input} aria-label="问忆瞳" value={q} disabled={!!busy} onChange={e=>Q(e.target.value)} placeholder={chosenMode?.[3]||(turns.length?'继续追问，或换种说法…':'问问忆瞳，或粘贴一段消息…')}/>
 <div className="lifeTools"><input type="file" multiple hidden accept="image/*" ref={file} onChange={e=>{const selected=[...e.target.files];e.target.value='';photo(selected)}}/>
 <button disabled={!!busy} aria-label="添加照片" onClick={()=>file.current.click()}><ImagePlus/></button>
 <button disabled={!!busy} onClick={()=>browse('pick')}><BookOpen/>引用记忆</button>
 <button aria-pressed={auto} onClick={()=>match(!auto)}>{auto?'自动匹配':'仅手选'}</button>
 <GlassButton material="tinted" className="lifeSend bg-blue-600 text-white" disabled={!!busy} aria-label="发送" icon={busy?<LoaderCircle className="spin"/>:<ArrowUp/>} onClick={()=>q.trim()?ask():focus()}/>
 </div></div>
 {busy&&<p role="status" className="mCaption">{busy}</p>}
 {error&&<p role="alert" className="mCaption">{error}</p>}
 {status&&!ready&&<button className="lifeSetup" onClick={()=>open({mode:'settings',page:'versions'})}>下载或检查本机模型，启用助理 <ChevronRight/></button>}
 {!turns.length&&<>
 <div className="lifeTop"><h2>试试这些</h2><button onClick={()=>browse('history')}><History/>最近对话</button></div>
 <div className="lifeScenes">{modes.map(([kind,name,sub])=><button disabled={!!busy} key={kind} className={'frost '+kind} aria-pressed={kind===mode} onClick={()=>{
   setMode(kind);E('')
   if((kind==='find'||kind==='reply')&&!picked.length&&mem.length)browse('pick')
   else focus()
 }}><Crystal kind={kind}/><ArrowUpRight className="up"/><b>{name}</b><small>{sub}</small></button>)}</div>
 <div className="lifeTop"><h2>最近记忆</h2><button onClick={()=>browse('memory')}>记忆库<ChevronRight/></button></div>
 <div className="mPanel">{mem.filter(x=>x.kind!=='answer').slice(0,3).map(m=><Row key={m.id} m={m} click={()=>show(m)}/>)}
 {!mem.some(x=>x.kind!=='answer')&&<div className="lifeEmpty"><p>可引用收件箱中的消息、照片文字或未完成的日程。</p><button className="mLink" onClick={()=>open({mode:'settings',page:'wechat'})}><MessagesSquare/>微信授权</button></div>}
 </div></>}
 <p className="mPrivacy">本机生成，结果请核对。自动匹配最多两条记忆，长文截取开头。对话保留 7 天，消息不会自动发送。</p>
 {['history','pick','memory'].includes(panel)&&<Panel title={history?'最近对话':panel==='pick'?'选择资料 · '+picked.length+'/3':'记忆库'} close={close}>
  <div className="lifeSearch"><Search/><input placeholder="搜索名称或原文" value={search} onChange={e=>F(e.target.value)}/></div>
  {!history&&<div className="lifeTop"><button onClick={()=>{N('');M('note')}}><Plus/>新增笔记</button><button onClick={()=>{close();open({mode:'settings',page:'wechat'})}}>微信授权<ChevronRight/></button></div>}
  <small>{history?'保留近 7 天的问题和回答。选中记录可继续追问。':'显示收件箱来源、已保存的笔记、微信记忆及未完成日程。最多选 3 条，未选择时可按关键词自动匹配。'}</small>
  {!matches.length&&<p>暂无匹配内容</p>}
  {matches.map(m=><Row key={m.id} m={m} selected={panel==='pick'?picked.some(x=>x.id===m.id):undefined} click={()=>panel==='pick'?choose(m):show(m)}/>)}
  {panel==='pick'&&<button className="mPrimary lifeSticky" onClick={()=>{if(!q&&picked.length&&mode==='reply')Q('请帮我拟一条得体的回复。');close();focus()}}>确认选择 · {picked.length}</button>}
 </Panel>}
 {panel==='detail'&&<Panel title={detail.title} close={close}>
   {detail.item?<RecordSource item={detail.item} api={api}/>:<>{detail.preview&&<img src={detail.preview} alt="本轮照片"/>}<p className="lifeOutput">{detail.text}</p></>}
   {detail.kind==='answer'?<button className="mPrimary" disabled={!!busy} onClick={()=>{clear();T([{q:detail.title,text:detail.text,sources:[],kind:'chat'}]);focus()}}>继续追问</button>:
    <><button className="mPrimary" disabled={!!busy} onClick={()=>{clear();P([detail]);focus()}}>带到对话</button><div className="lifeTop">
     <button disabled={!!busy} onClick={()=>ask({q:'简短总结资料中的要点，保留原文里的时间和地点。',kind:'summary',sources:[detail],fresh:true})}><Sparkles/>提炼重点</button>
     {detail.source==='微信'&&<button disabled={!!busy} onClick={()=>{clear();P([detail]);setMode('reply');focus()}}><MessagesSquare/>帮我回复</button>}
    </div></>}
   {detail.kind&&<button className="mLink" onClick={()=>M('delete')}><Trash2/>删除记录</button>}
 </Panel>}
 {panel==='delete'&&<Panel title="确认删除这条记录？" close={close}><p>删除本机记录，已确认的日程不受影响。</p><button className="mPrimary" onClick={async()=>{try{await api('/life/'+detail.id,'DELETE');await query();P(picked.filter(x=>x.id!==detail.id));if(detail.kind==='answer')clear()}catch(e){E(e.message)}close()}}>确认删除</button></Panel>}
 {['note','copy'].includes(panel)&&<Panel title={panel==='copy'?'长按复制':'本机笔记'} close={close}>
 <textarea rows={6} maxLength={2200} value={note} readOnly={panel==='copy'} onChange={e=>N(e.target.value)} placeholder="输入要记下的内容"/>
 {panel==='note'&&<><small>笔记保存在当前账号，直到手动删除。</small><button className="mPrimary" disabled={!note.trim()} onClick={saveNote}>存入记忆库</button></>}
 </Panel>}
 {panel==='events'&&<Panel title="核对日程" close={close}><Events initial={detail} save={add}/></Panel>}
 </div>
}
