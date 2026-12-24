package com.xihe.yitong

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Build
import org.json.JSONObject
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.time.Instant
import java.util.concurrent.Executors
import java.security.MessageDigest

fun allowed(ctx:Context)=ctx.getSystemService(NotificationManager::class.java)
    .isNotificationListenerAccessGranted(ComponentName(ctx,WeChatNotifications::class.java))

class WeChatNotifications:NotificationListenerService(){
    companion object{
        private val worker=Executors.newSingleThreadExecutor()
        private val recent=mutableMapOf<String,Long>()
    }
    override fun onNotificationPosted(sbn:StatusBarNotification){
        if(sbn.packageName!="com.tencent.mm"||sbn.isOngoing)return
        // A malformed notification must not take down the listener.
        try{receive(sbn)}catch(_:RuntimeException){Store.get(this).progress="一条微信通知格式无法读取"}
    }
    private fun receive(sbn:StatusBarNotification){
        val store=Store.get(this)
        val uid=store.owner()
        val since=store.settings.getLong("since",0)
        if(uid==0L||sbn.postTime<since)return
        val at=sbn.postTime
        val (text,origin)=notificationRecord(sbn.notification,at)?:return
        val sent=origin.optLong("sent").takeIf{it>0}
        val now=System.currentTimeMillis()
        val key=MessageDigest.getInstance("SHA-256")
            .digest("$uid:$since:$origin:$text".toByteArray()).contentToString()
        synchronized(store){
            recent.entries.removeAll { now-it.value>120000 }
            if(recent.containsKey(key))return
            if(store.pending>=40){store.progress="消息过多，有通知未处理";return}
            recent[key]=now
            store.pending++
        }
        worker.execute{
            try{
                if(store.owner()==uid&&store.settings.getLong("since",0)==since&&allowed(store.ctx)){
                    store.progress="本机正在整理"
                    val result=Detector.run(store.ctx,text,Instant.ofEpochMilli(sent?:at).atZone(Detector.zone).toLocalDate(),true)
                    store.saveDrafts(uid,since,at,result,origin)
                }
            }catch(_:Exception){store.progress="一条通知未能处理"}
            finally{synchronized(store){store.pending--}}
        }
    }
}

@Suppress("DEPRECATION")
internal fun notificationRecord(n:Notification,at:Long):Pair<String,JSONObject>?{
    if(n.flags and Notification.FLAG_GROUP_SUMMARY!=0)return null
    val e=n.extras?:return null
    val bundles=e.getParcelableArray(Notification.EXTRA_MESSAGES)
    val msg=bundles?.filterIsInstance<Bundle>()?.lastOrNull()
    val message=if(Build.VERSION.SDK_INT>=30&&bundles!=null)
        Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles).lastOrNull() else null
    val sender=message?.sender?.toString()?:msg?.getCharSequence("sender")?.toString()
        ?:if(Build.VERSION.SDK_INT>=28)(msg?.get("sender_person") as? android.app.Person)?.name?.toString() else null
    if(msg!=null&&sender.isNullOrBlank())return null
    val text=(message?.text?:msg?.getCharSequence("text")?:e.getCharSequence(Notification.EXTRA_BIG_TEXT)
        ?:e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull()
        ?:e.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim()?.take(5000)
        ?.replaceFirst(Regex("^\\[\\d+条\\]\\s*"),"")?:return null
    if(text.isBlank()||Regex("验证码|校验码|动态码|登录码|verification code|^\\[.{1,12}\\]$|^(你|您)?(收到|有)(了)?(一|\\d+)条新?消息[。！]?$|^微信$|^新消息$|^通知内容已隐藏$",RegexOption.IGNORE_CASE).containsMatchIn(text))return null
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
