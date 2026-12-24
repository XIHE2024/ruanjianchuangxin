import {readJpeg} from './exif'
// Decode locally. Only scaled JPEG frames go to the loopback OCR service.
function wait(el,ok){
 return new Promise((resolve,reject)=>{
  let t=setTimeout(fail,16000)
  function clean(){clearTimeout(t);el.removeEventListener(ok,done);el.removeEventListener('error',fail)}
  function fail(){clean();reject(Error('无法解码文件，请换用 JPG、PNG 或 MP4'))}
  function done(){clean();resolve()}
  el.addEventListener(ok,done);el.addEventListener('error',fail)
 })
}
async function jpeg(node,w,h,thumb=false){
 const scale=Math.min(1,(thumb?400:1600)/Math.max(w,h))
 const canvas=document.createElement('canvas')
 canvas.width=Math.round(w*scale);canvas.height=Math.round(h*scale)
 const c=canvas.getContext('2d')
 c.fillStyle='white';c.fillRect(0,0,canvas.width,canvas.height);c.drawImage(node,0,0,canvas.width,canvas.height)
 if(thumb){
  const data=canvas.toDataURL('image/jpeg',.56)
  canvas.width=1
  return data.length<=90000?data:''
 }
 const blob=await new Promise(resolve=>canvas.toBlob(resolve,'image/jpeg',.91))
 canvas.width=1
 if(!blob)throw Error('画面解码失败')
 return blob
}
export async function readFiles(files,api,status,origin=null){
 const text=new Set(),tags=new Set(),kinds=new Set()
 if(files.length>6)throw Error('一次最多选择 6 个文件')
 for(const [i,f] of files.entries()){
  if(f.type==='text/plain'||/\.txt$/i.test(f.name)){
   if(f.size>48000)throw Error('文本较长，请分段导入')
   kinds.add('文本');text.add(await f.text());continue
  }
  if(f.size>250*1024*1024)throw Error('单个文件不能超过 250 MB')
  const clip=f.type.startsWith('video/')||/\.(mp4|mov|webm)$/i.test(f.name)
  kinds.add(clip?'视频':'照片')
  if(origin){
   origin.kind=clip?'视频':'图片'
   if(!clip)try{ Object.assign(origin,readJpeg(await f.slice(0,4194304).arrayBuffer())) }catch{}
  }
  const node=clip?document.createElement('video'):new Image()
  const url=URL.createObjectURL(f)
  try{
   if(clip){node.muted=true;node.playsInline=true;node.preload='auto'}
   const loaded=wait(node,clip?'loadeddata':'load')
   node.src=url;await loaded
   if(clip&&(!Number.isFinite(node.duration)||!node.duration))throw Error('视频时长无法读取')
   const total=clip?Math.min(6,Math.max(1,Math.ceil(node.duration/3))):1
   for(let j=0;j<total;j++){
    status('读取文件 '+(i+1)+' / '+files.length+(clip?' · 画面 '+(j+1)+' / '+total:''))
    if(clip){
     const seek=wait(node,'seeked')
     node.currentTime=node.duration*(j+.5)/total
     await seek
    }
    const blob=await jpeg(node,clip?node.videoWidth:node.naturalWidth,clip?node.videoHeight:node.naturalHeight)
    if(origin&&j===0)origin.preview=await jpeg(node,clip?node.videoWidth:node.naturalWidth,clip?node.videoHeight:node.naturalHeight,true)
    const out=await api('/frame','POST',blob)
    out.lines.forEach(t=>text.add(t));out.tags.forEach(t=>tags.add(t))
   }
  }finally{if(clip){node.removeAttribute('src');node.load()}URL.revokeObjectURL(url)}
 }
 return {text:[...text].join('\n'),tags:[...tags],source:[...kinds].join('、')}
}
