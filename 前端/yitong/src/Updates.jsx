import React,{useState,useEffect,useRef} from 'react'
import {ShieldCheck,Smartphone,BrainCircuit,X,RefreshCw,Download,ChevronRight} from 'lucide-react'
import './updates.css'

const size=n=>(n/1e6).toFixed(1)+' MB'
const stamp=ms=>new Date(ms).toLocaleString('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit',hour12:false})
export function useUpdates(api,entry,open){
 const [data,setData]=useState(null),[error,setError]=useState(''),[offer,setOffer]=useState(false)
 const panel=entry?.mode==='settings'
 const latest=useRef(0),shown=useRef('')
 async function request(op='status',body){
  const n=++latest.current
  try{
   const r=await api('/updates/'+op,body?'POST':'GET',body)
   if(n===latest.current){setData(r);setError('')}
  }catch(e){setError(e.message)}
 }
 useEffect(()=>{
  if(!window.YitongPhone)return
  request()
  const poll=()=>{if(!document.hidden)request()}
  const id=setInterval(poll,data?.busy?900:panel?2200:10000)
  document.addEventListener('visibilitychange',poll)
  return()=>{clearInterval(id);document.removeEventListener('visibilitychange',poll)}
 },[panel,data?.busy])
 useEffect(()=>{
  if(entry||!data||data.preview||data.busy)return
  const key=data.appNew?'app'+data.app.code:!data.modelVersion?'firstModel':data.modelNew?'model'+data.model.code:''
  if(key&&shown.current!==key){shown.current=key;setOffer(true)}
 },[entry,data])
 const show=()=>{setOffer(false);open({mode:'settings',page:'versions'})}
 const close=()=>{setOffer(false);open(null)}
 const change=part=>request('options',{auto:data.auto,wifi:data.wifi,...part})
 const title=data?.appNew?'发现忆瞳 v'+data.app.version:!data?.modelVersion?'准备手机模型':'有新版 Qwen 模型'
 const options=[
  ['auto','自动检查更新','打开或返回应用时检查，每 12 小时最多一次'],
  ['wifi','仅 Wi-Fi 自动下载','自动检查发现新版时，在非计费 Wi-Fi 下下载应用。安装需确认，模型始终手动下载。']
 ]
 const prompt=offer&&!entry&&data&&<div className="veil"><section className="sheet frost upPane" role="dialog" aria-modal="true" aria-label={title}>
 <div className="sheetTop"><h2>{title}</h2><button onClick={close} aria-label="关闭"><X/></button></div>
 <div className="sheetScroll"><p>{data.appNew?data.app.notes:!data.modelVersion?'下载约 397 MB 的 Qwen 模型后，手机即可离线分析消息。暂不下载时，可使用本地规则整理。':data.model.notes}</p></div>
 <div className="sheetFoot"><button className="upMain" onClick={show}>查看版本与下载</button><button onClick={close}>稍后提醒</button></div>
 </section></div>
 return {prompt,data,error,request,change,options}
}

export default function Versions({updates}){
 const {data,error,request,change,options}=updates
 return <div className="upPane versionContent">
 {!data&&!error&&<p role="status">正在读取版本…</p>}
 {error&&<p role="alert">{error}</p>}
 {data&&<>
 <div className="upPanel">
 {['app','model'].map(kind=>{
  const app=kind==='app',next=data[kind],available=data[kind+'New'],install=app&&data.ready
  return <div className="upItem" key={kind}>
   <div className="between"><strong>{app?<Smartphone/>:<BrainCircuit/>}{app?'忆瞳安卓版':'Qwen3 · 0.6B'}</strong><small>{app?'v'+data.version+' ('+data.code+')':data.modelVersion?'v'+data.modelVersion:'未下载'}</small></div>
   {available&&!data.preview&&<><p>v{next.version} · {size(next.size)}　{next.notes}</p>
   <button className="upLink" disabled={data.busy} onClick={()=>install?window.YitongPhone.installUpdate():request('download',{kind})}>
     {install?<ShieldCheck/>:<Download/>}{install?'已验证 · 确认安装':app?'下载应用更新':data.modelVersion?'更新模型':'下载手机模型'}<ChevronRight/></button></>}
   {!app&&!data.modelVersion&&!available&&!data.preview&&<p>请先检查更新，获取模型下载信息。</p>}
  </div>
 })}
 </div>
 {data.preview?<p className="hint"><ShieldCheck size={18}/>本地预览版使用独立数据，不连接更新服务。正式版的应用和模型不受影响。</p>:<>
 {data.message&&<p className="upStatus" role="status">{data.message}{data.busy&&data.percent>=0?' · '+data.percent+'%':''}</p>}
 {data.busy&&data.percent>=0&&<progress value={data.percent} max="100"/>}
 <button disabled={data.busy} className="upMain" onClick={()=>request('check',{})}><RefreshCw className={data.busy?'spin':''} size={17}/>{data.busy?'正在处理':'立即检查更新'}</button>
 <div className="upTimes">
 <span>{data.last?'上次检查成功　'+stamp(data.last):'尚未成功检查版本'}</span>
 {data.auto&&<span>{data.nextCheck>Date.now()?stamp(data.nextCheck)+' 后打开或返回应用时自动检查':'下次打开或返回应用时自动检查'}</span>}
 </div>
 <div className="upPanel">
 {options.map(([key,name,desc])=><div className="upItem" key={key}><label className="between">{name}<input aria-label={name} type="checkbox" role="switch" checked={data[key]} disabled={key==='wifi'&&!data.auto} onChange={e=>change({[key]:e.target.checked})}/></label><p>{desc}</p></div>)}
 </div>
 </>}
 <details><summary>版本记录</summary><div className="upHistory">{data.history.map(item=><p key={item.tag}><b>{item.kind==='app'?'忆瞳':'Qwen'} v{item.version}</b><br/>{item.notes}</p>)}
 {!data.history.some(x=>x.kind==='app'&&x.code===14)&&<p><b>忆瞳 v1.3.0</b><br/>新增今天、收件箱、日程和统一添加入口。微信和图片建议可查看来源，确认后加入待办或改期。</p>}
 {!data.history.some(x=>x.kind==='app'&&x.code===13)&&<p><b>忆瞳 v1.2.0</b><br/>首页右上角统一为设置入口。可修改本机账号密码、查看待办统计和管理微信授权、模型与版本。</p>}
 {!data.history.some(x=>x.kind==='app'&&x.code===12)&&<p><b>忆瞳 v1.1.1</b><br/>显示上次成功检查和下次自动检查时间。</p>}
 {!data.history.some(x=>x.kind==='app'&&x.code===11)&&<p><b>忆瞳 v1.1.0</b><br/>应用和模型可分开更新，增加签名验证和版本管理。</p>}
 <p><b>忆瞳 v1.0.0</b><br/>本机账号、微信收件箱、图片识字和每日待办。</p></div></details>
 {!data.preview&&<div className="hint"><ShieldCheck size={17}/>微信正文、照片和推理结果仅在手机处理。联网仅访问 GitHub 检查版本与下载更新。覆盖安装保留数据，卸载会清除数据。</div>}
 </>}

 </div>
}
