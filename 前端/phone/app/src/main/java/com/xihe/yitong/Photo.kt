package com.xihe.yitong

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.nio.FloatBuffer
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

/** PP-OCRv4. Group detector components into horizontal text lines, then decode CTC labels. */
object Photo {
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private fun model(ctx:Context,id:String):OrtSession {
        return OrtSession.SessionOptions().use { opt->
            opt.setIntraOpNumThreads(2)
            opt.setInterOpNumThreads(1)
            ctx.assets.open("ch_PP-OCRv4_"+id+"_infer.onnx").use{env.createSession(it.readBytes(),opt)}
        }
    }
    private fun pixels(b:Bitmap,w:Int,h:Int,det:Boolean):FloatArray{
        val image=Bitmap.createScaledBitmap(b,w,h,true)
        val area=w*h
        val rgb=IntArray(area)
        image.getPixels(rgb,0,w,0,0,w,h)
        if(image!==b)image.recycle()
        val values=FloatArray(area*3)
        val avg=floatArrayOf(.485f,.456f,.406f)
        val sd=floatArrayOf(.229f,.224f,.225f)
        for(c in 0..2) for(i in rgb.indices){
            val v=((rgb[i] shr (8*c)) and 255)/255f
            values[c*area+i]=if(det)(v-avg[c])/sd[c] else v*2-1
        }
        return values
    }
    private fun run(s:OrtSession,b:Bitmap,w:Int,h:Int,det:Boolean):FloatArray{
        val input=pixels(b,w,h,det)
        OnnxTensor.createTensor(env,FloatBuffer.wrap(input),longArrayOf(1,3,h.toLong(),w.toLong())).use { tensor->
            s.run(mapOf(s.inputNames.first() to tensor)).use{out->
                val buffer=(out[0] as OnnxTensor).floatBuffer
                return FloatArray(buffer.remaining()).also { buffer.get(it) }
            }
        }
    }
    private fun boxes(v:FloatArray,w:Int,h:Int):List<IntArray>{
        val result=mutableListOf<IntArray>()
        val q=IntArray(w*h)
        for(i in v.indices){
            if(v[i]<.38f)continue
            var head=0;var tail=1;q[0]=i;v[i]=0f
            var l=w;var t=h;var r=0;var b=0
            while(head<tail){
                val j=q[head++];val x=j%w;val y=j/w
                l=min(l,x);r=max(r,x);b=max(b,y);t=min(t,y)
                for(yy in max(0,y-1)..min(h-1,y+1)) for(xx in max(0,x-2)..min(w-1,x+2)){
                    val k=yy*w+xx
                    if(v[k]>=.38f){q[tail++]=k;v[k]=0f}
                }
            }
            if(tail<16||b-t<2||r-l<4)continue
            val pad=max(2,((b-t)*.67).roundToInt())
            result.add(intArrayOf(max(0,l-pad),max(0,t-pad),min(w,r+pad+1),min(h,b+pad+1)))
        }
        return result.sortedBy{it[1]*w+it[0]}.take(48)
    }
    @Synchronized fun scan(ctx:Context,bytes:ByteArray):JSONObject{
        val src=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:throw Problem("无法读取照片")
        val scale=736.0/max(src.width,src.height)
        val w=max(1,(src.width*scale/32).roundToInt())*32
        val h=max(1,(src.height*scale/32).roundToInt())*32
        val lines=JSONArray()
        try{
            val regions=model(ctx,"det").use{boxes(run(it,src,w,h,true),w,h)}
            if(regions.isNotEmpty())model(ctx,"rec").use{rec->
                val alphabet=listOf("")+rec.metadata.customMetadata.getValue("character").trimEnd('\n').split("\n")+listOf(" ")
                for(region in regions){
                    val x=region[0]*src.width/w;val y=region[1]*src.height/h
                    val width=max(1,region[2]*src.width/w-x);val height=max(1,region[3]*src.height/h-y)
                    val crop=Bitmap.createBitmap(src,x,y,width,height)
                    val probs=run(rec,crop,(48*width/height).coerceIn(32,960),48,false)
                    if(crop!==src)crop.recycle()
                    val k=alphabet.size
                    if(probs.size%k!=0)continue
                    var last=0;var sum=0f;var count=0
                    val text=StringBuilder()
                    for(i in probs.indices step k){
                        var best=0
                        for(j in 1 until k)if(probs[i+j]>probs[i+best])best=j
                        if(best!=0&&best!=last){
                            text.append(alphabet[best]);count++;sum+=probs[i+best]
                        }
                        last=best
                    }
                    if(count>0&&sum/count>.55f)lines.put(text.toString())
                }
            }
        }finally{src.recycle()}
        return JSONObject().put("lines",lines).put("tags",JSONArray())
    }
}
