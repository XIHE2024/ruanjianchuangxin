// Only read verified EXIF DateTimeOriginal and GPS fields before scaling a JPEG.
export function readJpeg(buffer){
 const jpg=new DataView(buffer)
 if(jpg.getUint16(0)!==0xffd8)throw Error('请选择 JPEG 格式的照片')
 let p=2
 while(p+4<=jpg.byteLength&&jpg.getUint8(p)===255){
  while(p<jpg.byteLength&&jpg.getUint8(p)===255)p++
  if(p+3>jpg.byteLength)break
  const type=jpg.getUint8(p++);if(type===218||type===217)break
  const n=jpg.getUint16(p)
  if(n<2||p+n>jpg.byteLength)break
  if(type===225&&n>=16&&jpg.getUint32(p+2)===0x45786966&&jpg.getUint16(p+6)===0){
   try{return tiff(new DataView(buffer,p+8,n-8))}catch{return {}}
  }
  p+=n
 }
 return {}
}
function tiff(v){
 const le=v.getUint16(0)===0x4949
 const u=p=>v.getUint16(p,le),w=p=>v.getUint32(p,le)
 if((!le&&u(0)!==0x4d4d)||u(2)!==42)return {}
 function table(p){
  const out=new Map()
  if(!p||p+2>v.byteLength)return out
  const count=Math.min(512,u(p))
  for(let i=0;i<count;i++){
   const f=p+2+i*12;if(f+12>v.byteLength)break
   const k=u(f),type=u(f+2),amount=w(f+4),unit=({2:1,4:4,5:8})[type]
   if(!unit||!amount||amount>128)continue
   const at=amount*unit>4?w(f+8):f+8
   if(at+amount*unit>v.byteLength)continue
   if(type===4&&amount===1)out.set(k,w(at))
   if(type===2)out.set(k,String.fromCharCode(...new Uint8Array(v.buffer,v.byteOffset+at,amount)).split('\0')[0].trim())
   if(type===5&&amount===3)out.set(k,[0,8,16].map(s=>w(at+s)/w(at+s+4)))
  }
  return out
 }
 const main=table(w(4)),ex=table(main.get(0x8769)),gps=table(main.get(0x8825)),out={}
 const time=String(ex.get(0x9003)||'').match(/^(\d{4}):(\d{2}):(\d{2}) ([01]\d|2[0-3]):([0-5]\d):([0-5]\d)$/)
 if(time){
  const [_,y,m,d,h,i,s]=time
  const test=new Date(Date.UTC(+y,+m-1,+d))
  if(test.getUTCFullYear()===+y&&test.getUTCMonth()===+m-1&&test.getUTCDate()===+d)out.shot=y+'-'+m+'-'+d+' '+h+':'+i+':'+s
  if(/^[+-]\d\d:\d\d$/.test(ex.get(0x9011)))out.offset=ex.get(0x9011)
 }
 function part(k,dirs,max){
  const a=gps.get(k),ref=gps.get(k-1)
  if(!Array.isArray(a)||!dirs.includes(ref)||!a.every(Number.isFinite)||a[1]>=60||a[2]>=60)return ''
  const deg=a[0]+a[1]/60+a[2]/3600
  return deg<=max?deg.toFixed(5)+'° '+ref:''
 }
 const lat=part(2,['N','S'],90),lng=part(4,['E','W'],180)
 if(lat&&lng)out.gps=lat+' · '+lng
 return out
}
