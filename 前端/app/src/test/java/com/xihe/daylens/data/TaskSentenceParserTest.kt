package com.xihe.daylens.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskSentenceParserTest {
    private val wed = LocalDate.of(2026, 12, 16)
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun parse(text: String) = TaskSentenceParser.parse(text, wed, zone)
    private fun checkRow(text: String, title: String, place: String, time: String) {
        val row = parse(text).single()
        assertEquals(text, title, row.title)
        assertEquals(text, place, row.location)
        assertEquals(text, time, row.scheduledAt?.inZone(zone)?.toLocalDateTime().toString())
    }

    @Test fun chineseRelativeDateAndLocation() {
        checkRow("明天下午三点在图书馆开组会", "开组会", "图书馆", "2026-12-17T15:00")
        checkRow("提醒我后天晚上七点半去操场跑步", "跑步", "操场", "2026-12-18T19:30")
        checkRow("明早八点一刻去教学楼A302上课", "上课", "教学楼A302", "2026-12-17T08:15")
        checkRow("今晚七点在人民广场附近聚餐", "聚餐", "人民广场附近", "2026-12-16T19:00")
    }

    @Test fun absoluteDateWeekdayAndClockFormats() {
        checkRow("下周一上午10:30在会议室开会", "开会", "会议室", "2026-12-21T10:30")
        checkRow("周五下午两点半图书馆三楼自习", "自习", "图书馆三楼", "2026-12-18T14:30")
        checkRow("2027年1月2日 09：05 在实验室做实验", "做实验", "实验室", "2027-01-02T09:05")
        checkRow("12月20号中午十二点去食堂吃饭", "吃饭", "食堂", "2026-12-20T12:00")
        checkRow("2026-12-31 23:59 提交报告", "提交报告", "", "2026-12-31T23:59")
        checkRow("2026年12月18日19点四个人在人民广场聚餐", "聚餐", "人民广场", "2026-12-18T19:00")
        checkRow("上午10点开会，地点在工程楼301", "开会", "工程楼301", "2026-12-16T10:00")
    }

    @Test fun missingOrImpossibleTimesAreNotFabricated() {
        assertNull(parse("明天下午去图书馆看书").single().scheduledAt)
        assertEquals("明天下午", parse("明天下午去图书馆看书").single().timeHint)
        assertNull(parse("2月30日9点在操场集合").single().scheduledAt)
        assertNull(parse("今天25:70在教室开会").single().scheduledAt)
        assertNull(parse("整理答辩材料").single().scheduledAt)
        assertEquals("整理答辩材料", parse("整理答辩材料").single().title)
        assertNull(TaskSentenceParser.parse("明天九点开会", null, zone).single().scheduledAt)
        assertEquals(0, parse("   ").size)
    }

    @Test fun separatesTwoTimesButKeepsOneSentenceWithDetails() {
        val rows = parse("明天下午三点在图书馆开组会，上午九点去教学楼A302上课。")
        assertEquals(listOf("开组会", "上课"), rows.map { it.title })
        assertEquals(listOf(15, 9), rows.map { it.scheduledAt!!.inZone(zone).hour })
        assertEquals(listOf(17, 17), rows.map { it.scheduledAt!!.inZone(zone).dayOfMonth })
        val dinner = parse("周五晚上七点，四个人在人民广场附近聚餐，人均100元以内。").single()
        assertEquals("聚餐", dinner.title)
        assertEquals("人民广场附近", dinner.location)
        assertEquals("四个人，人均100元以内", dinner.detail)
    }

    @Test fun independentLinesAndOriginalEvidence() {
        val rows = parse("明天18:00在学校开会\n去超市买牛奶；今天09:00提交周报")
        assertEquals(3, rows.size)
        assertEquals("去超市买牛奶", rows[1].sourceText)
        assertEquals("超市", rows[1].location)
        assertEquals("买牛奶", rows[1].title)
        assertNull(rows[1].scheduledAt)
    }

    @Test fun distinguishesDurationFromDestination() {
        checkRow("明天下午三点到图书馆开会", "开会", "图书馆", "2026-12-17T15:00")
        checkRow("明天下午在图书馆三点开会", "开会", "图书馆", "2026-12-17T15:00")
        val row = parse("明天下午三点到五点在图书馆复习").single()
        assertEquals("复习", row.title)
        assertEquals("图书馆", row.location)
        assertEquals(15, row.scheduledAt!!.inZone(zone).hour)
        assertEquals("结束时间 五点", row.detail)
        checkRow("周四14:00-15:30在实验室开组会", "开组会", "实验室", "2026-12-17T14:00")
    }
}
