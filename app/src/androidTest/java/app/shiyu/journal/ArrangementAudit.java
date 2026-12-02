package app.shiyu.journal;

import app.van.timetable.ai.ChatReply;
import org.json.*;
import java.io.IOException;
import java.time.*;
import java.util.*;

final class ArrangementAudit {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static String batch(JSONObject... rows)throws JSONException{
        return new JSONObject().put("reply","请核对").put("items",new JSONArray(Arrays.asList(rows))).toString();
    }
    static void run()throws Exception{
        ZoneId zone=ZoneId.systemDefault();
        ZonedDateTime sent=LocalDate.of(2026,12,2).atTime(23,59).atZone(zone);
        long epoch=sent.toInstant().toEpochMilli();
        Ledger.Item reminder=Pocket.explicitReminder("明天下午三点提醒我交实验报告。",7,epoch);
        check(reminder!=null && reminder.title.equals("交实验报告") && reminder.category.equals("学习/课程")
                && reminder.source==7 && reminder.due==sent.toLocalDate().plusDays(1).atTime(15,0).atZone(zone).toInstant().toEpochMilli(),"explicit reminder across midnight");
        for(String other:new String[]{"不要明天下午三点提醒我出门","明天下午三点提醒我开会吗？","明天提醒我交报告",
                "明天下午三点提醒我开会，不用了","引用：明天下午三点提醒我开会","明天下午三点提醒我那件事",
                "明天下午三点\n提醒我出门","明天下午十二点提醒我打电话","帮我把原来那条改到下午三点"})
            check(Pocket.explicitReminder(other,7,epoch)==null,"ambiguous reminder: "+other);
        Ledger.Item old=new Ledger.Item();
        old.id=6;old.version=3;old.source=9;old.title="旧记录";old.kind="task";old.category="工作";
        old.detail="原有备注";old.due=1800000000000L;old.metadata="{\"tags\":[\"保留\"]}";
        Map<Long,Ledger.Item> catalog=Collections.singletonMap(old.id,old);
        JSONObject patch=new JSONObject().put("id",6).put("done",true);
        Mind.Result edited=ArrangementReply.decode(batch(patch),catalog,15).result();
        Ledger.Item updated=edited.items().get(0);
        check(updated.done && updated.version==3 && updated.source==9 && updated.due==old.due
                && updated.title.equals(old.title) && updated.detail.equals(old.detail)
                && Organizer.object(updated.metadata).getJSONArray("tags").getString(0).equals("保留"),"partial edit");
        check(!old.done,"catalog mutated");
        patch.put("remindAt",JSONObject.NULL);
        check(ArrangementReply.decode(batch(patch),catalog,15).result().items().get(0).due==0,"explicit clear");

        JSONObject task=new JSONObject().put("title","寄回资料").put("kind","待办");
        task.put("remindAt","2026-12-10T12:00Z").put("startAt","2026-12-10 20:00:00+08:00");
        var wrapped=ArrangementReply.decode("<think>忽略这里的 {}</think>\n答复如下\n```json\n"+batch(task)+"\n```",catalog,15);
        check(!wrapped.needsRepair() && wrapped.result().items().get(0).due==Instant.parse("2026-12-10T12:00:00Z").toEpochMilli(),"offset timestamp");
        task.put("remindAt","2026-12-10");
        Ledger.Item day=ArrangementReply.decode(batch(task),catalog,15).result().items().get(0);
        check(day.due==0 && Organizer.object(day.metadata).getString("planDate").equals("2026-12-10"),"date-only reminder");
        task.put("remindAt","忙完以后").put("startAt","待商量");
        var uncertain=ArrangementReply.decode(batch(task),catalog,15).result();
        check(uncertain.items().size()==1 && uncertain.items().get(0).due==0 && uncertain.reply().contains("提醒时间需要确认"),"uncertain time");

        JSONObject bad=new JSONObject().put("id",6).put("title","污染").put("kind","未知");
        var mixed=ArrangementReply.decode(batch(bad,patch,new JSONObject().put("id",96),
                new JSONObject().put("id",6.9),patch),catalog,15);
        check(!mixed.needsRepair() && mixed.result().items().size()==1 && old.title.equals("旧记录")
                && mixed.result().items().get(0).title.equals("旧记录"),"batch isolation and invalid IDs");
        var unknown=ArrangementReply.decode(batch(new JSONObject().put("id","bad").put("title","旧记录")),catalog,15);
        check(!unknown.needsRepair() && unknown.result().items().isEmpty(),"unknown ID cannot become create");
        check(ArrangementReply.decode(batch(new JSONObject().put("title","旧记录").put("kind","task")),catalog,15)
                .result().items().isEmpty(),"ambiguous implicit create");
        JSONObject list=new JSONObject().put("title","采购").put("kind","清单").put("checks",new JSONArray().put("纸巾")).put("tags","用品");
        var checklist=ArrangementReply.decode(new JSONArray().put(list).toString(),catalog,15);
        JSONObject meta=Organizer.object(checklist.result().items().get(0).metadata);
        check(!checklist.needsRepair() && meta.getJSONArray("checks").getJSONObject(0).getString("text").equals("纸巾")
                && meta.getJSONArray("tags").getString(0).equals("用品"),"array and shorthand");
        check(ArrangementReply.decode(task.toString(),catalog,15).result().items().size()==1,"single item");
        check(ArrangementReply.decode(new JSONObject().put("items",task).toString(),catalog,15).result().items().size()==1,"single nested item");
        check(ArrangementReply.decode("请查看[课程安排]。",catalog,15).result().reply().contains("[课程安排]"),"bracketed prose");
        check(ArrangementReply.decode("{\"reply\":\"周五有课\",\"items\":[]}",catalog,15).result().items().isEmpty(),"question");
        check(ArrangementReply.decode(batch(task)+"\n"+batch(list),catalog,15).needsRepair(),"multiple payloads");
        check(ArrangementReply.decode("{\"items\":[",catalog,15).result()==null,"truncated JSON");
        check(ArrangementReply.decode("<think>private",catalog,15).result()==null,"hidden reasoning");
        JSONArray parts=new JSONArray().put(new JSONObject().put("type","reasoning").put("text","hidden"))
                .put(new JSONObject().put("type","output_text").put("text","A")).put("B");
        JSONObject choice=new JSONObject().put("message",new JSONObject().put("content",parts));
        JSONObject envelope=new JSONObject().put("choices",new JSONArray().put(choice));
        check("AB".equals(ChatReply.text(envelope)),"response content blocks");
        choice.put("message",new JSONObject().put("content",JSONObject.NULL)).put("finish_reason","length");
        try{ChatReply.text(envelope);throw new AssertionError("empty truncated response");}
        catch(Exception e){check(e instanceof IOException && e.getMessage().contains("长度上限"),"length diagnostic");}
    }
}
