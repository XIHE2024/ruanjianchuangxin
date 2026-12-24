import test from 'node:test'
import assert from 'node:assert/strict'
import {readJpeg} from '../src/exif.js'
import {matchChange} from '../src/matchChange.js'

test('只预选同一天同一时间且主题唯一匹配的未完成事项',()=>{
 const draft={title:'组会',previousAt:'2026-12-24T15:00:00+08:00'}
 const t={title:'软件大赛组会',day:'2026-12-24',clock:'15:00'}
 const find=items=>matchChange(draft,items,{day:t.day},()=>t.day,()=>'15:00')
 assert.equal(find([t,{...t,done:true}]),t)
 assert.equal(find([t,{...t,title:'实验室组会'}]),null)
 assert.equal(find([{...t,clock:'11:00'},{...t,title:'打印资料'}]),null)
 assert.equal(find([{...t,day:'2026-12-25'}]),null)
})

test('JPEG 原始时间、南北东西方向、字节序和截断输入',()=>{
 for(const le of [true,false]){
 const buf=new ArrayBuffer(220), arr=new Uint8Array(buf),dv=new DataView(buf)
 arr.set([255,216,255,225,0,216,69,120,105,102,0,0])
 const w=(p,v)=>dv.setUint32(p+12,v,le),u=(p,v)=>dv.setUint16(p+12,v,le)
 const tag=(p,n,t,l,d)=>{u(p,n);u(p+2,t);w(p+4,l);w(p+8,d)}
 const ascii=(p,s)=>arr.set(new TextEncoder().encode(s),12+p)
 u(0,le?0x4949:0x4d4d);u(2,42);w(4,8);u(8,2);tag(10,0x8769,4,1,40);tag(22,0x8825,4,1,90)
 u(40,1);tag(42,0x9003,2,20,60);ascii(60,'2026:01:30 09:12:33')
 u(90,4);tag(92,1,2,2,0);ascii(100,'N');tag(104,2,5,3,150);tag(116,3,2,2,0);ascii(124,'W');tag(128,4,5,3,174)
 ;[31,1,30,1,0,1,121,1,15,1,0,1].forEach((v,i)=>w(150+4*i,v))
 const res=readJpeg(buf);assert(res.gps==='31.50000° N · 121.25000° W'&&res.shot==='2026-01-30 09:12:33','EXIF '+le)
 assert(!readJpeg(buf.slice(0,30)).shot,'Incomplete')
 }

})
