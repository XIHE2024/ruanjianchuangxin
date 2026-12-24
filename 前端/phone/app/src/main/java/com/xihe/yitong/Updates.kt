package com.xihe.yitong

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

/** The only network client. No caller-supplied URLs, user data, cookies or credentials. */
object Updates {
    private const val project="XIHE2024/ruanjianchuangxin"
    private const val autoInterval=12L*60*60*1000
    private const val modelHash="ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a"
    private const val identity="c54d9ca52aba9e6d5bcebf492eaddfd64dc63608b1fa60c7fc35eb4fe1ca495f"
    private val marker=Regex("<!-- yitong1 ([A-Za-z0-9+/=]+) ([A-Za-z0-9+/=]+) -->")
    private val worker=Executors.newSingleThreadExecutor()
    private val running=AtomicBoolean(false)
    @Volatile private var message=""
    @Volatile private var percent=-1
    @Volatile private var active=""
    @Volatile private var checked=""
    @Volatile private var bundled:Boolean?=null
    private fun prefs(c:Context)=c.getSharedPreferences("releases",Context.MODE_PRIVATE)
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun sha(f:File):String {
        val hash=MessageDigest.getInstance("SHA-256")
        f.inputStream().buffered().use { stream->
            val buffer=ByteArray(131072)
            while(true){
                val n=stream.read(buffer)
                if(n<0)break
                hash.update(buffer,0,n)
            }
        }
        return hex(hash.digest())
    }
    @Suppress("DEPRECATION")
    private fun cert(info:PackageInfo):ByteArray{
        val list=if(Build.VERSION.SDK_INT>=28) info.signingInfo!!.apkContentsSigners else info.signatures!!
        return list.single().toByteArray().also{
            require(hex(MessageDigest.getInstance("SHA-256").digest(it))==identity)
        }
    }
    @Suppress("DEPRECATION")
    private fun flags()=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    private fun installed(c:Context)=c.packageManager.getPackageInfo(c.packageName,flags())
    @Suppress("DEPRECATION")
    private fun version(p:PackageInfo)=if(Build.VERSION.SDK_INT>=28)p.longVersionCode else p.versionCode.toLong()
    private fun signed(c:Context,body:String):JSONObject {
        val m=marker.find(body)?:error("Missing signature")
        val bytes=Base64.decode(m.groupValues[1],Base64.DEFAULT)
        val key=CertificateFactory.getInstance("X.509").generateCertificate(cert(installed(c)).inputStream()).publicKey
        val verifier=Signature.getInstance("SHA256withRSA")
        verifier.initVerify(key)
        verifier.update(bytes)
        require(verifier.verify(Base64.decode(m.groupValues[2],Base64.DEFAULT)))
        val item=JSONObject(String(bytes,Charsets.UTF_8))
        val kind=item.getString("kind")
        val v=item.getString("version")
        require(kind=="app"||kind=="model")
        require(v.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))&&item.getInt("code")>0)
        require(item.getString("package")==c.packageName && item.getInt("engine")==1)
        require(item.getString("tag")=="yitong-$kind-v$v")
        require(item.getString("name")==if(kind=="app")"Yitong-$v.apk" else "Yitong-Qwen3-$v.gguf")
        require(item.getString("sha256").matches(Regex("[a-f0-9]{64}")))
        require(item.getLong("size") in 1L..(if(kind=="app")167772160L else 1073741824L))
        return item
    }

    private fun embedded(c:Context):Boolean=bundled?:c.assets.list("")!!.contains("qwen.gguf").also{bundled=it}
    private fun modelFile(c:Context,n:Int)=File(c.noBackupFilesDir,"qwen3-06b-v$n.gguf")
    private fun modelCode(c:Context):Int{
        val p=prefs(c)
        val code=p.getInt("modelCode",1)
        val f=modelFile(c,code)
        return if(f.isFile&&f.length()==p.getLong("modelSize",396705472L))code
            else if(code==1&&embedded(c))1 else 0
    }
    fun hasModel(c:Context)=modelCode(c)>0
    // Called under the Detector lock. An old 1.0 file is checked once per process before inference.
    fun localModel(c:Context):File?{
        val code=modelCode(c)
        if(code==0)return null
        val file=modelFile(c,code)
        val hash=prefs(c).getString("modelHash",modelHash)!!
        if(checked==hash&&file.exists())return file
        if(!file.exists()||sha(file)!=hash){
            if(code!=1||!embedded(c)){
                file.delete()
                return null
            }
            val part=File(c.noBackupFilesDir,"seed.part")
            c.assets.open("qwen.gguf").use{src->part.outputStream().use{src.copyTo(it,262144)}}
            require(sha(part)==modelHash&&part.renameTo(file))
        }
        checked=hash
        return file
    }
    private fun wifi(c:Context):Boolean{
        val cm=c.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true&&!cm.isActiveNetworkMetered
    }
    private fun <T> get(start:String,read:(InputStream)->T):T{
        var url=URL(start)
        repeat(6){
            require(url.protocol=="https" && url.port in listOf(-1,443) && url.userInfo==null)
            require(url.host in setOf("api.github.com","github.com","release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com"))
            val con=url.openConnection() as HttpsURLConnection
            try{
                con.instanceFollowRedirects=false
                con.connectTimeout=14000;con.readTimeout=45000
                con.useCaches=false
                con.setRequestProperty("User-Agent","Yitong-Android-Updates")
                when(con.responseCode){
                    200->return con.inputStream.use(read)
                    301,302,303,307,308->url=URL(url,con.getHeaderField("Location"))
                    403,429->throw Problem("更新服务暂时限流，请稍后再查")
                    else->throw IOException()
                }
            }finally{con.disconnect()}
        }
        throw IOException()
    }
    private fun scan(c:Context){
        message="正在检查新版本"
        val feed=get("https://api.github.com/repos/$project/releases?per_page=50"){input->
            val buf=java.io.ByteArrayOutputStream()
            val bytes=ByteArray(16384)
            while(true){
                val n=input.read(bytes)
                if(n<0)break
                require(buf.size()+n<=2_000_000)
                buf.write(bytes,0,n)
            }
            JSONArray(buf.toString("UTF-8"))
        }
        val best=mutableMapOf<String,JSONObject>()
        val history=JSONArray()
        var invalid=false
        for(i in 0 until feed.length()){
            val release=feed.getJSONObject(i)
            if(release.optBoolean("draft")||release.optBoolean("prerelease")||!release.optString("tag_name").startsWith("yitong-"))continue
            val item=try{signed(c,release.optString("body"))}catch(_:Exception){invalid=true;continue}
            if(item.getString("tag")!=release.optString("tag_name"))continue
            val assets=release.getJSONArray("assets")
            if((0 until assets.length()).none { val a=assets.getJSONObject(it)
                a.optString("name")==item.getString("name")&&a.optLong("size")==item.getLong("size")&&a.optString("state")=="uploaded" })continue
            val kind=item.getString("kind")
            if(item.getInt("code")>(best[kind]?.getInt("code")?:0))best[kind]=item
            if(history.length()<10)history.put(item)
        }
        if(invalid&&best.isEmpty())throw Problem("未找到签名有效的版本，已拒绝更新")
        val p=prefs(c)
        val change=p.edit()
        for((kind,item)in best){
            val old=latest(c,kind)
            if(old==null||item.getLong("code")>old.getLong("code"))change.putString(kind,item.toString())
        }
        change.putString("history",history.toString()).putLong("last",System.currentTimeMillis()).apply()
        message=when{
            invalid->"已跳过未通过验证的版本"
            best.isEmpty()->"暂无公开的稳定版本"
            available(c,"app")||available(c,"model")->"有可用更新"
            else->"已是最新版本"
        }
    }
    private fun latest(c:Context,kind:String)=prefs(c).getString(kind,null)?.let{JSONObject(it)}
    private fun available(c:Context,kind:String):Boolean{
        val code=latest(c,kind)?.getLong("code")?:return false
        return code>if(kind=="app")version(installed(c)) else modelCode(c).toLong()
    }
    private fun apk(c:Context,item:JSONObject)=File(c.cacheDir,"yitong-"+item.getLong("code")+".apk")
    private fun verifyApk(c:Context,f:File,item:JSONObject){
        require(f.length()==item.getLong("size")&&sha(f)==item.getString("sha256"))
        val info=c.packageManager.getPackageArchiveInfo(f.absolutePath,flags())?:error("APK")
        require(info.packageName==c.packageName&&version(info)==item.getLong("code")&&info.versionName==item.getString("version"))
        require(version(info)>version(installed(c))&&cert(info).contentEquals(cert(installed(c))))
    }
    private fun download(c:Context,kind:String,auto:Boolean){
        val item=latest(c,kind)?:throw Problem("请先检查更新")
        if(!available(c,kind))return
        active=kind
        val size=item.getLong("size")
        val temp=File(c.noBackupFilesDir,"download.part")
        temp.delete()
        if(temp.parentFile!!.usableSpace<size+64000000L)throw Problem("存储空间不足，请腾出空间后再试")
        val url="https://github.com/$project/releases/download/"+item.getString("tag")+"/"+item.getString("name")
        message=if(kind=="app")"正在下载应用" else "正在下载 Qwen"
        try{
            get(url){stream->
                temp.outputStream().buffered().use{out->
                    val buffer=ByteArray(131072)
                    var total=0L
                    while(true){
                        val n=stream.read(buffer)
                        if(n<0)break
                        total+=n
                        require(total<=size)
                        out.write(buffer,0,n)
                        val next=(total*100/size).toInt()
                        if(auto&&next!=percent&&(!wifi(c)||!prefs(c).getBoolean("wifi",false)))throw Problem("自动下载已停止")
                        percent=next
                    }
                }
            }
            message="正在校验完整性和签名"
            require(temp.length()==size&&sha(temp)==item.getString("sha256"))
            if(kind=="app"){
                val final=apk(c,item)
                val candidate=File(c.cacheDir,"candidate.apk")
                require(temp.renameTo(candidate))
                try{
                    verifyApk(c,candidate,item)
                    require(candidate.renameTo(final))
                }finally{candidate.delete()}
                message="校验通过，请确认安装"
            }else{
                message="模型试运行中"
                synchronized(Detector){
                    val old=prefs(c).getInt("modelCode",1)
                    val rev=item.getInt("code")
                    require(rev>=old)
                    require(Detector.testModel(temp))
                    require(temp.renameTo(modelFile(c,rev)))
                    require(prefs(c).edit().putInt("modelCode",rev).putLong("modelSize",size)
                        .putString("modelVersion",item.getString("version")).putString("modelHash",item.getString("sha256")).commit())
                    checked=item.getString("sha256")
                    Detector.reset()
                    if(rev!=old)modelFile(c,old).delete()
                }
                message="已启用新模型"
            }
        }finally{temp.delete()}
    }

    private fun enqueue(job:String,block:()->Unit){
        if(!running.compareAndSet(false,true))return
        active=job
        worker.execute{
            try{block()}
            catch(e:Problem){message=e.msg}
            catch(_:IOException){message="无法连接 GitHub 或写入文件，请检查网络与存储后重试"}
            catch(_:Exception){message="更新校验失败，未安装此版本"}
            catch(_:LinkageError){message="模型运行环境不兼容，已保留原版本"}
            finally{active="";percent=-1;running.set(false)}
        }
    }
    fun foreground(c:Context){
        if(c.packageName.endsWith(".preview"))return
        val p=prefs(c)
        if(!p.getBoolean("auto",true)||System.currentTimeMillis()-p.getLong("attempt",0)<autoInterval)return
        enqueue("check"){
            p.edit().putLong("attempt",System.currentTimeMillis()).apply()
            scan(c)
            if(p.getBoolean("wifi",false)&&wifi(c)&&available(c,"app")&&!apk(c,latest(c,"app")!!).exists())download(c,"app",true)
        }
    }
    fun action(c:Context,method:String,b:JSONObject):JSONObject{
        val preview=c.packageName.endsWith(".preview")
        if(preview&&method!="status")throw Problem("预览版不连接更新服务")
        val p=prefs(c)
        when(method){
            "check"->enqueue("check"){scan(c)}
            "download"->{
                val kind=b.getString("kind")
                require(kind=="app"||kind=="model")
                enqueue(kind){download(c,kind,false)}
            }
            "options"->p.edit().putBoolean("auto",b.getBoolean("auto")).putBoolean("wifi",b.getBoolean("wifi")).apply()
            "status"->Unit
            else->throw Problem("未知操作")
        }
        val app=latest(c,"app")
        val current=installed(c)
        return JSONObject().put("version",current.versionName).put("code",version(current)).put("preview",preview)
            .put("modelVersion",if(hasModel(c))p.getString("modelVersion","1.0.0") else "")
            .put("app",app).put("model",latest(c,"model"))
            .put("appNew",available(c,"app")).put("modelNew",available(c,"model"))
            .put("history",JSONArray(p.getString("history","[]")))
            .put("ready",app!=null&&available(c,"app")&&apk(c,app).length()==app.getLong("size"))
            .put("auto",p.getBoolean("auto",true)).put("wifi",p.getBoolean("wifi",false))
            .put("busy",running.get()).put("active",active).put("percent",percent)
            .put("last",p.getLong("last",0)).put("message",message)
            .put("nextCheck",p.getLong("attempt",0)+autoInterval)
    }
    fun verifyInstall(c:Context):Uri?{
        return try{
            val item=latest(c,"app")?:return null
            val f=apk(c,item)
            message="正在复核安装包"
            verifyApk(c,f,item)
            Uri.parse("content://com.xihe.yitong.update/"+f.name)
        }catch(_:Exception){
            latest(c,"app")?.let{apk(c,it).delete()}
            message="安装包无效，请重新下载"
            null
        }
    }
    fun launch(activity:Activity,uri:Uri){
        try{
            if(!activity.packageManager.canRequestPackageInstalls()){
                message="请允许忆瞳安装更新，返回后再次点安装"
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.packageName)))
            }else{
                message="请在系统页面确认安装"
                activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
        }catch(_:Exception){message="无法打开系统安装器，请检查安装权限"}
    }
}
