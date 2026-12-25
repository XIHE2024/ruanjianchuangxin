import {test} from 'node:test'
import assert from 'node:assert/strict'
import {library,rank,promptFor,validate,inferMode,toEvents} from '../src/life.js'

test('同一通知多条建议只引用一次，排除完成的日程和历史回答',()=>{
 const wx={id:'a',received:'2026-12-20T15:30:00+08:00',source:'android',origin:{excerpt:'去图书馆开会',sender:'小李'}}
 const lib=library([wx,{...wx,id:'b'}],[{id:'q',title:'图书馆',text:'开会',kind:'answer'}],[{id:'d',title:'图书馆',done:true}])
 assert.equal(lib.length,2)
 assert.deepEqual(rank('图书馆开会',lib).map(m=>m.id),['a'])
 assert.deepEqual(rank('取快递',lib),[])
})
test('仅将截取的资料及上一轮放进手机模型上下文',()=>{
 const photo={source:'图片',title:'食品标签',text:'配料表'.repeat(900)}
 const args=promptFor('summary','总结一下',[photo,photo,photo],{q:'问'.repeat(1000),text:'答'.repeat(5000)})
 assert.ok(args.context.length<=1280)
 assert.match(args.context,/食品标签/)
 assert.match(args.context,/上轮回答/)
 assert.equal(inferMode('怎么回复这条消息'),'reply')
 assert.equal(inferMode('帮我安排行程'),'plan')
})
test('比较每杯含糖量时按预算过滤，生成的矛盾结论不覆盖计算结果',()=>{
 const arg=promptFor('compare','预算 15 元，哪种糖更少？柠檬茶 12 元 每杯含糖 6 克，绿茶 20 元 每杯含糖 3 克',[])
 const answer=validate(arg,'绿茶更好')
 assert.match(answer.text,/首选柠檬茶/)
 assert.match(answer.text,/绿茶 · 20 元/)
})
test('日程按用户问题推断跨年日期，过滤无效时间，未识别时留给用户编辑',()=>{
 const events=toEvents('8:05 出发\n15:00–16:00 开会\n24:80 错误','明天去学校','2026-12-31')
 assert.deepEqual(events,[{day:'2027-01-01',clock:'08:05',title:'出发'},{day:'2027-01-01',clock:'15:00',title:'开会'}])
 assert.equal(toEvents('核对资料','下周一','2026-12-31')[0].day,'2027-01-04')
 assert.equal(toEvents('核对资料','','2026-12-31')[0].clock,'')
})
