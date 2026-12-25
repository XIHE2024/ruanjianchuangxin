package com.xihe.yitong

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Bundle
import android.os.Build
import org.json.JSONObject
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.time.Instant
import java.util.concurrent.Executors
import java.security.MessageDigest

fun allowed(ctx:Context)=try {
    ctx.getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(ctx,WeChatNotifications::class.java))
}catch(_:SecurityException){false}

class WeChatNotifications:NotificationListenerService(){
    companion object {
        private val worker=Executors.newSingleThreadExecutor()
        private val recent=mutableMapOf<String,Long>()
        private val main=Handler(Looper.getMainLooper())
        @Volatile private var active:WeChatNotifications?=null
        @Volatile private var requested=0L
        private var generation=0
        private var disconnectedAt=0L
        fun connected()=active!=null
        fun recovering()=!connected() && requested>0 && SystemClock.elapsedRealtime()-requested<6000L

        // Manual recovery is limited to recent, still visible notifications after binding.
        fun checkRecent(ctx:Context,uid:Long,since:Long):String{
            val listener=active
            if(listener==null){recover(ctx);return "已请求系统重连，请稍后查看系统监听状态"}
            val store=Store.get(ctx)
            if(store.owner()!=uid||!allowed(ctx))throw Problem("请重新核对授权和绑定")
            val from=maxOf(since,System.currentTimeMillis()-120000L)
            val notices=try{listener.activeNotifications?:throw Problem("系统未返回通知列表，请检查通知使用权")}
                catch(_:SecurityException){throw Problem("系统限制通知访问，请重新授权")}
            val all=notices.filter{it.packageName=="com.tencent.mm"&&it.postTime>=from}
            val last=store.settings.getLong("lastWx",0)
            val fresh=all.filter{it.postTime>last && !it.isOngoing}.sortedBy{it.postTime}.takeLast(40)
            main.post{
                if(active===listener&&store.owner()==uid&&store.settings.getLong("since",0)==since&&allowed(ctx))
                    fresh.forEach{listener.onNotificationPosted(it)}
            }
            return when{
                all.isEmpty()->"近 2 分钟未发现仍可见的微信通知。请确认使用同一系统空间的微信，并保留新通知再试。"
                fresh.isEmpty()->"已连接，近期没有需要补收的新微信通知"
                else->"已提交 "+fresh.size+" 条近期微信通知，正在本机核对"
            }
        }

        // Recheck consent on each attempt. A revoked permission must never start a retry loop.
        fun recover(context:Context, delay:Long=0L) {
            val ctx=context.applicationContext
            main.post {
                if(connected() || Store.get(ctx).owner()==0L || !allowed(ctx))return@post
                val token=++generation
                for(wait in listOf(0L,6000L,24000L)){
                    main.postDelayed({
                        if(token==generation && !connected() && Store.get(ctx).owner()!=0L && allowed(ctx)){
                            val now=SystemClock.elapsedRealtime()
                            if(requested==0L || now-requested>=5000L){
                                requested=now
                                try{requestRebind(ComponentName(ctx,WeChatNotifications::class.java))}
                                catch(_:RuntimeException){requested=0L}
                            }
                        }
                    },delay+wait)
                }
            }
        }
    }
    override fun onListenerConnected(){
        super.onListenerConnected()
        active=this
        requested=0L
        generation++
        val lost=disconnectedAt
        disconnectedAt=0L
        // Only recover still-visible WeChat notifications posted during a short, known gap.
        // Never scan on first grant, cold start or account switch.
        val store=Store.get(this)
        if(lost==0L || store.owner()==0L || store.settings.getLong("since",0)>lost || !allowed(this))return
        val cutoff=maxOf(lost,System.currentTimeMillis()-120000L)
        val missed=try{activeNotifications.orEmpty()}catch(_:RuntimeException){return}
        missed.filter{it.packageName=="com.tencent.mm" && it.postTime>=cutoff}
            .sortedBy{it.postTime}.takeLast(40).forEach{onNotificationPosted(it)}
    }
    private fun detached(){
        if(active===this){
            active=null
            disconnectedAt=if(allowed(this))System.currentTimeMillis() else 0L
            recover(this,1200L)
        }
    }
    override fun onListenerDisconnected(){
        super.onListenerDisconnected()
        detached()
    }
    override fun onDestroy(){
        detached()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn:StatusBarNotification){
        if(sbn.packageName!="com.tencent.mm")return
        val store=Store.get(this)
        val uid=store.owner()
        val since=store.settings.getLong("since",0)
        val at=sbn.postTime
        if(uid==0L || at<since || !allowed(this))return
        if(sbn.isOngoing){store.report(uid,since,at,"跳过微信常驻状态通知");return}
        try{
            var reason="通知没有可用正文"
            val record=notificationRecord(sbn.notification,at){reason=it}
            if(record==null){
                store.report(uid,since,at,reason)
                return
            }
            // Give individual notifications precedence over a simultaneous summary.
            val summary=sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY!=0
            if(summary)main.postDelayed({enqueue(store,uid,since,at,record,sbn.groupKey,true)},1000L)
            else enqueue(store,uid,since,at,record,sbn.groupKey,false)
        }catch(_:RuntimeException){store.report(uid,since,at,"微信通知格式无法读取")}
    }
    private fun enqueue(store:Store,uid:Long,since:Long,at:Long,record:Pair<String,JSONObject>,groupKey:String?,summary:Boolean){
        if(store.owner()!=uid || store.settings.getLong("since",0)!=since || !allowed(store.ctx))return
        val (text,origin)=record
        val sent=origin.optLong("sent").takeIf{it>0}
        val now=SystemClock.elapsedRealtime()
        fun digest(value:String)=MessageDigest.getInstance("SHA-256")
            .digest("$uid:$since:$value".toByteArray()).contentToString()
        val key=digest("item:$origin:$text")
        val pairKey=digest("group:$groupKey:$text:")
        synchronized(store){
            recent.entries.removeAll { now-it.value>120000 }
            val twin=recent[pairKey+(!summary)]
            if(twin!=null && now-twin<10000)return
            if(recent.containsKey(key)){
                store.report(uid,since,at,"已跳过重复微信通知")
                return
            }
            if(store.pending>=40){store.report(uid,since,at,"消息过多，有通知未处理");return}
            recent[key]=now
            recent[pairKey+summary]=now
            store.pending++
        }
        worker.execute{
            try{
                if(store.owner()==uid&&store.settings.getLong("since",0)==since&&allowed(store.ctx)){
                    store.report(uid,since,at,"本机正在整理")
                    val result=Detector.run(store.ctx,text,Instant.ofEpochMilli(sent?:at).atZone(Detector.zone).toLocalDate(),true)
                    store.saveDrafts(uid,since,at,result,origin)
                }
            }catch(_:Exception){
                synchronized(store){recent.remove(key);recent.remove(pairKey+summary)}
                store.report(uid,since,at,"一条通知未能处理")
            }finally{synchronized(store){store.pending--}}
        }
    }
}

// Android normally binds listeners itself. Ask again after an in-place update if still authorised.
class WeChatUpgradeReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action==Intent.ACTION_MY_PACKAGE_REPLACED)WeChatNotifications.recover(context)
    }
}

@Suppress("DEPRECATION")
internal fun notificationRecord(n:Notification,at:Long,skip:(String)->Unit={}):Pair<String,JSONObject>?{
    val e=n.extras?:return null
    val bundles=e.getParcelableArray(Notification.EXTRA_MESSAGES)
    val msg=bundles?.filterIsInstance<Bundle>()?.lastOrNull()
    val message=if(Build.VERSION.SDK_INT>=30&&bundles!=null)
        Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles).lastOrNull() else null
    val sender=message?.sender?.toString()?:msg?.getCharSequence("sender")?.toString()
        ?:if(Build.VERSION.SDK_INT>=28)(msg?.get("sender_person") as? android.app.Person)?.name?.toString() else null
    // MessagingStyle uses no sender for the user's own replies. Never turn these into incoming tasks.
    if(msg!=null&&sender.isNullOrBlank()){skip("无对方署名，已跳过可能的本人回复");return null}
    val lines=e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
    val raw=sequenceOf(message?.text,msg?.getCharSequence("text"),
        e.getCharSequence(Notification.EXTRA_BIG_TEXT),lines?.lastOrNull{!it.isNullOrBlank()},
        e.getCharSequence(Notification.EXTRA_TEXT)).firstOrNull{!it.isNullOrBlank()}
    val text=raw?.toString()?.trim()?.take(5000)?.replaceFirst(Regex("^\\[\\d+条\\]\\s*"),"").orEmpty()
    if(Regex("验证码|校验码|动态码|登录码|verification code",RegexOption.IGNORE_CASE).containsMatchIn(text)){
        skip("已跳过敏感通知");return null
    }
    if(text.isBlank() || Regex("^(\\[.{1,12}\\]|(你|您)?(收到|有)(了)?(一|\\d+)条新?消息[。！]?|微信|新消息|收到新消息|通知内容已隐藏|\\d+条新?消息|\\d+个联系人.*条消息)$").matches(text)){
        skip("通知仅含提醒或没有可读正文，请检查微信通知详情");return null
    }
    val title=e.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.take(80).orEmpty()
    val conversation=e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()?.take(80).orEmpty()
    val group=when{
        Build.VERSION.SDK_INT>=28&&e.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)->e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        conversation.isNotBlank()&&conversation!=sender->true
        else->null
    }
    val sent=(message?.timestamp?:msg?.getLong("time")?:0L).takeIf{it in 1L..(at+60000)}
    val origin=JSONObject().put("kind",when(group){true->"群聊";false->"私聊";null->"微信"})
        .put("sender",sender?.trim()?.take(80)).put("title",title)
        .put("group",if(group==true)conversation.ifBlank{title}else "")
        .put("sent",sent).put("excerpt",text.take(500))
    return text to origin
}
