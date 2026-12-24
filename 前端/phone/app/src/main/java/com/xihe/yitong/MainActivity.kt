package com.xihe.yitong

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.*
import android.widget.FrameLayout
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

private const val ROOT="https://appassets.androidplatform.net/"
class MainActivity: Activity(){
    private lateinit var web: WebView
    private var chooser:ValueCallback<Array<Uri>>?=null
    private var loaded=false
    private var share:String?=null
    private val pool=Executors.newFixedThreadPool(3)
    private val store by lazy { Store.get(applicationContext) }
    private val session=Session()

    inner class Bridge {
        @JavascriptInterface fun permission()=allowed(applicationContext)
        @JavascriptInterface fun linked()=store.owner()!=0L && store.owner()==session.owner
        @JavascriptInterface fun requestAccess()=runOnUiThread {
            if(web.url==ROOT) startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        @JavascriptInterface fun appSettings()=runOnUiThread {
            if(web.url==ROOT && session.owner!=0L){
                try{startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}
                catch(_:android.content.ActivityNotFoundException){startActivity(Intent(Settings.ACTION_SETTINGS))}
            }
        }
        @JavascriptInterface fun installUpdate() {
            if(session.owner==0L)return
            pool.execute {
                val install=Updates.verifyInstall(applicationContext) ?: return@execute
                runOnUiThread {
                    if(!isDestroyed && web.url==ROOT && session.owner!=0L) Updates.launch(this@MainActivity,install)
                }
            }
        }
        @JavascriptInterface fun link(ignored:String?) {}
        @JavascriptInterface fun unlink() {}
        @JavascriptInterface fun call(id:Int,path:String,method:String,json:String,token:String){
            pool.execute {
                val value=try { store.handle(session,token,path,method,JSONObject(json)) }
                catch(e:Problem){ JSONObject().put("error",e.message).put("expired",e.expired) }
                catch(e:Exception){ JSONObject().put("error","处理未完成，请检查文件和手机剩余空间后重试") }
                runOnUiThread {
                    if(!isDestroyed && web.url==ROOT)
                        web.evaluateJavascript("window.ytReply($id,JSON.parse("+JSONObject.quote(value.toString())+"))",null)
                }
            }
        }
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val root=FrameLayout(this)
        root.setBackgroundColor(0xffd8e9ff.toInt())
        setContentView(root)
        root.setOnApplyWindowInsetsListener { v,i ->
            v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom)
            i
        }
        web=WebView(this)
        root.addView(web,FrameLayout.LayoutParams(-1,-1))
        with(web.settings){
            javaScriptEnabled=true
            domStorageEnabled=true
            allowFileAccess=false
            allowContentAccess=false
            blockNetworkLoads=true
            cacheMode=WebSettings.LOAD_NO_CACHE
            setGeolocationEnabled(false)
        }
        val bridge=Bridge()
        web.addJavascriptInterface(bridge,"YitongPhone")
        web.addJavascriptInterface(bridge,"YitongWechat")
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest)=true
            override fun shouldInterceptRequest(v:WebView,r:WebResourceRequest):WebResourceResponse {
                val name=r.url.toString().removePrefix(ROOT).ifEmpty{"index.html"}
                val mime=when(name.substringAfterLast('.')){
                    "html"->"text/html";"js"->"application/javascript";"css"->"text/css"
                    "png"->"image/png";"svg"->"image/svg+xml";else->"application/octet-stream"
                }
                if(r.url.toString().startsWith(ROOT)&&!name.contains("..")&&name.matches(Regex("[a-zA-Z0-9_./-]+"))){
                    try{
                        val policy="default-src 'none';script-src 'self';style-src 'self' 'unsafe-inline';img-src 'self' data: blob:;media-src blob:;frame-src 'none';form-action 'none';base-uri 'none'"
                        return WebResourceResponse(mime,"UTF-8",200,"OK",mapOf("Content-Security-Policy" to policy),assets.open("web/$name"))
                    }catch(_:Exception){}
                }
                return WebResourceResponse("text/plain","utf-8",404,"Not Found",emptyMap(),ByteArrayInputStream(ByteArray(0)))
            }
            override fun onPageFinished(v:WebView,url:String){ if(url==ROOT){loaded=true;deliver()} }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onShowFileChooser(v:WebView,cb:ValueCallback<Array<Uri>>,p:FileChooserParams):Boolean{
                if(v.url!=ROOT)return false
                chooser?.onReceiveValue(null)
                chooser=cb
                val get=Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
                    .putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/*","video/*","text/plain"))
                startActivityForResult(get,12)
                return true
            }
        }
        receive(intent)
        web.loadUrl(ROOT)
    }
    @Deprecated("WebView handles settings navigation")
    override fun onBackPressed(){
        if(!loaded){super.onBackPressed();return}
        web.evaluateJavascript("window.ytSettingsBack ? window.ytSettingsBack() : !!window.ytPageBack && window.ytPageBack()"){
            if(it!="true"&&!isDestroyed&&!isFinishing)super.onBackPressed()
        }
    }
    override fun onResume(){
        super.onResume()
        Updates.foreground(applicationContext)
        WeChatNotifications.recover(applicationContext,1000L)
    }
    override fun onActivityResult(code:Int,status:Int,data:Intent?){
        super.onActivityResult(code,status,data)
        if(code!=12)return
        val files=mutableListOf<Uri>()
        if(status==RESULT_OK){
            data?.data?.let { files.add(it) }
            data?.clipData?.let{clip-> for(i in 0 until minOf(6,clip.itemCount))clip.getItemAt(i).uri?.let{ files.add(it) } }
        }
        chooser?.onReceiveValue(files.filter{it.scheme=="content"}.distinct().take(6).toTypedArray())
        chooser=null
    }
    override fun onNewIntent(input:Intent){super.onNewIntent(input);receive(input)}
    private fun receive(input:Intent){
        if(input.action==Intent.ACTION_SEND&&input.type=="text/plain"){
            share=input.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(5000)
            deliver()
        }
    }
    private fun deliver(){
        if(!loaded||web.url!=ROOT)return
        val text=share?:return
        share=null
        web.evaluateJavascript("window.yitongReceive("+JSONObject.quote(text)+")",null)
    }
    override fun onDestroy(){
        chooser?.onReceiveValue(null)
        pool.shutdown()
        web.destroy()
        super.onDestroy()
    }
}
