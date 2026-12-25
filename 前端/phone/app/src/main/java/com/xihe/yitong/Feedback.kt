package com.xihe.yitong

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.Proxy
import java.security.*
import java.security.cert.CertificateFactory
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.net.ssl.*

object Feedback {
    @Synchronized private fun handle(ctx:Context,user:Long):String {
        val prefs=ctx.getSharedPreferences("feedback",Context.MODE_PRIVATE)
        val key="identity-$user"
        return prefs.getString(key,null) ?: UUID.randomUUID().toString().also {
            if(!prefs.edit().putString(key,it).commit())throw Problem("无法保存反馈编号")
        }
    }

    fun info(ctx:Context,user:Long)=JSONObject().put("handle",handle(ctx,user))
        .put("version",ctx.packageManager.getPackageInfo(ctx.packageName,0).versionName)
        .put("device",(Build.MANUFACTURER+" "+Build.MODEL+" · Android "+Build.VERSION.RELEASE).take(120))

    fun pack(ctx:Context,user:Long,name:String,b:JSONObject):ByteArray {
        if(!b.optBoolean("consent"))throw Problem("请确认要分享的内容")
        val kind=b.getString("category")
        if(kind !in listOf("功能异常","功能建议","体验反馈","其他","用户登记"))throw Problem("请选择反馈类型")
        val note=b.optString("note").trim()
        val contact=b.optString("contact").trim()
        val files=b.getJSONArray("images")
        if(note.length>1500||contact.length>100||files.length()>3)throw Problem("内容超出限制")
        if(kind=="用户登记"){
            if(!b.optBoolean("named")||files.length()!=0||note.isNotEmpty())throw Problem("请确认登记信息")
        }else if(note.isEmpty())throw Problem("请填写反馈内容")
        val id=UUID.fromString(b.getString("id"))
        val record=info(ctx,user).put("id",id.toString()).put("created",System.currentTimeMillis())
            .put("category",kind).put("note",note).put("contact",contact)
            .put("name",if(b.optBoolean("named"))name else "")
        if(!b.optBoolean("device"))record.remove("device")
        val images=JSONArray()
        for(i in 0 until files.length()){
            val image=files.getString(i)
            if(image.length>1100000||!image.startsWith("/9j/"))throw Problem("截图过大或格式不支持")
            images.put(image)
        }
        val bytes=record.put("images",images).toString().toByteArray()
        val pub=ctx.assets.open("feedback-box.der").use {
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(it.readBytes()))
        }
        val key=KeyGenerator.getInstance("AES").apply{init(256)}.generateKey()
        val rsa=Cipher.getInstance("RSA/ECB/OAEPPadding")
        rsa.init(Cipher.ENCRYPT_MODE,pub,OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT))
        val aes=Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.ENCRYPT_MODE,key)
        val header="YTF1".toByteArray()
        aes.updateAAD(header)
        check(aes.iv.size==12)
        return (header+rsa.doFinal(key.encoded)+aes.iv+aes.doFinal(bytes)).also{
            if(it.size>3800000)throw Problem("截图过大，请减小尺寸再试")
        }
    }

    fun upload(ctx:Context,invite:String,bytes:ByteArray):JSONObject {
        val parts=invite.trim().split("#")
        val ip=parts.first().split(".").map{it.toIntOrNull() ?: -1}
        if(parts.size!=2||!parts[1].matches(Regex("[0-9]{8}"))||ip.size!=4||ip.any{it !in 0..255}||
            !(ip[0]==10||ip[0]==192&&ip[1]==168||ip[0]==172&&ip[1] in 16..31))
            throw Problem("请粘贴电脑控制台显示的完整连接码")
        val host=ip.joinToString(".")
        val root=ctx.assets.open("feedback-ca.pem").use{CertificateFactory.getInstance("X.509").generateCertificate(it)}
        val store=KeyStore.getInstance(KeyStore.getDefaultType()).apply{load(null);setCertificateEntry("feedback",root)}
        val trust=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply{init(store)}
        val tls=SSLContext.getInstance("TLS").apply{init(null,trust.trustManagers,null)}
        val c=URL("https://$host:17411/ingest").openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try {
            c.sslSocketFactory=tls.socketFactory
            c.instanceFollowRedirects=false
            c.connectTimeout=6000;c.readTimeout=16000
            c.requestMethod="POST";c.doOutput=true
            c.setRequestProperty("X-Invite",parts[1])
            c.setRequestProperty("Content-Type","application/octet-stream")
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use{it.write(bytes)}
            return when(c.responseCode){
                200->JSONObject().put("received",true)
                403->throw Problem("连接码过期或不正确，请向管理员索取新码")
                429->throw Problem("提交太频繁，请稍后重试")
                else->throw Problem("接收端未确认，请检查连接码或导出加密包")
            }
        } catch(_:SSLException){throw Problem("无法验证接收电脑的身份，请核对连接码和手机时间")}
          catch(_:java.io.IOException){throw Problem("未收到确认，请检查同一网络与电脑接收状态，或导出加密包")}
        finally{c.disconnect()}
    }
}
