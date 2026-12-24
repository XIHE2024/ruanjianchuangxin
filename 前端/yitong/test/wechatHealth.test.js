import test from 'node:test'
import assert from 'node:assert/strict'
import {reception} from '../src/wechatHealth.js'

const bound={phone:true,mobile:true,enabled:true,android:true,granted:true,linked:true}
test('permission and binding alone never imply a live Android listener',()=>{
 assert.equal(reception(bound)[0],'检查中')
 assert.equal(reception({...bound,health:{online:false}})[0],'已断开')
 assert.equal(reception({...bound,health:{online:false,recovering:true}})[0],'重连中')
 assert.equal(reception({...bound,health:{online:true}})[0],'接收中')
 for(const key of ['granted','linked']){
  assert.equal(reception({...bound,[key]:false,health:{online:true}})[0],'需要处理')
 }
})
test('no false listener error for the desktop bridge or disabled users',()=>{
 assert.equal(reception({...bound,phone:false})[0],'接收中')
 assert.equal(reception({android:true})[0],'未授权')
 assert.equal(reception({android:true,granted:true})[0],'待绑定')
 assert.equal(reception({...bound,offline:true,health:{online:true}})[0],'未连接')
})
