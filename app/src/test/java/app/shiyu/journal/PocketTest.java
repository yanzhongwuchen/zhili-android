package app.shiyu.journal;

import java.time.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PocketTest {
    @Test public void offlineCaptureSkipsNegationsChangesAndExamples(){
        for(String text:new String[]{"明天三点不要提醒我交实验报告","不用明天下午三点提醒我交实验报告",
                "取消明天三点交报告的提醒","把旧提醒改成明天三点","比如：明天下午三点提醒我交报告",
                "「明天提醒我交费。后天提醒我交报告」","明天三点提醒我交报告。算了",
                "明天三点不用开会","明天不需要交报告","比如：\n明天三点提醒我交费","把明天三点提醒我交报告改成四点"})
            assertTrue(text,Pocket.capture(text,1,null).items().isEmpty());
    }
    @Test public void independentRequestsAndNegativeTaskObjectsSurvive(){
        for(String text:new String[]{"取消去年的提醒；明天下午三点提醒我交报告","明天下午三点提醒我取消订阅",
                "明天下午三点提醒我不要忘记带钥匙","别忘了明天三点提醒我交报告",
                "别提醒我交作业，明天下午三点提醒我带伞","明天要去取消订阅"})
            assertEquals(text,1,Pocket.capture(text,1,null).items().size());
    }
    @Test public void relativeReminderUsesMessageTimeAndKeepsSource(){
        long sent=Instant.parse("2026-12-31T23:59:55Z").toEpochMilli();
        Ledger.Item item=Pocket.explicitReminder("十秒后提醒我交实验报告",42,sent);
        assertNotNull(item);
        assertEquals(sent+10000,item.due);
        assertEquals(42,item.source);
        assertEquals("交实验报告",item.title);
        assertEquals("学习/课程",item.category);
    }
    @Test public void dateOnlyOrAmbiguousInstructionDoesNotInventAnAlarm(){
        assertNull(Pocket.explicitReminder("明天提醒我买菜",1,0));
        assertNull(Pocket.explicitReminder("明天下午三点提醒我买菜或者外卖",1,0));
        assertNull(Pocket.explicitReminder("今天25:61提醒我买菜",1,0));
    }
    @Test public void tomorrowAtThreeKeepsLocalTimeAcrossDaylightSaving(){
        ZonedDateTime now=ZonedDateTime.of(2026,3,7,16,0,0,0,ZoneId.of("America/New_York"));
        assertEquals(now.plusDays(1).withHour(15).toInstant().toEpochMilli(),Pocket.due("明天下午三点",now));
    }
}
