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
    var remembered=false
    var name=""
    var token=""
    var attempts=0
    var blocked=0L
}

class Store private constructor(val ctx:Context):SQLiteOpenHelper(ctx,"phone.db",null,3) {
    companion object{
        @Volatile private var instance:Store?=null
        fun get(ctx:Context)=instance?:synchronized(this){instance?:Store(ctx.applicationContext).also{instance=it}}
    }
    val settings=ctx.getSharedPreferences("wx",Context.MODE_PRIVATE)
    fun owner()=settings.getLong("user",0L)
    // Only the binding owner sees diagnostics. Never persist notification text in health data.
    @Synchronized fun report(uid:Long,since:Long,at:Long,status:String){
        if(uid!=owner() || since!=settings.getLong("since",0) || at<settings.getLong("lastWx",0))return
        settings.edit().putLong("lastWx",at).putString("wxStatus",status).apply()
    }
    @Synchronized private fun diagnostics(uid:Long):JSONObject {
        val own=uid==owner()
        val brand=listOf(android.os.Build.BRAND,android.os.Build.MANUFACTURER).joinToString(" ")
        return JSONObject().put("online",WeChatNotifications.connected())
            .put("keepChats",own&&settings.getBoolean("keepChats",false))
            .put("recovering",WeChatNotifications.recovering())
            .put("last",if(own)settings.getLong("lastWx",0) else 0)
            .put("brand",when{
                brand.contains("honor",true)->"荣耀"
                brand.contains("huawei",true)->"华为"
                else->""
            })
            .put("model",if(Updates.hasModel(ctx)&&!Detector.failed)"Qwen 本机" else "本机规则")
    }
    @Volatile var pending=0
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY,name TEXT UNIQUE,salt BLOB,hash BLOB)")
        db.execSQL("CREATE TABLE tasks(id TEXT PRIMARY KEY,uid INTEGER,title TEXT,day TEXT,clock TEXT,place TEXT,body TEXT,UNIQUE(uid,title,day,clock,place))")
        db.execSQL("CREATE TABLE inbox(id TEXT PRIMARY KEY,uid INTEGER,received INTEGER,body TEXT)")
        db.execSQL("CREATE INDEX inbox_by_user ON inbox(uid,received)")
        createLife(db)
        createLogin(db)
    }
    private fun createLogin(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE IF NOT EXISTS remembered_login(slot INTEGER PRIMARY KEY CHECK(slot=1),uid INTEGER NOT NULL,proof BLOB NOT NULL)")
    }
    private fun createLife(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE IF NOT EXISTS life(id TEXT PRIMARY KEY,uid INTEGER,kind TEXT,at INTEGER,body TEXT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS life_by_user ON life(uid,kind,at)")
    }
    override fun onUpgrade(db:SQLiteDatabase,a:Int,b:Int){
        if(a<2)createLife(db)
        if(a<3)createLogin(db)
    }
    private fun remember(uid:Long,kind:String,record:JSONObject,time:Long=System.currentTimeMillis()):String{
        val id=UUID.randomUUID().toString()
        val values=ContentValues().apply{
            put("id",id);put("uid",uid);put("kind",kind);put("at",time)
            put("body",record.put("id",id).put("at",time).put("kind",kind).toString())
        }
        db.insertOrThrow("life",null,values)
        return id
    }
    private fun library(uid:Long):JSONArray{
        val list=JSONArray()
        prune()
        db.rawQuery("SELECT body FROM life WHERE uid=? ORDER BY at DESC LIMIT 250",arrayOf(uid.toString())).use{
            while(it.moveToNext())list.put(JSONObject(it.getString(0)))
        }
        return list
    }
    private val db get()=writableDatabase
    private fun hash(p:String,salt:ByteArray):ByteArray{
        val spec=PBEKeySpec(p.toCharArray(),salt,210000,256)
        return try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
    }
    private var active:Session?=null
    private fun clearSession(s:Session){
        s.owner=0L
        s.name=""
        s.token=""
        s.remembered=false
    }

    private fun openSession(s:Session,uid:Long,name:String,remembered:Boolean):JSONObject{
        active?.let(::clearSession)
        s.name=name
        s.token=UUID.randomUUID().toString()
        s.attempts=0
        s.blocked=0L
        s.remembered=remembered
        s.owner=uid
        active=s
        return JSONObject().put("name",name).put("token",s.token)
    }

    private fun rememberLogin(uid:Long,salt:ByteArray):Boolean{
        val tag=RememberedLogin.issue(uid,salt)
        if(tag==null){
            db.delete("remembered_login",null,null)
            return false
        }
        val values=ContentValues().apply{put("slot",1);put("uid",uid);put("proof",tag)}
        db.replaceOrThrow("remembered_login",null,values)
        return true
    }

    @Synchronized private fun restore(s:Session):JSONObject{
        // A fresh bridge token is minted only for the single remembered local account.
        db.rawQuery("SELECT u.id,u.name,u.salt,r.proof FROM remembered_login r JOIN users u ON r.uid=u.id WHERE r.slot=1",null).use{
            if(it.moveToFirst()){
                val uid=it.getLong(0)
                if(RememberedLogin.valid(uid,it.getBlob(2),it.getBlob(3)))
                    return openSession(s,uid,it.getString(1),true)
            }
        }
        clearSession(s)
        db.delete("remembered_login",null,null)
        return JSONObject()
    }

    @Synchronized private fun logout(s:Session,token:String):JSONObject{
        if(s!==active||token.isBlank()||s.token!=token)throw Problem("请重新登录",true)
        db.delete("remembered_login",null,null)
        RememberedLogin.clear()
        clearSession(s)
        active=null
        return JSONObject()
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
            val uid=it.getLong(0)
            return openSession(s,uid,name,rememberLogin(uid,it.getBlob(1)))
        }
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
        db.beginTransaction()
        val saved:Boolean
        try{
            if(db.update("users",values,"id=?",args)!=1)throw Problem("密码未保存，请重试")
            saved=rememberLogin(user,salt)
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        s.remembered=saved
        s.attempts=0
        return JSONObject().put("ok",true)
    }

    fun feedback(s:Session,token:String,b:JSONObject):ByteArray{
        val account=synchronized(this){
            if(token.isBlank()||token!=s.token||s.owner==0L)throw Problem("请重新登录",true)
            Pair(s.owner,s.name)
        }
        return Feedback.pack(ctx,account.first,account.second,b)
    }

    fun handle(s:Session,token:String,path:String,method:String,b:JSONObject):JSONObject{
        if(path=="/session"&&method=="GET")return restore(s)
        if(path=="/logout"&&method=="POST")return logout(s,token)
        if(path=="/register"||path=="/login")return login(s,path=="/register",b)
        val user=synchronized(this){
            if(token.isBlank()||token!=s.token||s.owner==0L)throw Problem("请重新登录",true)
            s.owner
        }
        val result=JSONObject()
        when {
            path=="/feedback"&&method=="GET"->return Feedback.info(ctx,user)
            path=="/feedback"&&method=="POST"->return Feedback.upload(ctx,b.optString("invite"),feedback(s,token,b))
            path=="/account/password"&&method=="POST"->return changePassword(s,token,user,b)
            path=="/status"->return result.put("model",!Detector.failed&&Updates.hasModel(ctx)).put("label",if(Updates.hasModel(ctx)) Detector.label else "未下载模型")
            path.startsWith("/updates/")->return Updates.action(ctx,path.substringAfterLast('/'),b)
            path=="/life/ask"&&method=="POST"->return Detector.ask(ctx,b)
            path=="/life"&&method=="GET"->return result.put("items",library(user))
            path=="/life"&&method=="POST"->{
                val title=b.optString("title").trim().take(80)
                val text=b.optString("text").trim().take(2200)
                if(text.isEmpty())throw Problem("没有可保存的文字")
                val kind=if(b.optString("kind")=="answer")"answer" else "note"
                val item=JSONObject().put("title",title.ifBlank{text.take(18)}).put("text",text)
                return result.put("id",remember(user,kind,item))
            }
            path.startsWith("/life/")&&method=="DELETE"->{
                db.delete("life","uid=? AND id=?",arrayOf(user.toString(),path.substringAfterLast('/')))
            }
            path=="/wechat/keep"&&method=="POST"->synchronized(this){
                if(owner()!=user||!allowed(ctx))throw Problem("请先授权并绑定本机")
                settings.edit().putBoolean("keepChats",b.getBoolean("enabled"))
                    .putLong("keepSince",System.currentTimeMillis()).commit()
            }
            path=="/frame"->return Photo.scan(ctx,Base64.decode(b.getString("image"),Base64.DEFAULT))
            path=="/extract"->return Detector.run(ctx,b.getString("text"),LocalDate.parse(b.getString("reference")),false)
            path=="/tasks"&&method=="GET"->{
                val list=JSONArray()
                db.rawQuery("SELECT body FROM tasks WHERE uid=? ORDER BY day,clock='',clock,rowid",arrayOf(user.toString())).use{
                    while(it.moveToNext())list.put(JSONObject(it.getString(0)))
                }
                return result.put("tasks",list).put("name",s.name).put("remembered",s.remembered)
            }
            path=="/tasks"&&method=="POST"->{
                val items=b.getJSONArray("tasks")
                if(b.optString("suggestion").isNotEmpty())throw Problem("请在收件箱中确认建议")
                var n=0
                db.beginTransaction()
                try{
                    for(i in 0 until items.length()){
                        val item=items.getJSONObject(i)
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
            path=="/inbox/import"&&method=="POST"->return importRecord(user,b)
            path=="/inbox/decide"&&method=="POST"->return decide(user,b)
            path=="/inbox/preview"&&method=="POST"->return result.put("preview",
                find(user,b.getString("id")).optJSONObject("origin")?.optString("preview"))
            path=="/wechat/check"&&method=="POST"->{
                if(user!=owner())throw Problem("请先绑定本机")
                if(!allowed(ctx))throw Problem("请先恢复系统通知使用权")
                return result.put("message",WeChatNotifications.checkRecent(ctx,user,settings.getLong("since",0)))
            }
            path=="/wechat"->{
                val items=JSONArray()
                prune()
                db.rawQuery("SELECT body FROM inbox WHERE uid=? ORDER BY received DESC",arrayOf(user.toString())).use{
                    while(it.moveToNext()){
                        val item=JSONObject(it.getString(0))
                        if(item.optJSONObject("origin")?.remove("preview")!=null)item.put("hasPreview",true)
                        items.put(item)
                    }
                }
                synchronized(this){
                    val mine=user==owner()
                    return result.put("items",items).put("channels",if(mine)JSONArray().put("android") else JSONArray())
                        .put("queued",if(mine)pending else 0).put("error","").put("health",diagnostics(user))
                        .put("status",if(mine)settings.getString("wxStatus","") else "")
                }
            }
            path=="/wechat/android/enable"||path=="/wechat/android/disable"->synchronized(this){
                if(owner()!=0L&&owner()!=user)throw Problem("请先在原账号关闭微信接收")
                val enable=path.endsWith("enable")
                if(enable&&!allowed(ctx))throw Problem("请先允许忆瞳使用通知权限")
                settings.edit().putLong("user",if(enable)user else 0L).putLong("since",System.currentTimeMillis())
                    .remove("lastWx").remove("wxStatus").remove("keepChats").remove("keepSince").commit()
                if(enable)WeChatNotifications.recover(ctx)
                result.put("key","local")
            }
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
    private fun cutoff()=System.currentTimeMillis()-604800000L
    private fun prune(){
        val args=arrayOf(cutoff().toString())
        db.delete("inbox","received<?",args)
        db.delete("life","at<? AND kind!='note'",args)
    }
    private fun find(uid:Long,id:String):JSONObject{
        db.rawQuery("SELECT body FROM inbox WHERE uid=? AND id=? AND received>=?",
            arrayOf(uid.toString(),id,cutoff().toString())).use{
            if(!it.moveToFirst())throw Problem("记录已过期或不存在")
            return JSONObject(it.getString(0))
        }
    }

    private fun task(uid:Long,id:String):JSONObject?{
        db.rawQuery("SELECT body FROM tasks WHERE uid=? AND id=?",arrayOf(uid.toString(),id)).use{
            return if(it.moveToFirst())JSONObject(it.getString(0)) else null
        }
    }

    private fun writeTask(uid:Long,id:String,value:JSONObject,create:Boolean){
        val v=fields(uid,value,id)
        val ok=if(create)db.insertWithOnConflict("tasks",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1L
            else db.updateWithOnConflict("tasks",v,"uid=? AND id=?",arrayOf(uid.toString(),id),SQLiteDatabase.CONFLICT_IGNORE)==1
        if(!ok)throw Problem("待办已存在或发生变化，请检查后再试")
    }

    // Keep the inbox decision and task mutation in a single transaction.
    private fun decide(uid:Long,b:JSONObject):JSONObject{
        val id=b.getString("id")
        val args=arrayOf(uid.toString(),id)
        val op=b.getString("action")
        db.beginTransaction()
        try{
            val item=find(uid,id)
            val state=item.optString("state")
            if(op=="restore"){
                if(state=="")throw Problem("记录已恢复")
                if(state=="accepted"){
                    val target=item.getString("taskId")
                    val after=item.getJSONObject("after")
                    if(task(uid,target)?.toString()!=after.toString())throw Problem("待办已编辑或删除，为保留更改无法撤销")
                    val before=item.optJSONObject("before")
                    if(before==null)db.delete("tasks","uid=? AND id=?",arrayOf(uid.toString(),target))
                    else writeTask(uid,target,before,false)
                }
                for(k in listOf("state","taskId","before","after"))item.remove(k)
            }else{
                if(state!="")throw Problem("此建议已处理")
                when(op){
                    "ignore"->item.put("state","ignored")
                    "accept"->{
                        val value=b.getJSONObject("task")
                        val existing=b.optString("target")
                        val target=existing.ifEmpty{UUID.randomUUID().toString()}
                        val source=item.optJSONObject("origin")?.optString("kind")
                        value.put("source",if(item.optString("source")=="android")"微信" else source?:"导入")
                        value.put("done",false)
                        if(existing.isNotEmpty()){
                            val before=task(uid,target)?:throw Problem("原待办不存在")
                            val snapshot=b.getJSONObject("before")
                            if(!item.getJSONObject("draft").optBoolean("rescheduled")||before.getBoolean("done")||
                                before.keys().asSequence().any { before.get(it)!=snapshot.opt(it) })
                                throw Problem("原待办已变化，请重新核对")
                            item.put("before",before)
                        }
                        writeTask(uid,target,value,existing.isEmpty())
                        item.put("state","accepted").put("taskId",target).put("after",task(uid,target))
                    }
                    else->throw Problem("无效操作")
                }
            }
            check(db.update("inbox",ContentValues().apply{put("body",item.toString())},"uid=? AND id=?",args)==1)
            db.setTransactionSuccessful()
            return JSONObject().put("ok",true)
        }finally{db.endTransaction()}
    }

    private fun importRecord(uid:Long,b:JSONObject):JSONObject{
        val text=b.optString("text").trim().take(5000)
        val meta=b.getJSONObject("origin")
        val origin=JSONObject()
        for(k in listOf("name","kind","shot","offset","gps"))origin.put(k,meta.optString(k).take(150))
        val kind=origin.getString("kind")
        if(kind !in listOf("图片","视频","文本"))throw Problem("不支持的来源")
        val preview=meta.optString("preview")
        if(preview.startsWith("data:image/jpeg;base64,")&&preview.length<=90000)origin.put("preview",preview)
        origin.put("excerpt",text.take(800))
        val now=System.currentTimeMillis()
        val day=LocalDate.parse(b.getString("reference"))
        val parsed=if(kind=="图片")text.replace(Regex("[\\r\\n]+")," ")else text
        val output=Detector.run(ctx,parsed,day,false)
        if(output.getJSONArray("drafts").length()==0){
            output.getJSONArray("warnings").put("没有提取到明确待办，请手动填写或忽略。")
            output.getJSONArray("drafts").put(JSONObject().put("title","").put("hint",JSONObject().put("day",day.toString()))
                .put("evidence",JSONArray()).put("commitment","tentative").put("engine","手动核对"))
        }
        val ids=storeDrafts(uid,now,output,origin,"import")
        return JSONObject().put("ids",ids)
    }

    @Synchronized fun saveDrafts(uid:Long,since:Long,time:Long,output:JSONObject,origin:JSONObject){
        if(uid!=owner()||settings.getLong("since",0)!=since||!allowed(ctx))return
        val ids=storeDrafts(uid,time,output,origin,"android")
        if(ids.length()==0 && settings.getBoolean("keepChats",false) && time>=settings.getLong("keepSince",Long.MAX_VALUE)){
            val item=JSONObject().put("title",origin.optString("sender").ifBlank{origin.optString("title").ifBlank{"微信通知"}})
                .put("text",origin.optString("excerpt")).put("origin",origin)
            remember(uid,"wx",item,time)
            report(uid,since,time,"未发现待办，已存入助理记忆库")
            return
        }
        val stamp=Instant.ofEpochMilli(time).atZone(Detector.zone).toOffsetDateTime().toString()
        report(uid,since,time,if(ids.length()==0)"上一条没有识别到明确行动" else "最近分析 "+stamp.substring(5,16).replace("T"," "))
    }
    private fun storeDrafts(uid:Long,time:Long,output:JSONObject,origin:JSONObject,source:String):JSONArray{
        prune()
        val ids=JSONArray()
        val receipt=Instant.ofEpochMilli(time).atZone(Detector.zone).toOffsetDateTime().toString()
        val drafts=output.getJSONArray("drafts")
        db.beginTransaction()
        try{
            for(i in 0 until drafts.length()){
                val draft=drafts.getJSONObject(i)
                val id=UUID.randomUUID().toString()
                val item=JSONObject().put("id",id).put("received",receipt).put("source",source).put("origin",origin)
                    .put("draft",draft).put("hint",draft.getJSONObject("hint")).put("warnings",output.getJSONArray("warnings"))
                db.insertOrThrow("inbox",null,ContentValues().apply {
                    put("uid",uid);put("received",time);put("id",id);put("body",item.toString())
                })
                ids.put(id)
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        return ids
    }
}
