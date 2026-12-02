package app.shiyu.journal;

import java.time.*;
import java.util.*;
import java.util.regex.*;

final class Pocket {
    static final Pattern REL=Pattern.compile("(\\d{1,4})\\s*(秒钟?|分钟|小时)后");
    static final Pattern CLOCK=Pattern.compile("(?<!\\d)(\\d{1,2})\\s*(?:[:：](\\d{1,2})|[点时](半|\\d{1,2}分?)?)");
    static final Pattern CN=Pattern.compile("[零一二两三四五六七八九十]{1,3}(?=点|时|分钟|秒|小时|分)");
    static String numbers(String s){
        Matcher m=CN.matcher(s); StringBuffer b=new StringBuffer();
        while(m.find()){
            String n=m.group().replace('两','二'); int ten=n.indexOf('十'), val;
            String digits="零一二三四五六七八九";
            if(ten<0 && n.length()>1) continue;
            if(ten>=0) val=(ten==0?1:digits.indexOf(n.charAt(0)))*10+(ten==n.length()-1?0:digits.indexOf(n.charAt(ten+1)));
            else val=digits.indexOf(n.charAt(0));
            m.appendReplacement(b,""+val);
        }
        m.appendTail(b); return b.toString();
    }
    static long due(String raw,ZonedDateTime now){
        String s=numbers(raw);
        Matcher rel=REL.matcher(s);
        if(rel.find()){
            int v=Integer.parseInt(rel.group(1)); String u=rel.group(2);
            return now.plusSeconds((long)v*(u.startsWith("秒")?1:u.equals("分钟")?60:3600)).toInstant().toEpochMilli();
        }
        Matcher m=CLOCK.matcher(s);
        if(!m.find()) return 0;
        int h=Integer.parseInt(m.group(1)),min=0;
        String tail=m.group(2)!=null?m.group(2):m.group(3);
        if(tail!=null) min=tail.equals("半")?30:Integer.parseInt(tail.replace("分",""));
        if(s.matches(".*(下午|晚上|今晚|明晚|傍晚).*")&&h<12) h+=12;
        if(h>23 || min>59) return 0;
        LocalDate date=now.toLocalDate();
        if(s.contains("后天")) date=date.plusDays(2);
        else if(s.matches(".*(明天|明早|明晚|明晨).*")) date=date.plusDays(1);
        else if(!s.matches(".*(今天|今晚|今早).*")){
            Matcher weekday=Pattern.compile("(下周|本周|这周|星期|周)([一二三四五六日天])").matcher(s);
            if(!weekday.find())return 0;
            int day=Math.min(7,"一二三四五六日天".indexOf(weekday.group(2))+1);
            int delta=day-date.getDayOfWeek().getValue();
            if(weekday.group(1).equals("下周"))delta+=7;else if(delta<0&&!weekday.group(1).matches("本周|这周"))delta+=7;
            date=date.plusDays(delta);
        }
        return date.atTime(h,min).atZone(now.getZone()).toInstant().toEpochMilli();
    }
    static String category(String s) {
        if(s.matches(".*(作业|课程|复习|读书|实验|老师|上课|考试|论文|学习).*")) return "学习";
        if(s.matches(".*(同事|开会|会议|客户|项目|工作|方案|合同).*")) return "工作";
        if(s.matches(".*(药|看病|医院|跑步|运动|健身).*")) return "健康";
        if(s.matches(".*(灵感|点子|想到|想法).*")) return "灵感";
        return "生活";
    }
    static Mind.Result capture(String input,long turn,Ledger db){
        ArrayList<Ledger.Item> items=new ArrayList<>();
        if(input.matches("(?s).*(有哪些|还有什么|有什么|查一下|看看).*(待办|没做|未完成|要做).*")){
            StringBuilder b=new StringBuilder();
            for(Ledger.Item i:db.list("kind='task' AND done=0")) b.append("\n· ").append(i.title);
            return new Mind.Result(b.length()==0?"目前没有未完成的待办。":"还没完成的事项："+b,items);
        }
        ZonedDateTime now=ZonedDateTime.now();
        for(String part:input.split("[。；;\\n]+")) {
            String s=part.trim(); if(s.isEmpty())continue;
            boolean note=s.matches(".*(备忘|记下|记一下|笔记|灵感|想法|点子|记住).*");
            boolean task=s.matches(".*(提醒|要去|需要|记得|要交|要买|待办|明天要|明早要|我得).*");
            boolean habit=s.matches(".*(每天|每个工作日|每工作日|习惯[：:]).*");
            boolean course=s.matches(".*(?:每周|周|星期)[一二三四五六日天].*\\d+.*节.*");
            boolean list=s.matches(".*清单[：:].+"),event=s.matches(".*(开会|组会|会议|聚餐|面试|讲座|预约).*")&&(due(s,now)>0||s.startsWith("日程"));
            if(!task&&!note&&!habit&&!course&&!list&&!event)continue;
            Ledger.Item i=new Ledger.Item(); i.kind=task?"task":s.matches(".*(灵感|点子|想法).*")?"idea":"note"; i.detail=s; i.category=category(s); i.source=turn;
            i.due=due(s,now);
            if(course||habit||list||event)try{
                org.json.JSONObject meta=new org.json.JSONObject();
                if(course||habit){
                    long at=due("今天"+s,now);
                    if(at>0)meta.put("clock",java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(at).atZone(now.getZone())));
                    if(course){
                        i.kind="course";i.category="学习/课程";Matcher weekday=Pattern.compile("(?:周|星期)([一二三四五六日天])").matcher(s);
                        if(weekday.find())meta.put("weekday",Math.min(7,"一二三四五六日天".indexOf(weekday.group(1))+1));
                        Matcher slots=Pattern.compile("(\\d{1,2})(?:\\s*[-至到–]\\s*(\\d{1,2}))?\\s*节").matcher(s);
                        if(slots.find()){meta.put("period",Integer.parseInt(slots.group(1)));meta.put("periodEnd",Integer.parseInt(slots.group(2)==null?slots.group(1):slots.group(2)));}
                        meta.put("parity",s.contains("单周")?"odd":s.contains("双周")?"even":"all");
                    }else{i.kind="habit";i.category="习惯";meta.put("frequency",s.contains("工作日")?"weekdays":"daily");}
                    i.due=0;
                }else if(list){
                    i.kind="checklist";i.category="清单";org.json.JSONArray checks=new org.json.JSONArray();
                    for(String entry:s.split("[：:]",2)[1].split("[、，,]"))if(!entry.trim().isEmpty())checks.put(new org.json.JSONObject().put("text",entry.trim()).put("done",false));
                    meta.put("checks",checks);
                }else{i.kind="event";if(i.due>0)meta.put("startAt",Mind.clock(i.due));}
                i.metadata=meta.toString();
            }catch(org.json.JSONException impossible){throw new IllegalStateException(impossible);}
            String title=s.replaceFirst("^.*?提醒我","").replaceFirst("^(?:记一下|记下|备忘|笔记|灵感|待办)[：:，,\\s]*","");
            i.title=Mind.clip(title.isEmpty()?s:title,100); items.add(i);
        }
        String reply=items.isEmpty()?"本机速记可以记「明天下午三点提醒我交实验报告」或「灵感：……」。在设置接入 AI 后，普通聊天也会自动整理。":"已用本机速记整理。";
        if(!items.isEmpty())reply="整理好了，确认后即可存入归档。";
        if(items.stream().anyMatch(i->i.due==0&&i.kind.equals("task"))) reply+=" 没有确定的提醒时刻，可以在微调时补上。";
        return new Mind.Result(reply,items);
    }
}
