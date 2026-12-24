package com.xihe.yitong

import android.content.Context
import com.xihe.yitong.data.TaskSentenceParser
import com.xihe.yitong.data.inZone
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object Detector {
    val zone=ZoneId.of("Asia/Shanghai")
    @Volatile var label="Qwen 本机"
    @Volatile var failed=false
    private external fun score(path:String,input:ByteArray):Float
    private external fun drop()
    private val loaded by lazy { System.loadLibrary("yitong");true }
    private val cleanup=Executors.newSingleThreadScheduledExecutor()
    private var last=0L
    @Synchronized fun testModel(file:File):Boolean{
        if(!loaded)return false
        drop()
        return try{score(file.absolutePath,"测试".toByteArray()) in 0f..1f}finally{drop()}
    }
    @Synchronized fun reset(){
        if(last!=0L)drop()
        last=0L
        failed=false
        label="Qwen 本机"
    }
    private val action=Regex("请|记得|记一下|麻烦|务必|提交|上交|交报告|交项目|开会|组会|班会|集合|签到|考试|报名|答辩|参加|开例会|取件|取快递|提醒|面试|帮我|截止|别忘|安排|聚餐|约饭|报到|上课|开题|缴费|打电话|发给|买|预订|预约|吃饭|见面|打印|复诊")
    private val skip=Regex("^(好[的啊呀]?|行|哈哈+|嗯+|收到|谢谢你?|不客气|辛苦了|早安|晚安|OK|没问题|知道了)[!！。~]*$",RegexOption.IGNORE_CASE)
    private val prefix=Regex("^(请问|麻烦你|请你|请|记得|你记得|别忘了|务必|提醒你|帮我|同学们|各位同学|大家|我要|我得|你需要|需要你|你要|请大家|[，,\\s])+")
    private fun classify(ctx:Context,text:String,incoming:Boolean):Float{
        return try {
            val model=Updates.localModel(ctx)?:return -1f
            label="Qwen 分析中"
            check(loaded)
            val role=if(incoming)"收到的微信中你指收件人，我指发件人。" else "提取日程或行动。"
            val body=text.take(170).replace('<','＜').replace('>','＞')
            val prompt="<|im_start|>system\n判断是否需要用户做事或参加活动。"+role+
                "有任务输出1，闲聊、取消、仅他人安排输出0。只输出数字。<|im_end|>\n"+
                "<|im_start|>user\n"+body+" /no_think<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"
            val p=score(model.absolutePath,prompt.toByteArray())
            check(p in 0f..1f)
            failed=false
            last=System.nanoTime()
            val stamp=last
            cleanup.schedule({ synchronized(this){ if(stamp==last)drop() } },35,TimeUnit.SECONDS)
            label="Qwen 离线可用"
            p
        } catch(_:LinkageError){ -1f } catch(_:Exception){ -1f }
    }

    @Synchronized fun run(ctx:Context,input:String,day:LocalDate,incoming:Boolean):JSONObject {
        val text=input.trim().take(5000)
        val results=JSONArray()
        val warnings=JSONArray()
        val parts=TaskSentenceParser.parse(text,day,zone).filter{it.sourceText.isNotBlank()}
        if(parts.size>8)warnings.put("仅分析前 8 段内容，较长消息请分批整理。")
        for(part in parts.take(8)){
            if(results.length()>=3)break
            val raw=part.sourceText.trim()
            if(skip.matches(raw))continue
            val probability=classify(ctx,raw,incoming)
            if(probability<0){
                failed=true
                label="本地规则模式"
                if(warnings.length()==0)warnings.put("本次使用本机规则提取，请在设置中检查 Qwen 模型。")
            }
            val explicit=action.containsMatchIn(raw)||part.scheduledAt!=null
            val cancelled=Regex("取消|不用了|不用去|不必|已完成|无需|别来").containsMatchIn(raw)
            val other=incoming&&Regex("^我(明天|今天|后天|要|会|去|来|准备|已经|刚|打算|[早晚])").containsMatchIn(raw)&&!Regex("你|您|大家|一起").containsMatchIn(raw)
            if(cancelled||other||(!explicit&&probability<0.72f))continue
            var title=part.title.trim().replaceFirst(prefix,"").trim()
            if(title.isEmpty())title=raw
            val hint=JSONObject()
            if(part.scheduledAt==null){
                val extra=TaskSentenceParser.parse(raw+" 23:59",day,zone).firstOrNull()?.scheduledAt?.inZone(zone)
                hint.put("day",(extra?.toLocalDate()?:day).toString())
            }
            val item=JSONObject().put("engine",if(probability<0)"本机规则" else "Qwen + 本机规则").put("title",title.take(120)).put("detail",part.detail.take(350))
                .put("location",part.location.take(160)).put("assignee","unknown")
                .put("commitment",if(Regex("可能|也许|待定|考虑|商量").containsMatchIn(raw))"tentative" else "explicit")
                .put("hint",hint).put("evidence",JSONArray().put(JSONObject().put("quote",raw.take(160))))
            part.scheduledAt?.let{item.put("starts_at",it.inZone(zone).toOffsetDateTime().toString())}
            if(part.rescheduled){
                item.put("rescheduled",true)
                part.previousAt?.let{item.put("previousAt",it.inZone(zone).toOffsetDateTime().toString())}
                item.put("commitment","tentative")
            }
            results.put(item)
        }
        return JSONObject().put("drafts",results).put("warnings",warnings)
            .put("hint",results.optJSONObject(0)?.optJSONObject("hint")?:JSONObject())
    }
}
