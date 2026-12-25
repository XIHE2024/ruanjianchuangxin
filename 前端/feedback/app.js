const $=id=>document.getElementById(id)
if(location.hash){sessionStorage.setItem('access',location.hash.slice(1));history.replaceState(null,'','/')}
let all=[],grouped=[],chosen='',people=false,receiver,addresses=[],timer,dirty=false,stopped=false,sequence=0
const esc=t=>String(t??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;').replaceAll("'","&#39;")
const date=t=>new Date(t).toLocaleString('zh-CN',{hour12:false})
const label=r=>r.name||'用户 '+r.handle.slice(0,8)
const badge=r=>'<span class="tag t'+['待处理','跟进中','已解决'].indexOf(r.status)+'">'+esc(r.status)+'</span>'
const blank=(i,title,tip)=>'<div class="blank"><span>'+i+'</span><b>'+title+'</b>'+tip+'</div>'
function notify(s){$('notice').hidden=false;$('notice').textContent=s;clearTimeout(timer);timer=setTimeout(()=>$('notice').hidden=true,3900)}
async function call(path,obj={}){
 const response=await fetch('/'+path,{method:'POST',headers:{Authorization:'Bearer '+sessionStorage.getItem('access')},body:obj instanceof File?obj:JSON.stringify(obj)})
 if(response.status===403)throw Error('请双击工作区「打开忆瞳反馈台」重新进入。')
 if(!response.ok)throw Error(path==='import'?'导入失败，请确认这是忆瞳生成的完整反馈包。':'操作未完成，请刷新后重试。')
 return response.json()
}
function showStats(){
 const reports=all.filter(t=>t.category!=='用户登记')
 const open=reports.filter(t=>t.status==='待处理').length,done=reports.filter(t=>t.status==='已解决').length
 $('stats').innerHTML=[['参与用户',grouped.length,'♧'],['待处理反馈',open,'◷'],['跟进中',reports.length-open-done,'↗'],['已解决',done,'✓']].map(([k,n,i])=>'<div>'+k+'<b>'+n+'</b><i>'+i+'</i></div>').join('')
 $('feedback').textContent='反馈收件箱 '+reports.length
 $('people').textContent='用户列表 '+grouped.length
}
function filter(){
 const q=$('query').value.trim().toLowerCase()
 const matches=r=>[r.id,r.name,r.handle,r.note,r.contact,r.version,r.device,r.memo].join(' ').toLowerCase().includes(q)
 return people?grouped.filter(g=>g.records.some(matches)):all.filter(r=>r.category!=='用户登记'&&matches(r)&&(!$('cat').value||r.category===$('cat').value)&&(!$('state').value||r.status===$('state').value))
}
function render(keep=false){
 $('feedback').setAttribute('aria-pressed',!people)
 $('people').setAttribute('aria-pressed',people)
 $('cat').hidden=$('state').hidden=people
 const items=filter()
 if(!items.some(i=>i.id===chosen)){chosen=items[0]?.id||'';keep=false}
 $('list').innerHTML=items.map(r=>'<button class="item '+(r.id===chosen?'active':'')+'" data-id="'+r.id+'"><div class="user"><b>'+esc(people?label(r):r.category)+'</b>'+
 (people?'<small>'+r.reports+' 条反馈</small>':badge(r))+'</div><p>'+esc(people?(r.contact||'未提供联系方式'):r.note)+'</p><small>'+
 (people?'编号 '+r.handle.slice(0,8):esc(label(r))+(r.count?' · '+r.count+' 张截图':''))+' · '+date(r.time)+'</small></button>').join('')||
 (all.length?blank('⌕','没有匹配的记录','试试清空筛选条件，或切换到用户列表。'):blank('✉','等待第一份反馈','点击「开启同网接收」生成连接码，或从电脑导入用户发来的 .ytfb 文件。'))
 if(!keep)detail(items.find(i=>i.id===chosen))
}
function detail(r){
 dirty=false
 const el=$('detail')
 el.scrollTop=0
 if(!r){el.innerHTML=blank('◎','在手机上提交','打开忆瞳 V1.4.1 的「设置 → 意见反馈」，填写建议、选择截图，再确认要分享的内容。用户也可以单独登记。');return}
 const g=grouped.find(a=>a.handle===r.handle)
 el.innerHTML='<div class="user"><div class="avatar">'+esc(Array.from(label(r))[0])+'</div><div><b>'+esc(label(r))+'</b><small>用户编号 '+r.handle.slice(0,8)+' · 共 '+g.reports+' 条反馈</small></div></div>'+
 '<div class="details">联系方式　'+esc(r.contact||'未提供')+'<br>设备信息　'+esc(r.device||'未附上')+'<br>应用版本　V'+esc(r.version)+'<br>最近提交　'+date(r.time)+' · '+r.source+'</div>'
 if(people){
  el.innerHTML+='<h3>提交记录 · '+g.records.length+'</h3>'+g.records.map(a=>'<button class="item" data-record="'+a.id+'"><div class="user"><b>'+a.category+'</b>'+(a.category==='用户登记'?'查看登记':badge(a))+'</div><p>'+esc(a.note||a.name)+'</p><small>'+date(a.time)+' · '+a.id.slice(0,8)+'</small></button>').join('')
  return
 }
 viewReport(r)
}
function viewReport(r){
 const el=$('detail')
 el.innerHTML+='<h3>'+r.category+' · '+r.id.slice(0,8)+'</h3><p class="prose">'+esc(r.note)+'</p><div class="pictures" id="pics"></div><br><label>内部备注<textarea rows="3" maxlength="1000" id="memo" placeholder="排查结果、下一步安排…">'+esc(r.memo)+'</textarea></label><div class="actions">'+(r.category==='用户登记'?'':'<select id="stage" aria-label="处理进度"><option>待处理</option><option>跟进中</option><option>已解决</option></select>')+'<button class="primary" id="save">保存</button><button class="danger" id="remove">删除记录</button></div>'
 if($('stage')){$('stage').value=r.status;$('stage').onchange=()=>dirty=true}
 $('memo').oninput=()=>dirty=true
 const target=$('pics')
 if(r.count)call('photos',{id:r.id}).then(({photos})=>{
  target.innerHTML=photos.map((s,i)=>'<button><img alt="查看截图 '+(i+1)+'" src="data:image/jpeg;base64,'+s+'"></button>').join('')
  target.onclick=e=>{const image=e.target.closest('button')?.querySelector('img');if(image){$('large').src=image.src;$('zoom').showModal()}}
 }).catch(e=>notify(e.message))
 $('save').onclick=()=>action(async()=>{await call('save',{id:r.id,status:$('stage')?.value||r.status,memo:$('memo').value});dirty=false;notify('已保存')})
 $('remove').onclick=()=>{if(confirm('永久删除本条记录、附带的截图和备注？'))action(async()=>{await call('delete',{id:r.id});dirty=false;notify('已删除')})}
}
function leave(){
 if(dirty&&!confirm('放弃尚未保存的备注或状态？'))return false
 dirty=false
 return true
}
async function refresh(auto=false){
 const n=++sequence
 try{
  const r=await call('list')
  if(n!==sequence||stopped)return
  $('alarm').hidden=true
  receiver=r.receiver;addresses=r.addresses
  $('connect').textContent=receiver?'接收中 · 查看连接码':'开启同网接收'
  $('sync').textContent='本机已连接　·　'+new Date().toLocaleTimeString('zh-CN')+' 同步'
  const same=JSON.stringify(r.items)===JSON.stringify(all)
  all=r.items
  const map=new Map()
  for(const item of all){
   if(!map.has(item.handle))map.set(item.handle,{...item,id:item.handle,records:[],reports:0})
   const entry=map.get(item.handle)
   entry.records.push(item)
   if(item.category!=='用户登记')entry.reports++
   for(const k of ['name','contact','device'])if(!entry[k])entry[k]=item[k]
  }
  grouped=[...map.values()]
  showStats()
  if(!auto||!same)render(dirty)
 }catch(e){$('alarm').textContent=e.message;$('alarm').hidden=false;$('sync').textContent='本机连接不可用'}
}
async function action(fn){
 try{await fn();await refresh()}catch(e){notify(e.message)}
}
function switchTo(mode,id=''){
 if(!leave())return
 people=mode;chosen=id
 $('query').value=$('state').value=$('cat').value=''
 render()
}
$('feedback').onclick=()=>switchTo(false)
$('people').onclick=()=>switchTo(true)
$('list').onclick=e=>{const btn=e.target.closest('[data-id]');if(btn&&leave()){chosen=btn.dataset.id;render()}}
$('detail').onclick=e=>{
 const el=e.target.closest('[data-record]')
 if(!el||!leave())return
 const item=all.find(i=>i.id===el.dataset.record)
 if(item.category==='用户登记'){detail(item);viewReport(item)}
 else switchTo(false,item.id)
}
for(const id of ['query','cat','state'])$(id).oninput=()=>{if(leave()){chosen='';render()}}
$('refresh').onclick=()=>refresh()
$('import').onclick=()=>$('file').click()
$('file').onchange=async e=>{
 const files=Array.from(e.target.files);e.target.value=''
 let ok=0,again=0,fail=0
 for(const f of files){
  try{if(f.size>3800000)throw Error()
   const data=await call('import',f);if(data.added)ok++;else again++
  }catch{fail++}
 }
 await refresh();notify('新增 '+ok+' 条，重复 '+again+' 条，失败 '+fail+' 条')
}
function pair(){
 const area=$('pairBody')
 if(receiver){
  area.innerHTML='<p>让手机与电脑连接同一局域网，在「意见反馈 → 下一步 → 同网直传」中粘贴下方连接码。</p><code>'+esc(receiver.code)+'</code><p>有效至 '+date(receiver.until)+'。仅向本次测试者提供，局域网设备不能通过此端口查看记录。</p><div class="actions"><button id="copy" class="primary">复制连接码</button><button id="end">停止接收</button></div>'
  $('copy').onclick=async()=>{try{await navigator.clipboard.writeText(receiver.code);notify('连接码已复制')}catch{notify('请手动选中连接码复制')}}
  $('end').onclick=()=>action(async()=>{await call('close');$('pair').close()})
 }else{
  area.innerHTML='<p>选择与手机处于同一网络的网卡，仅在该地址开放 1 小时的反馈提交入口。不要选择代理或虚拟网卡。</p><select id="ip">'+addresses.map(a=>'<option value="'+a.ip+'">'+esc(a.name)+' · '+a.ip+'</option>').join('')+'</select><p>若校园网隔离了设备或防火墙阻止接收，请让用户保存加密包，再通过「导入反馈包」收取。</p><button id="enable" class="primary">生成限时连接码</button>'
  $('enable').disabled=!addresses.length
  $('enable').onclick=async()=>{try{$('enable').disabled=true;await call('open',{ip:$('ip').value});await refresh();pair()}catch(e){$('enable').disabled=false;notify(e.message)}}
 }
 if(!$('pair').open)$('pair').showModal()
}
$('connect').onclick=async()=>{await refresh();if($('alarm').hidden)pair()}
document.querySelectorAll('.close').forEach(el=>el.onclick=()=>el.parentNode.close())
$('zoom').onclose=()=>$('large').removeAttribute('src')
$('quit').onclick=async()=>{
 if(!leave()||!confirm('关闭电脑管理服务和同网接收？双击启动文件可重新打开。'))return
 try{await call('quit');stopped=true;sessionStorage.clear();location.replace('about:blank')}catch(e){notify(e.message)}
}
refresh()
setInterval(()=>{if(!document.hidden&&!stopped&&$('alarm').hidden)refresh(true)},10000)
