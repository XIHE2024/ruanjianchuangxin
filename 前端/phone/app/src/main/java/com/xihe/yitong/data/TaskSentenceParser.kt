package com.xihe.yitong.data

import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId

data class TaskDraft(
    val sourceText: String,
    val title: String,
    val location: String,
    val scheduledAt: Long?,
    val timeHint: String = "",
    val detail: String = "",
    val selected: Boolean = true,
    val rescheduled: Boolean = false,
    val previousAt: Long? = null,
)

// 本机模型筛选后解析字段。解析失败时保留原句和时间线索，交给用户核对。
object TaskSentenceParser {
    private const val NUMBER = "[0-9零〇一二两三四五六七八九十]{1,3}"
    private const val PERIOD = "凌晨|清晨|早上|早晨|上午|中午|下午|傍晚|晚上|夜里"
    private val calendarDate = Regex(
        "(?<![0-9:])(?:(\\d{4})[年./-])?($NUMBER)[月./-]($NUMBER)(?![0-9:])(?:日|号)?"
    )
    private val relativeDate = Regex("大后天|后天|明天|今天|今[早晚]|明[早晚]|[本这下]?(?:周|星期|礼拜)[一二三四五六日天1-7]")
    private val clock = Regex(
        "(?<![0-9])($PERIOD)?\\s*($NUMBER)\\s*(?:[:：]\\s*([0-9]{1,2})(?![0-9])|" +
            "[点时]钟?(半|一刻|三刻|$NUMBER(?![个人号楼层]))?分?)"
    )
    private val periodOnly = Regex(PERIOD)
    private val interval = Regex("^\\s*(?:到|至|[-—~～])\\s*")
    private val move = Regex("改到|改为|改成|推迟到|延迟至|调整到|调整为|提前到|挪到")
    private val separator = Regex("[；;。！!\\n]+")
    private val comma = Regex("[，,、]")
    private val placeMarker = Regex("地点[是为在：:]?|(?:前往|赶到|移步|去往|来到|(?<!现)在|去|(?<![签收])到)\\s*")
    private val venue = Regex(
        "(?:图书馆|教室|教学楼|实验楼|实验室|会议室|自习室|办公室|体育馆|操场|餐厅|食堂|广场|公园|超市|商场|" +
            "咖啡厅|咖啡馆|宿舍|寝室|医院|校门口|校门|快递站|驿站|大厅|大楼|中心|地铁站|火车站|机场|学校|公司|腾讯会议|线上|家里|[A-Za-z]\\d{2,4})" +
            "(?:[A-Za-z0-9一二三四五六七八九十]+(?:号楼|楼|层|室|教室)?|门口|附近|东门|西门|南门|北门|一楼大厅)*"
    )
    private val action = Regex(
        "参加|开组会|开班会|开例会|开早会|开会|开小组会|讨论|集合|见面|碰面|签到|报到|答辩|面试|" +
            "上课|上自习|自习|学习|复习|看书|借书|还书|读书|写作业|做实验|做项目|考试|听讲座|培训|汇报|" +
            "提交|交项目|交报告|交作业|打印|领取|领材料|拿快递|取快递|取件|拿材料|买|办理|看病|体检|复诊|接人|接机|" +
            "聚餐|聚会|约饭|吃饭|吃[早午晚]餐|吃[早午晚]饭|吃火锅|喝咖啡|跑步|运动|打球|打篮球|打羽毛球|健身|训练|打卡|拍照|录制|演示|联调|提醒|找|和|跟"
    )
    private val prefix = Regex("^(?:(?:请)?(?:提醒我|帮我记一下|帮我记得|帮我记|记得|我要|我需要|我得|需要|安排一下|然后|再)\\s*)+")
    private val splitWords = Regex("[，,。；;、!！\\n]")
    private val people = Regex("^(?:我们)?$NUMBER(?:个)?人")

    /** baseDay 由输入当天或用户选定的消息日期提供，历史分享可以没有可靠日期。 */
    fun parse(source: String, baseDay: LocalDate?, zone: ZoneId): List<TaskDraft> {
        return separator.split(source).flatMap { sentence ->
            val parts = mutableListOf<String>()
            for (clause in comma.split(sentence).map { it.trim() }.filter { it.isNotEmpty() }) {
                // “明天九点，图书馆开会”仍是一件事。另一段也有时刻时才分行。
                if (parts.isNotEmpty() && clock.containsMatchIn(parts.last()) && clock.containsMatchIn(clause) && !move.containsMatchIn(clause)) {
                    parts.add(clause)
                } else if (parts.isEmpty()) {
                    parts.add(clause)
                } else {
                    parts[parts.lastIndex] += "，$clause"
                }
            }
            var inheritedDay = baseDay
            parts.map { part ->
                val parsed = parsePart(part, baseDay, inheritedDay, zone)
                inheritedDay = parsed.scheduledAt?.inZone(zone)?.toLocalDate() ?: inheritedDay
                parsed
            }
        }
    }

    private fun parsePart(source: String, base: LocalDate?, inherited: LocalDate?, zone: ZoneId): TaskDraft {
        val change=move.find(source)
        if(change!=null){
            val before=source.take(change.range.first).trim(' ','，',',')
            val after=source.drop(change.range.last+1).trim().replace(Regex("^了\\s*"),"")
            val oldClock=clock.find(before)
            val newClock=clock.find(after)
            if(newClock!=null){
                val previous=parsePlain(before,base,inherited,zone)
                val defaultPeriod=if(oldClock!=null&&newClock.groups[1]==null&&
                    number(newClock.groupValues[2]) in 1..11)oldClock.groupValues[1] else ""
                val updated=after.replaceRange(newClock.range,defaultPeriod+newClock.value)
                val next=parsePlain(updated.replace(Regex("地点还是|地点仍是"),"地点是"),base,
                    previous.scheduledAt?.inZone(zone)?.toLocalDate()?:inherited,zone)
                val title=previous.title.replace(Regex("^(@我\\s*)?的?"),"").trim()
                if(next.scheduledAt!=null)return next.copy(sourceText=source,title=title.ifBlank{next.title},
                    rescheduled=true,previousAt=previous.scheduledAt)
            }
        }
        return parsePlain(source,base,inherited,zone)
    }

    private fun parsePlain(source: String, base: LocalDate?, inherited: LocalDate?, zone: ZoneId): TaskDraft {
        var text = source.replace('：', ':').replace(Regex("([今明])早上?"), "$1天早上")
            .replace(Regex("([今明])晚上?"), "$1天晚上")
        val absolute = calendarDate.find(text)
        val relative = if (absolute == null) relativeDate.find(text) else null
        val date = when {
            absolute != null -> parseDate(absolute, base)
            relative != null -> base?.let { resolveDay(relative.value, it) }
            else -> inherited
        }
        val dayText = absolute?.value ?: relative?.value.orEmpty()
        if (dayText.isNotEmpty()) text = text.replaceFirst(dayText, " ")
        val time = clock.find(text)
        val period = periodOnly.find(text.substring(0, time?.range?.first ?: text.length))?.value.orEmpty()
        val timeText = period + time?.value?.trim().orEmpty()
        val scheduledAt = if (time != null && date != null) parseClock(time, date, zone, period) else null
        var endTime = ""
        if (time != null) {
            // 只把紧接着的“到五点”视为结束时刻，不能吃掉“到图书馆”这样的地点。
            val after = text.substring(time.range.last + 1)
            val connector = interval.find(after)
            val end = connector?.let { clock.matchAt(after, it.range.last + 1) }
            if (end != null) endTime = "结束时间 ${end.value.trim()}"
            text = text.take(time.range.first) + " " + if (end == null) after else after.drop(end.range.last + 1)
        }
        if (period.isNotBlank()) text = text.replaceFirst(period, " ")
        val hint = if (scheduledAt == null) (dayText + timeText).trim() else ""

        val (remainder, location) = extractPlace(text.trim().replaceFirst(prefix, ""))
        val pieces = splitWords.split(remainder).map {
            it.trim(' ', '，', '。', '、', '：', ':').replaceFirst(prefix, "").trim()
        }.flatMap { part ->
            val count = people.find(part)?.value
            if (count == null) listOf(part) else listOf(count, part.removePrefix(count).trim())
        }.filter { it.isNotBlank() }
        val title = pieces.firstOrNull { !people.matches(it) && !it.startsWith("人均") }
            ?: if (location.isNotBlank()) "去$location" else pieces.firstOrNull().orEmpty()
        val detail = pieces.toMutableList().apply {
            remove(title)
            if (endTime.isNotBlank()) add(endTime)
        }.joinToString("，")
        return TaskDraft(source, title, location, scheduledAt, hint, detail)
    }

    private fun parseDate(match: MatchResult, base: LocalDate?): LocalDate? {
        val (yearText, month, day) = match.destructured
        val year = yearText.toIntOrNull() ?: base?.year ?: return null
        return try {
            LocalDate.of(year, number(month), number(day))
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun resolveDay(text: String, base: LocalDate): LocalDate = when (text) {
        "今天" -> base
        "明天" -> base.plusDays(1)
        "后天" -> base.plusDays(2)
        "大后天" -> base.plusDays(3)
        else -> {
            val weekday = if (text.last() in "日天") 7 else number(text.takeLast(1))
            val offset = weekday - base.dayOfWeek.value
            val nextWeek = text.startsWith("下") ||
                (offset < 0 && !text.startsWith("本") && !text.startsWith("这"))
            base.plusDays((offset + if (nextWeek) 7 else 0).toLong())
        }
    }

    private fun parseClock(match: MatchResult, date: LocalDate, zone: ZoneId, earlierPeriod: String): Long? {
        val (inlinePeriod, hourText, digits, words) = match.destructured
        val period = inlinePeriod.ifBlank { earlierPeriod }
        var hour = number(hourText)
        val minute = when (val token = digits.ifBlank { words }) {
            "" -> 0
            "一刻" -> 15
            "半" -> 30
            "三刻" -> 45
            else -> number(token)
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        when (period) {
            "下午", "傍晚", "晚上", "夜里" -> if (hour in 1..11) hour += 12
            "中午" -> if (hour in 1..5) hour += 12
            "凌晨" -> if (hour == 12) hour = 0
        }
        return scheduledMillis(date, hour, minute, zone)
    }

    private fun number(token: String): Int {
        token.toIntOrNull()?.let { return it }
        val text = token.replace('两', '二').replace('〇', '零')
        val digits = "零一二三四五六七八九"
        if ('十' in text) {
            val tens = text.substringBefore('十').ifEmpty { "一" }
            val ones = text.substringAfter('十').ifEmpty { "零" }
            if (tens.length != 1 || ones.length != 1 || tens[0] !in digits || ones[0] !in digits) return -1
            return digits.indexOf(tens[0]) * 10 + digits.indexOf(ones[0])
        }
        if (text.any { it !in digits }) return -1
        return text.fold(0) { value, digit -> value * 10 + digits.indexOf(digit) }
    }

    private fun extractPlace(text: String): Pair<String, String> {
        val marker = placeMarker.find(text)
        val start = marker?.range?.last?.plus(1) ?: 0
        val tail = text.substring(start)
        val fragment = tail.takeWhile { it !in "，,。；;、!" }.trim()
        val place = if (marker != null) {
            val stop = action.find(fragment)?.range?.first ?: fragment.length
            val candidate = fragment.take(stop).trim()
            when {
                candidate.isEmpty() -> ""
                stop < fragment.length || marker.value.startsWith("地点") -> candidate
                else -> venue.find(candidate)?.let { candidate.take(it.range.last + 1) } ?: candidate
            }
        } else {
            val beforeAction = fragment.take(action.find(fragment)?.range?.first ?: fragment.length)
            venue.find(beforeAction)?.let { beforeAction.take(it.range.last + 1) }.orEmpty()
        }
        if (place.isBlank()) return text to ""
        val removed = text.substring(0, marker?.range?.first ?: 0) + tail.substringAfter(place)
        return removed.trim() to place
    }
}

fun Long.inZone(zone: ZoneId) = java.time.Instant.ofEpochMilli(this).atZone(zone)
fun scheduledMillis(date: LocalDate, hour: Int, minute: Int, zone: ZoneId) = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

