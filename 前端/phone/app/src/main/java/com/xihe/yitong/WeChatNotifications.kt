package com.xihe.yitong

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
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
        val store=Store.get(this)
        val uid=store.owner()
        val since=store.settings.getLong("since",0)
        if(uid==0L||sbn.postTime<since)return
        val n=sbn.notification
        if(n.flags and Notification.FLAG_GROUP_SUMMARY!=0)return
        val e=n.extras?:return
        @Suppress("DEPRECATION")
        val msg=e.getParcelableArray(Notification.EXTRA_MESSAGES)?.filterIsInstance<Bundle>()?.lastOrNull()
        if(msg!=null&&msg.getCharSequence("sender")==null&&!msg.containsKey("sender_person"))return
        val text=(msg?.getCharSequence("text")?:e.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?:e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull()
            ?:e.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim()?.take(5000)
            ?.replaceFirst(Regex("^\\[\\d+条\\]\\s*"),"")?:return
        if(text.isBlank()||Regex("验证码|校验码|动态码|登录码|verification code|^\\[.{1,12}\\]$|^(你|您)?(收到|有)(了)?(一|\\d+)条新?消息[。！]?$|^微信$|^新消息$|^通知内容已隐藏$",RegexOption.IGNORE_CASE).containsMatchIn(text))return
        val now=System.currentTimeMillis()
        val at=sbn.postTime
        val key=MessageDigest.getInstance("SHA-256").digest("$uid:$text".toByteArray()).contentToString()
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
                    val result=Detector.run(store.ctx,text,Instant.ofEpochMilli(at).atZone(Detector.zone).toLocalDate(),true)
                    store.saveDrafts(uid,since,at,result)
                }
            }catch(_:Exception){store.progress="一条通知未能处理"}
            finally{synchronized(store){store.pending--}}
        }
    }
}
