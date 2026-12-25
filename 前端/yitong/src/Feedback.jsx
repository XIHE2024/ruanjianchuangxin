import React,{useState,useEffect,useRef} from 'react'
import {ImagePlus,CheckCircle2,X,ShieldCheck,Download,Send,Paperclip} from 'lucide-react'
import './feedback.css'

async function compress(file){
 if(!/^image\/(png|jpe?g|webp)$/i.test(file.type)||file.size>16*1024*1024)throw Error('请选择 16 MB 以内的 PNG、JPEG 或 WebP 图片')
 const url=URL.createObjectURL(file),img=new Image()
 try{
  img.src=url
  await img.decode()
  const w=img.naturalWidth,h=img.naturalHeight
  if(!w||!h||w*h>32000000)throw Error('图片尺寸过大，请先裁剪')
  const canvas=document.createElement('canvas')
  for(const side of [1800,1350,1000]){
   const scale=Math.min(1,side/Math.max(w,h))
   canvas.width=Math.max(1,Math.round(w*scale));canvas.height=Math.max(1,Math.round(h*scale))
   const c=canvas.getContext('2d')
   c.fillStyle='white';c.fillRect(0,0,canvas.width,canvas.height)
   c.drawImage(img,0,0,canvas.width,canvas.height)
   const jpg=canvas.toDataURL('image/jpeg',.83).split(',')[1]
   if(jpg&&jpg.length<=1100000)return jpg
  }
  throw Error('截图过大，请先裁剪')
 }finally{URL.revokeObjectURL(url)}
}
export default function Feedback({api,user,busy,setBusy,back}){
 const [info,I]=useState(null),[category,C]=useState('功能异常'),[note,N]=useState(''),[contact,A]=useState('')
 const [named,U]=useState(false),[device,D]=useState(false),[images,P]=useState([]),[invite,V]=useState('')
 const [error,E]=useState(''),[phase,S]=useState('write'),[method,M]=useState('file'),[agree,G]=useState(false)
 const [id,ID]=useState(null),[preview,Z]=useState(''),file=useRef(),top=useRef()
 const register=category==='用户登记'
 useEffect(()=>{api('/feedback').then(I).catch(e=>E(e.message))},[])
 useEffect(()=>{top.current.closest('.prefBody').scrollTop=0},[phase])
 function step(n){E('');G(false);S(n)}
 async function select(list){
  if(images.length+list.length>3){E('最多选择 3 张截图');return}
  setBusy(true);E('')
  try{const added=[];for(const f of list)added.push(await compress(f));P([...images,...added])}
  catch(e){E(e.name==='EncodingError'?'读图失败，请换一张截图':e.message)}
  finally{setBusy(false)}
 }
 async function submit(){
  if(!agree||busy||!info)return
  setBusy(true);E('')
  try{
   const local=method==='file'
   const data=await api(local?'/feedback/export':'/feedback','POST',{id,consent:true,named:register||named,device,category,
    note:register?'':note.trim(),images:register?[]:images,contact:contact.trim(),invite:local?'':invite.trim()})
   if(local?!data.saved:!data.received)throw Error('未收到确认，请重试')
   step(local?'saved':'sent')
  }catch(e){E(e.message)}finally{setBusy(false)}
 }
 const shots=!register&&<div className="fbImages">{images.map((s,i)=><div key={i}>
  <button onClick={()=>Z(s)} aria-label={'预览截图 '+(i+1)}><img alt={'截图 '+(i+1)} src={'data:image/jpeg;base64,'+s}/></button>
  {phase==='write'&&<button disabled={busy} aria-label={'移除截图 '+(i+1)} onClick={()=>P(images.filter((_,j)=>i!==j))}><X size={14}/></button>}</div>)}
  {phase==='write'&&images.length<3&&<button disabled={busy} onClick={()=>file.current.click()}><ImagePlus size={22}/>添加截图</button>}
  <input type="file" hidden multiple accept="image/jpeg,image/png,image/webp" ref={file} onChange={e=>{const list=[...e.target.files];e.target.value='';select(list)}}/>
 </div>
 return <div ref={top} className="fb">
 {phase==='write'?<>
  <section className="prefCard">
   <h3>想和我们说什么？</h3>
   <div className="fbPills">{['功能异常','功能建议','体验反馈','其他','用户登记'].map(k=><button key={k} disabled={busy} aria-pressed={k===category} onClick={()=>{C(k);E('')}}>{k}</button>)}</div>
   {register?<p>自愿登记本机用户名和版本，方便团队了解测试用户。不会提交本页的反馈文字和截图。</p>:<>
    <textarea aria-label="反馈内容" rows={5} maxLength={1500} placeholder={category==='功能异常'?'当时做了什么？期待看到什么，实际发生了什么？':'说说你的想法，或希望忆瞳改进的地方…'} value={note} onChange={e=>N(e.target.value)}/>
    <small className="fbCount">{note.length} / 1500</small>
    <h4><Paperclip size={16}/>截图 · 选填 {images.length}/3</h4>{shots}
    <small>点图预览。请先遮挡姓名、聊天内容、验证码等隐私信息。</small>
   </>}
  </section>
  <section className="prefCard">
   <h3>补充信息</h3>
   <input aria-label="联系方式" placeholder="邮箱或其他联系方式（选填）" value={contact} maxLength={100} onChange={e=>A(e.target.value)}/>
   <label><input type="checkbox" disabled={register} checked={register||named} onChange={e=>U(e.target.checked)}/>附上用户名 · {user}</label>
   <label><input type="checkbox" checked={device} onChange={e=>D(e.target.checked)}/>附上设备信息 · {info?.device}</label>
   <small>每个本机账号使用独立的随机编号，团队可关联同一编号的历次提交。不会自动收集微信、待办或密码。</small>
  </section>
  {error&&<p role="alert">{error}</p>}
  <button className="upMain" disabled={!info||busy||(!register&&!note.trim())} onClick={()=>{ID(crypto.randomUUID());step('review')}}>{busy?'正在准备图片…':'下一步 · 核对内容'}</button>
 </>:phase==='review'?<>
  <section className="prefCard">
   <h3>{category}<button className="fbEdit" disabled={busy} onClick={()=>step('write')}>返回修改</button></h3>
   {!register&&<p className="fbNote">{note}</p>}{shots}
   <small>用户编号 {info.handle.slice(0,8)} · 忆瞳 V{info.version}</small>
   <p>{register||named?user:'未附用户名'}{contact.trim()&&' · '+contact.trim()}{device&&' · '+info.device}</p>
  </section>
  <section className="prefCard">
   <h3>交给忆瞳团队</h3>
   <div className="fbPills">{[['file','导出加密包'],['lan','同网直传']].map(([k,v])=><button key={k} disabled={busy} aria-pressed={method===k} onClick={()=>{M(k);E('');G(false)}}>{v}</button>)}</div>
   {method==='file'?<p>适合异地反馈。请保存 .ytfb 文件，再通过你信任的渠道发给忆瞳团队。仅保存不会送达。</p>:<>
   <p>连接接收电脑所在的 Wi-Fi，粘贴管理员提供的限时连接码。</p>
   <input aria-label="连接码" autoComplete="off" placeholder="电脑地址#8位数字" maxLength={32} disabled={busy} value={invite} onChange={e=>V(e.target.value)}/></>}
   <label><input type="checkbox" disabled={busy} checked={agree} onChange={e=>G(e.target.checked)}/>我同意将以上内容提供给忆瞳团队，用于产品改进和问题跟进。</label>
   <small><ShieldCheck size={14}/> 内容加密后传递，接收后由团队在本机管理。需要删除时请提供下方提交编号。</small>
   <small>提交编号 {id.slice(0,8)}</small>
  </section>
  {error&&<p role="alert">{error}</p>}
  <button className="upMain" disabled={!agree||busy||(method==='lan'&&!invite.trim())} onClick={submit}>{busy?'处理中…':method==='file'?<><Download size={17}/>保存加密包</>:<><Send size={17}/>确认发送</>}</button>
 </>:<section className="prefCard prefSuccess">
  <CheckCircle2 size={42}/><h3>{phase==='saved'?'已保存，尚未送达':'接收电脑已确认收到'}</h3>
  <p>{phase==='saved'?'请把刚保存的 .ytfb 文件发给忆瞳团队，管理员导入后即可查看。':'感谢你的参与。'}提交编号 {id.slice(0,8)}</p>
  <button className="upMain" onClick={back}>返回设置</button></section>}
 {preview&&<button className="fbPreview" aria-label="关闭预览" onClick={()=>Z('')}><img alt="截图预览" src={'data:image/jpeg;base64,'+preview}/><X/></button>}
 </div>
}
