import React,{useEffect,useState,useRef} from 'react'
import {MessagesSquare,ChevronRight,CheckCheck,ShieldCheck,Monitor,Smartphone,X,LoaderCircle,Clock3} from 'lucide-react'
import './wechat.css'

const android=window.YitongWechat
const standalone=!!window.YitongPhone
const empty={channels:[],items:[],queued:0,status:'',error:''}
export function useWechat(api,entry){
 const [state,setState]=useState(empty),[working,wait]=useState(''),[problem,error]=useState('')
 const [offline,lost]=useState(false),version=useRef(0)
 async function update(){
  const index=++version.current
  try{
   const data=await api('/wechat')
   if(index===version.current){setState(data);lost(false)}
  }catch{if(index===version.current)lost(true)}
 }
 useEffect(()=>{
  update()
  const visible=()=>{if(!document.hidden)update()}
  const id=setInterval(visible,4000)
  document.addEventListener('visibilitychange',visible)
  return ()=>{version.current++;clearInterval(id);document.removeEventListener('visibilitychange',visible)}
 },[entry?.mode,entry?.page])
 const {channels,queued,status}=state
 const items=state.items.filter(x=>!x.state)
 const history=state.items.filter(x=>x.state)
 const count=items.length, enabled=channels.length>0
 const win=channels.includes('windows'),mobile=channels.includes('android')
 const granted=android?.permission(), linked=android?.linked()
 const issue=offline?'忆瞳服务未连接':state.error||(mobile&&android&&(!granted||!linked)?'请恢复 Android 通知权限或重新绑定':'')
 const summary=issue||(queued?status+' · '+queued+' 条处理中':count?'点击核对，确认后加入每日待办':enabled?status||'正在等待新的微信通知':'自动提取消息中的待办，确认后再加入日历')
 async function act(label,fn){
  if(working)return
  wait(label);error('')
  try{await fn();await update()}catch(e){error(e.message)}finally{wait('')}
 }
 function toggle(kind,on){
  if(!on&&kind==='android'&&!granted){android.requestAccess();return}
  act(!on&&kind==='windows'?'请在 Windows 弹窗中确认账号':'正在更新',async()=>{
   const r=await api('/wechat/'+kind+(on?'/disable':'/enable'),'POST',{})
   if(kind==='android'&&android){if(on)android.unlink();else android.link(r.key)}
  })
 }
 const busy=!!working
 const access=offline?'未连接':issue?'需要处理':enabled?'接收中':android&&!granted?'未授权':android?'待绑定':'未开启'
 return {access,count,items,history,enabled,win,mobile,granted,linked,issue,summary,status,queued,working,problem,error,busy,toggle,act,update,offline}
}

export function WechatAccess({wx,settings=false}){
 const {win,mobile,granted,linked,busy,toggle,working,problem,issue}=wx
 return <>
 <div className="wxSettings">
 {!standalone&&<><div className="between"><span className="row"><Monitor size={17}/>Windows 通知</span>
 <button disabled={busy} onClick={()=>toggle('windows',win)}>{win?'关闭接收':'开启接收'}</button></div>
 <p>仅识别通知中心的微信正文，支持带微信来源标识的「手机连接」通知。{win?'':'请在电脑弹窗中确认绑定。'}</p></>}
 {(android||mobile)&&<><div className="between"><span className="row"><Smartphone size={17}/>Android 通知</span>
 <button disabled={busy} onClick={()=>toggle('android',mobile)}>{mobile?'关闭接收':granted?'绑定本机':'前往授权'}</button></div>
 <p>{standalone?(mobile&&granted?'已开启。保持微信通知显示消息详情，待办建议会出现在微信收件箱。':'系统的通知使用权覆盖全部应用，忆瞳只处理微信通知。请在系统中允许当前忆瞳应用，返回后点「绑定本机」。'):android?'仅接收这台 Android 设备上的微信通知。系统授权后，返回此处点「绑定本机」。':'已绑定 Android 设备，可在这里关闭接收。'}</p>
 {mobile&&android&&(!granted||!linked)&&<button className="wxRestore" disabled={busy} onClick={()=>toggle('android',false)}>{granted?'重新绑定':'恢复通知访问'}</button>}</>}
 {settings&&android&&granted&&<button className="wxRestore" disabled={busy} onClick={()=>android.requestAccess()}>管理系统通知使用权</button>}
 <div className="hint"><ShieldCheck size={16}/>仅分析新通知，退出登录仍接收。候选内容在本机保留 7 天。关闭接收会取消尚未处理的消息。</div>
 </div>
 {standalone&&<details><summary>手机配置与隐私</summary><p className="hint">在微信里打开新消息通知和通知详情。若系统限制侧载应用的通知使用权，请先核实安装来源。仅通知中可见的文字可被分析。未安装模型时可用本机规则整理。账号与待办保存在手机里，卸载会清除数据。模型和规则都可能误判，请核对后再保存。</p></details>}

 {settings&&working&&<p className="working" role="status">{working}</p>}
 {settings&&(problem||issue)&&<p role="alert">{problem||issue}</p>}
 </>
}

export default function Wechat({api,open,entry,convert,wx}){
 const {count,items,enabled,issue,summary,status,queued,working,problem,error,busy,act,update}=wx
 return <>
 <button className="wxEntry frost" onClick={()=>{error('');open({mode:'wechat'})}}>
 <span className="wxIcon"><MessagesSquare size={22}/></span>
 <span className="wxBody"><strong>微信收件箱</strong><small aria-live="polite">{summary}</small></span>
 <span className={'wxCount '+(count?'has':'')}>{count?count+' 待确认':enabled?'管理':'去开启'}</span><ChevronRight size={17}/></button>
 {entry?.mode==='wechat'&&<div className="veil"><section className="sheet frost wxSheet" role="dialog" aria-modal="true" aria-label="微信收件箱">
 <div className="sheetTop"><h2>微信收件箱</h2><button aria-label="关闭" disabled={busy} onClick={()=>open(null)}><X/></button></div>
 <div className="sheetScroll">
 <WechatAccess wx={wx}/>
 {working&&<div className="working"><LoaderCircle size={15} className="spin"/>{working}</div>}
 {(problem||issue)&&<p role="alert">{problem||issue}</p>}
 <div className="between"><h3>待确认 · {count}</h3><button onClick={update}>刷新</button></div>
 {enabled&&<p className="hint" role="status">{queued?summary:status||'接收已开启，等待新通知'}</p>}
 {!count&&<div className="wxEmpty"><CheckCheck size={30}/><strong>暂时没有待确认事项</strong><p>只有带正文的系统通知才能被整理。若一直没有收到，请检查微信的新消息提醒与通知预览。</p></div>}
 {items.map(item=>{
  const task=convert(item)
  return <article className="wxCard" key={item.id}>
   <small>{item.source==='windows'?'Windows':'Android'} · {item.received.slice(5,16).replace('T',' ')} 收到</small>
   <h3>{task.title}</h3><p className="hint"><Clock3 size={14}/>{task.day} {task.clock||'待核对时间'} {task.place}</p>
   {task.evidence&&<p className="quote">“{task.evidence}”</p>}
   {task.attention&&<p className="attention">{task.attention}</p>}
   <div className="between"><button disabled={busy} onClick={()=>act('正在忽略',()=>api('/wechat/items/'+item.id,'DELETE'))}>忽略</button>
   <button disabled={busy} onClick={()=>open({mode:'suggestion',task,item})}>核对并同步 →</button></div>
  </article>
 })}
 </div></section></div>}
 </>
}

