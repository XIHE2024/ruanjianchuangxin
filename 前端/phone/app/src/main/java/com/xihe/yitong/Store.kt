package com.xihe.yitong

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.time.LocalTime
import java.time.Instant
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class Problem(val msg:String,val expired:Boolean=false):Exception(msg)
class Session {
    @Volatile var owner=0L
    var name=""
    var token=""
    var attempts=0
    var blocked=0L
}

class Store private constructor(val ctx:Context):SQLiteOpenHelper(ctx,"phone.db",null,1) {
    companion object{
        @Volatile private var instance:Store?=null
        fun get(ctx:Context)=instance?:synchronized(this){instance?:Store(ctx.applicationContext).also{instance=it}}
    }
    val settings=ctx.getSharedPreferences("wx",Context.MODE_PRIVATE)
    fun owner()=settings.getLong("user",0L)
    @Volatile var progress=""
    @Volatile var pending=0
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY,name TEXT UNIQUE,salt BLOB,hash BLOB)")
        db.execSQL("CREATE TABLE tasks(id TEXT PRIMARY KEY,uid INTEGER,title TEXT,day TEXT,clock TEXT,place TEXT,body TEXT,UNIQUE(uid,title,day,clock,place))")
        db.execSQL("CREATE TABLE inbox(id TEXT PRIMARY KEY,uid INTEGER,received INTEGER,body TEXT)")
        db.execSQL("CREATE INDEX inbox_by_user ON inbox(uid,received)")
    }
    override fun onUpgrade(db:SQLiteDatabase,a:Int,b:Int){}
    private val db get()=writableDatabase
    private fun hash(p:String,salt:ByteArray):ByteArray{
        val spec=PBEKeySpec(p.toCharArray(),salt,210000,256)
        return try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
    }
    @Synchronized private fun login(s:Session,register:Boolean,b:JSONObject):JSONObject {
        val name=b.getString("name").trim().lowercase()
        val pass=b.getString("password")
        if(!name.matches(Regex("[\\p{L}\\p{N}_.-]{2,32}"))||pass.isBlank()||pass.length !in 8..128)
            throw Problem("用户名 2–32 个字符，密码至少 8 位")
        if(System.currentTimeMillis()<s.blocked)throw Problem("请稍后再登录")
        val salt=ByteArray(16).also { SecureRandom().nextBytes(it) }
        if(register){
            val v=ContentValues().apply { put("name",name);put("salt",salt);put("hash",hash(pass,salt)) }
            if(db.insertWithOnConflict("users",null,v,SQLiteDatabase.CONFLICT_IGNORE)<0)throw Problem("账号已存在，请登录")
        }
        db.rawQuery("SELECT id,salt,hash FROM users WHERE name=?",arrayOf(name)).use{
            if(!it.moveToFirst()||!MessageDigest.isEqual(hash(pass,it.getBlob(1)),it.getBlob(2))){
                if(++s.attempts>=6){s.blocked=System.currentTimeMillis()+60000;s.attempts=0}
                throw Problem("用户名或密码错误")
            }
            s.owner=it.getLong(0)
        }
        s.name=name;s.attempts=0;s.token=UUID.randomUUID().toString()
        return JSONObject().put("name",name).put("token",s.token)
    }

    @Synchronized private fun changePassword(s:Session,token:String,user:Long,b:JSONObject):JSONObject{
        if(token!=s.token||user!=s.owner)throw Problem("请重新登录",true)
        if(System.currentTimeMillis()<s.blocked)throw Problem("尝试次数过多，请一分钟后再试")
        val current=b.optString("current")
        val next=b.optString("next")
        if(next.isBlank()||next.length !in 8..128)throw Problem("新密码需为 8–128 位，不能全为空格")
        if(next==current)throw Problem("新密码不能与原密码相同")
        val args=arrayOf(user.toString())
        val matches=db.rawQuery("SELECT salt,hash FROM users WHERE id=?",args).use{
            current.length in 8..128 && it.moveToFirst() && MessageDigest.isEqual(hash(current,it.getBlob(0)),it.getBlob(1))
        }
        if(!matches){
            if(++s.attempts>=6){s.blocked=System.currentTimeMillis()+60000;s.attempts=0}
            throw Problem("原密码不正确")
        }
        val salt=ByteArray(16).also{SecureRandom().nextBytes(it)}
        val values=ContentValues().apply{put("salt",salt);put("hash",hash(next,salt))}
        if(db.update("users",values,"id=?",args)!=1)throw Problem("密码未保存，请重试")
        s.attempts=0
        return JSONObject().put("ok",true)
    }

    fun handle(s:Session,token:String,path:String,method:String,b:JSONObject):JSONObject{
        if(path=="/register"||path=="/login")return login(s,path=="/register",b)
        val user=synchronized(this){
            if(token.isBlank()||token!=s.token||s.owner==0L)throw Problem("请重新登录",true)
            s.owner
        }
        val result=JSONObject()
        when {
            path=="/logout"->synchronized(this){s.token="";s.owner=0;s.name=""}
            path=="/account/password"&&method=="POST"->return changePassword(s,token,user,b)
            path=="/status"->return result.put("model",!Detector.failed&&Updates.hasModel(ctx)).put("label",if(Updates.hasModel(ctx)) Detector.label else "未下载模型")
            path.startsWith("/updates/")->return Updates.action(ctx,path.substringAfterLast('/'),b)
            path=="/frame"->return Photo.scan(ctx,Base64.decode(b.getString("image"),Base64.DEFAULT))
            path=="/extract"->return Detector.run(ctx,b.getString("text"),LocalDate.parse(b.getString("reference")),false)
            path=="/tasks"&&method=="GET"->{
                val list=JSONArray()
                db.rawQuery("SELECT body FROM tasks WHERE uid=? ORDER BY day,clock='',clock,rowid",arrayOf(user.toString())).use{
                    while(it.moveToNext())list.put(JSONObject(it.getString(0)))
                }
                return result.put("tasks",list).put("name",s.name)
            }
            path=="/tasks"&&method=="POST"->{
                val items=b.getJSONArray("tasks")
                val id=b.optString("suggestion")
                var n=0
                db.beginTransaction()
                try{
                    if(id.isNotEmpty()&&(items.length()!=1||dismiss(user,id)!=1))throw Problem("建议已处理或已过期")
                    for(i in 0 until items.length()){
                        val item=items.getJSONObject(i)
                        if(id.isNotEmpty())item.put("source","微信")
                        val v=fields(user,item,UUID.randomUUID().toString())
                        if(db.insertWithOnConflict("tasks",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1L)n++
                    }
                    db.setTransactionSuccessful()
                }finally{db.endTransaction()}
                return result.put("added",n)
            }
            path.startsWith("/tasks/")->{
                val id=path.substringAfterLast('/')
                val args=arrayOf(user.toString(),id)
                val count=if(method=="DELETE")db.delete("tasks","uid=? AND id=?",args)
                    else db.updateWithOnConflict("tasks",fields(user,b,id),"uid=? AND id=?",args,SQLiteDatabase.CONFLICT_IGNORE)
                if(count!=1)throw Problem("待办已删除或与另一条重复")
            }
            path=="/wechat"->{
                val items=JSONArray()
                prune()
                db.rawQuery("SELECT body FROM inbox WHERE uid=? ORDER BY received DESC",arrayOf(user.toString())).use{
                    while(it.moveToNext())items.put(JSONObject(it.getString(0)))
                }
                val mine=user==owner()
                return result.put("items",items).put("channels",if(mine)JSONArray().put("android") else JSONArray())
                    .put("queued",if(mine)pending else 0).put("error","").put("status",if(mine)progress else "")
            }
            path=="/wechat/android/enable"||path=="/wechat/android/disable"->synchronized(this){
                if(owner()!=0L&&owner()!=user)throw Problem("请先在原账号关闭微信接收")
                val enable=path.endsWith("enable")
                if(enable&&!allowed(ctx))throw Problem("请先允许忆瞳使用通知权限")
                settings.edit().putLong("user",if(enable)user else 0L).putLong("since",System.currentTimeMillis()).commit()
                progress=""
                result.put("key","local")
            }
            path.startsWith("/wechat/items/")&&method=="DELETE"->dismiss(user,path.substringAfterLast('/'))
            else -> throw Problem("暂不支持此操作")
        }
        return result
    }
    private fun fields(uid:Long,b:JSONObject,id:String):ContentValues{
        val t=JSONObject().put("id",id).put("done",b.optBoolean("done"))
        for(k in listOf("title","place","source","note","clock","day"))t.put(k,b.optString(k).trim().take(if(k=="note")500 else 160))
        if(t.getString("title").isEmpty())throw Problem("请填写事项")
        LocalDate.parse(t.getString("day"))
        t.getString("clock").takeIf{it.isNotEmpty()}?.let{LocalTime.parse(it)}
        return ContentValues().apply {
            put("id",id);put("uid",uid);put("body",t.toString())
            for(k in listOf("title","day","clock","place"))put(k,t.getString(k))
        }
    }
    private fun prune()=db.delete("inbox","received<?",arrayOf((System.currentTimeMillis()-604800000L).toString()))
    private fun dismiss(uid:Long,id:String)=db.delete("inbox","uid=? AND id=? AND received>=?",arrayOf(uid.toString(),id,(System.currentTimeMillis()-604800000L).toString()))

    @Synchronized fun saveDrafts(uid:Long,since:Long,time:Long,output:JSONObject){
        if(uid!=owner()||settings.getLong("since",0)!=since||!allowed(ctx))return
        prune()
        val receipt=Instant.ofEpochMilli(time).atZone(Detector.zone).toOffsetDateTime().toString()
        val drafts=output.getJSONArray("drafts")
        for(i in 0 until drafts.length()){
            val draft=drafts.getJSONObject(i)
            val hash=MessageDigest.getInstance("SHA-256").digest("$uid:$time:$i:$draft".toByteArray())
            val id=Base64.encodeToString(hash,Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val item=JSONObject().put("id",id).put("received",receipt).put("source","android")
                .put("draft",draft).put("hint",draft.getJSONObject("hint")).put("warnings",output.getJSONArray("warnings"))
            db.insertWithOnConflict("inbox",null,ContentValues().apply {
                put("uid",uid);put("received",time);put("id",id);put("body",item.toString())
            },SQLiteDatabase.CONFLICT_IGNORE)
        }
        progress=if(drafts.length()==0)"上一条没有识别到明确行动" else "最近分析 "+receipt.substring(5,16).replace("T"," ")
    }
}
