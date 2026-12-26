import Feedback from './Feedback'
import React,{useLayoutEffect,useRef,useState} from 'react'
import {MessageSquarePlus,ArrowLeft,ChevronRight,KeyRound,LogOut,MessagesSquare,BrainCircuit,ShieldCheck,
  Smartphone,Database,CheckCircle2,Eye,EyeOff,LockKeyhole,Monitor} from 'lucide-react'
import Versions from './Updates'
import {WechatAccess} from './Wechat'
import './settings.css'

const phone=!!window.YitongPhone
const titles={home:'设置',feedback:'意见反馈',password:'修改密码',data:'本机数据',wechat:'微信授权',model:'本机模型',versions:'版本与更新',logout:'退出登录'}

function SettingRow({icon:Icon,title,value,color,onClick}){
 return <button className="prefRow" onClick={onClick}>
  <span className={'prefIcon '+color}><Icon size={20}/></span>
  <strong>{title}</strong><small>{value}</small><ChevronRight className="prefArrow" size={17}/>
 </button>
}

function Overview({user,tasks,remembered,wx,updates,status,go}){
 const complete=tasks.filter(t=>t.done).length
 const info=updates.data
 const model=phone?(status?.model?'离线可用':status?.label||'读取中…'):(status?.model?'已连接':'未连接')
 return <>
  <button className="prefAccount prefCard" onClick={()=>go('password')}>
   <span className="prefAvatar" aria-hidden="true">{Array.from(user)[0]?.toUpperCase()}</span>
   <span className="prefName"><strong>{user}</strong><small><KeyRound size={14}/>修改密码</small></span>
   <ChevronRight className="prefArrow" size={18}/>
  </button>
  <button className="prefData prefCard" onClick={()=>go('data')}>
   <span className="prefDataTitle"><Database size={17}/>本机数据<ChevronRight className="prefArrow" size={17}/></span>
   <span className="prefStats">
    {[[tasks.length-complete,'未完成'],[complete,'已完成'],[wx.offline?'—':wx.count,'收件箱待确认']].map(([n,label])=>
      <span key={label}><b>{n}</b><small>{label}</small></span>)}
   </span>
  </button>
  <div className="prefCard prefRows">
   <SettingRow icon={MessagesSquare} color="mint" title="微信授权" value={wx.access} onClick={()=>go('wechat')}/>
   <SettingRow icon={BrainCircuit} color="violet" title="本机模型" value={model} onClick={()=>go('model')}/>
   {phone&&<SettingRow icon={Smartphone} color="blue" title="版本与更新" value={info?(info.appNew?'有新版本':'V'+info.version):updates.error?'读取失败':'读取中…'} onClick={()=>go('versions')}/>}
   {phone&&<SettingRow icon={MessageSquarePlus} color="mint" title="意见反馈" value="截图与建议" onClick={()=>go('feedback')}/>}
  </div>
  {phone&&remembered===false&&<p role="alert">本机未能保存登录状态，下次打开可能需要重新登录。</p>}
  <button className="prefExit prefCard" onClick={()=>go('logout')}><LogOut size={17}/>退出登录</button>
  <small className="prefFoot">{phone
   ? (info?.version ? '当前版本 V'+info.version+(remembered?' · 已保持登录':'') : updates.error ? '版本读取失败' : '正在读取版本…')
   : <><ShieldCheck size={15}/>账号与待办仅保存在本机</>}</small>
 </>
}

function LocalData({tasks,wx}){
 const sources=new Map()
 for(const task of tasks){
  const label=task.source||'其他'
  sources.set(label,(sources.get(label)||0)+1)
 }
 return <>
  <section className="prefCard prefInfo">
   <h3>待办来源<span>{tasks.length} 条</span></h3>
   {tasks.length===0?<p>还没有待办。添加后可以在这里查看各来源的数量。</p>:
    [...sources.entries()].sort((a,b)=>b[1]-a[1]).map(([name,count])=>
     <div className="prefSource" key={name}><span>{name}</span><progress value={count} max={tasks.length}/><span>{count} 条</span></div>)}
  </section>
  <section className="prefCard prefInfo">
   <h3>收件箱待确认<span>{wx.offline?'暂不可用':wx.count+' 条'}</span></h3>
   <p>只有确认过的建议才会加入待办。来源记录（含通知节选、图片缩略图和可用的拍摄信息）在本机保留 7 天。已确认的待办不会随记录到期删除。{phone&&'助理对话和主动开启的微信记忆保留 7 天，手动保存的笔记保留至删除。可在助理的最近对话或记忆库中管理。'}</p>
  </section>
  <p className="hint"><ShieldCheck size={17}/>这里仅统计当前账号的数据。{phone?'卸载应用或清除应用数据会删除本机账号和待办。':'退出登录后数据仍保留在这台电脑上。'}</p>
 </>
}

function ChangePassword({api,user,busy,setBusy,back}){
 const [values,setValues]=useState({current:'',next:'',confirm:''})
 const [visible,setVisible]=useState({}),[error,warn]=useState(''),[saved,finish]=useState(false)
 async function save(e){
  e.preventDefault()
  if(busy)return
  const {current,next,confirm}=values
  if(next.length<8||!next.trim())return warn('新密码至少 8 位，不能全为空格')
  if(current===next)return warn('新密码不能与原密码相同')
  if(next!==confirm)return warn('两次输入的新密码不一致')
  warn('');setBusy(true)
  try{
   await api('/account/password','POST',{current,next})
   setValues({current:'',next:'',confirm:''});finish(true)
  }catch(e){warn(e.message)}finally{setBusy(false)}
 }
 if(saved)return <section className="prefCard prefInfo prefSuccess" role="status">
  <CheckCircle2 size={40}/><h3>密码已修改</h3><p>下次登录请使用新密码。</p>
  <button className="upMain" onClick={back}>返回设置</button>
 </section>
 return <form className="prefPassword" onSubmit={save}>
  <div className="prefCard prefInfo">
   <h3><LockKeyhole size={19}/>本机账号<span>{user}</span></h3>
   {[['current','原密码','输入当前密码'],['next','新密码','8–128 位，不能与原密码相同'],['confirm','确认新密码','再次输入新密码']].map(([key,label,hint])=>
    <div className="prefField" key={key}>
     <label htmlFor={'pref-'+key}>{label}</label>
     <div><input required disabled={busy} id={'pref-'+key} type={visible[key]?'text':'password'} maxLength={128}
      autoComplete={key==='current'?'current-password':'new-password'} placeholder={hint} value={values[key]}
      onChange={e=>{setValues({...values,[key]:e.target.value});warn('')}}/>
     <button type="button" aria-label={(visible[key]?'隐藏':'显示')+label} onClick={()=>setVisible({...visible,[key]:!visible[key]})}>
      {visible[key]?<EyeOff size={18}/>:<Eye size={18}/>}</button></div>
    </div>)}
  </div>
  {error&&<p role="alert">{error}</p>}
  <button className="upMain" disabled={busy}>{busy?'正在保存…':'保存新密码'}</button>
  <p className="hint"><ShieldCheck size={17}/>只修改当前忆瞳账号的密码，不影响微信账号和已有待办。</p>
 </form>
}

export default function Settings(props){
 const {entry,open,wx,updates,user,api,status,logout}=props
 const page=entry.page||'home'
 const modal=useRef(null),heading=useRef(null)
 const [busy,setBusy]=useState(false),[logoutError,warn]=useState('')
 async function signOut(){
  if(busy)return
  setBusy(true);warn('')
  try{await logout()}catch{warn('未能退出，请检查手机剩余空间后重试。');setBusy(false)}
 }
 const go=page=>{if(page==='wechat')wx.error('');open({mode:'settings',page})}
 function back(){
  if(!busy&&!wx.working){
   if(page==='home')open(null)
   else go('home')
  }
  return true
 }
 useLayoutEffect(()=>{
  const el=modal.current
  el.showModal()
  return ()=>el.close()
 },[])
 useLayoutEffect(()=>{heading.current.focus({preventScroll:true})},[page])
 useLayoutEffect(()=>{
  window.ytSettingsBack=back
  return ()=>{delete window.ytSettingsBack}
 })
 return <dialog className="prefDialog" ref={modal} aria-labelledby="prefTitle" onCancel={e=>{e.preventDefault();back()}}>
  <div className="prefBar"><button aria-label={page==='home'?'返回首页':'返回设置'} disabled={busy||!!wx.working} onClick={back}><ArrowLeft size={21}/></button>
   <h2 id="prefTitle" ref={heading} tabIndex={-1}>{titles[page]}</h2>
  </div>
  <div className="prefBody" key={page}>
   {page==='home'&&<Overview {...props} go={go}/>}
   {page==='feedback'&&phone&&<Feedback {...{api,user,busy,setBusy,back}}/>}
   {page==='password'&&<ChangePassword {...{api,user,busy,setBusy,back}}/>}
   {page==='data'&&<LocalData {...props}/>}
   {page==='wechat'&&<WechatAccess wx={wx} settings/>}
   {page==='versions'&&<Versions updates={updates}/>}
   {page==='model'&&<>
    <section className="prefCard prefInfo">
     <h3>{phone?<BrainCircuit size={20}/>:<Monitor size={20}/>}{phone?'Qwen3 · 0.6B':'Qwen 本机服务'}</h3>
     <p>{phone?status?.label||'正在读取模型状态…':status?.model?'本机模型已连接':'请先启动电脑上的模型服务。'}</p>
     {phone&&<p>{status?.model?'模型在手机本地分析文本，提取待办建议。':'当前使用本机规则提取待办，可继续手动添加。'}请在加入日历前核对时间和事项。</p>}
    </section>
    {phone&&<button className="upMain" onClick={()=>go('versions')}>{updates.data?.preview?'查看版本信息':'管理模型与版本'}</button>}
   </>}
   {page==='logout'&&<>
    <section className="prefCard prefInfo"><h3>退出当前账号？</h3>
     <p>{phone?'退出后将取消本机自动登录。':''}本机数据会保留，下次使用需要重新登录。{wx.enabled?'微信接收仍会继续，可先在「微信授权」中关闭。':''}</p></section>
    {logoutError&&<p role="alert">{logoutError}</p>}
    <button className="upMain" disabled={busy} onClick={signOut}>{busy?'正在退出…':'确认退出'}</button>
    <button className="prefCancel" onClick={back}>取消</button>
   </>}
  </div>
 </dialog>
}
