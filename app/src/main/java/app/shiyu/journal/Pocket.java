package app.shiyu.journal;

import java.time.*;
import java.util.*;
import java.util.regex.*;

final class Pocket {
    static final Pattern REL=Pattern.compile("(\\d{1,4})\\s*(秒钟?|分钟|小时)后");
    static final Pattern CLOCK=Pattern.compile("(?<!\\d)(\\d{1,2})\\s*(?:[:：](\\d{1,2})|[点时](半|\\d{1,2}分?)?)");
    static final Pattern CN=Pattern.compile("[零一二两三四五六七八九十]{1,3}(?=点|时|分钟|秒|小时|分)");
    private static final Pattern REMINDER_COMMAND = Pattern.compile(
        "^(?:请)?(?:在)?([^，,。；;？?！!\\r\\n]{1,30}?)[，,\\s]*提醒我\\s*([^，,。；;？?！!\\r\\n]{1,120})[。！!]?$");
    private static final Pattern EXPLICIT_TIME = Pattern.compile(
        "(?:[1-9]\\d{0,3}\\s*(?:秒钟?|分钟|小时)后|(?:今天|明天|后天)\\s*(?:早上|上午|下午|晚上)?\\s*" +
        "(?:[01]?\\d|2[0-3])\\s*(?:[:：][0-5]\\d|点(?:半|[0-5]?\\d分)?))");
    private static final Pattern QUOTED = Pattern.compile("“[^”]*”|「[^」]*」|『[^』]*』|\"[^\"]*\"");
    private static final Pattern EXAMPLE = Pattern.compile("例如|比如|举例|示例|假设|打个比方|(?:他说|她说|原文是)[：:]");
    private static final Pattern NEGATED = Pattern.compile(
        "(?:不要|不用|别|无需|不必|不需要|不想|不再|不(?=提醒))(?!忘|漏)[^，,。；;提醒]{0,30}提醒|(?:提醒|闹钟)(?:取消|作废|不用了)");
    private static final Pattern NEGATED_PLAN = Pattern.compile(
        "(?:不再|不会|不用|不要|不想|不需要|不必|无需|没打算|不打算|决定不|不去|不参加)(?!忘|漏)[^，,。；;]{0,14}(?:要去|开会|会议|聚餐|面试|预约|交|买|上课|打卡|记下|做|安排)");
    private static final Pattern SEPARATOR = Pattern.compile(
        "[。；;\\n]+|[，,](?=\\s*(?:另外|还有|然后)?(?:今天|明天|后天|下周|周[一二三四五六日]|\\d+[分小秒])[^，,。；;\\n]{0,15}提醒我)");
    private static List<String> statements(String input){
        List<String> parts=new ArrayList<>();
        Matcher quotes=QUOTED.matcher(input), breaks=SEPARATOR.matcher(input);
        boolean hasQuote=quotes.find();
        int from=0;
        while(breaks.find()){
            while(hasQuote && quotes.end()<=breaks.start())hasQuote=quotes.find();
            if(hasQuote && quotes.start()<=breaks.start())continue;
            parts.add(input.substring(from,breaks.start()));
            from=breaks.end();
        }
        parts.add(input.substring(from));
        return parts;
    }
    private static final Pattern CHANGE = Pattern.compile("取消|撤销|删掉|删除|改成|改为|改到|改期|推迟|提前到|算了|作废");

    private static boolean requestsChange(String text){
        Matcher change=CHANGE.matcher(text);
        if(!change.find())return false;
        int reminder=text.indexOf("提醒我");
        // “提醒我取消订阅” is a new task. “把提醒改到三点” edits an existing one.
        if(reminder<0)return !text.substring(0,change.start()).matches(".*(?:备忘|笔记|清单|记一下|记下|要去|需要去|我得去).*");
        if(change.start()<reminder || text.matches("^(?:请)?(?:把|将).*(?:改成|改到|改为).*"))return true;
        String between=text.substring(reminder+3,change.start());
        return between.contains("，")||between.contains(",")||text.endsWith("算了");
    }

    // Only recover a single, directly stated reminder when the provider gives no cards.
    static Ledger.Item explicitReminder(String input,long turn,long sentAt) {
        if(input.length()>180 || input.indexOf('\n')>=0 || input.indexOf('\r')>=0)return null;
        Matcher command=REMINDER_COMMAND.matcher(input.trim());
        if(!command.matches())return null;
        String when=numbers(command.group(1).trim());
        if(!EXPLICIT_TIME.matcher(when).matches())return null;
        String title=command.group(2).trim();
        if(title.isEmpty()||title.matches(".*(?:提醒我|算了|举例|还是|或者|好不好|那件事|这件事|上一条|刚才|[吗么吧「」“”]).*"))return null;
        boolean twelveHour=when.matches(".*(?:早上|上午|下午|晚上).*");
        if(twelveHour){
            Matcher clock=CLOCK.matcher(when);
            if(!clock.find())return null;
            int hour=Integer.parseInt(clock.group(1));
            if(hour==0||hour>=12)return null; // Colloquial noon and midnight are ambiguous.
        }
        long at=due(when,Instant.ofEpochMilli(sentAt).atZone(ZoneId.systemDefault()));
        if(at<=sentAt)return null;
        Ledger.Item item=new Ledger.Item();
        item.title=title;item.detail=input.trim();item.source=turn;item.kind="task";item.due=at;
        item.category=category(title);
        if(item.category.equals("学习"))item.category="学习/课程";
        return item;
    }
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
        boolean skippedChange=false;
        boolean afterExampleLabel=false;
        for(String part:statements(input)) {
            String s=part.trim(); if(s.isEmpty())continue;
            String intent=QUOTED.matcher(s).replaceAll("");
            int command=intent.indexOf("提醒我");
            String instruction=command<0?intent:intent.substring(0,command+3);
            if(afterExampleLabel){afterExampleLabel=false;continue;}
            if(EXAMPLE.matcher(instruction).find()||QUOTED.matcher(s).lookingAt()){
                afterExampleLabel=s.matches(".*(?:比如|例如|示例|举例)[：:]?");
                continue;
            }
            if(NEGATED.matcher(instruction).find()||NEGATED_PLAN.matcher(instruction).find()||requestsChange(intent)){
                if(intent.matches("^(?:算了|取消刚才那条|撤销上一条)[！!，,\\s]*$")&&!items.isEmpty())
                    items.remove(items.size()-1);
                skippedChange=true;
                continue;
            }
            if(!intent.equals(s)&&!intent.matches(".*(提醒我|记下|记一下|备忘|笔记|待办|清单|灵感).*"))continue;
            boolean note=intent.matches(".*(备忘|记下|记一下|笔记|灵感|想法|点子|记住).*");
            boolean task=intent.matches(".*(提醒|要去|需要|记得|要交|要买|待办|明天要|明早要|我得).*");
            boolean habit=intent.matches(".*(每天|每个工作日|每工作日|习惯[：:]).*");
            boolean course=intent.matches(".*(?:每周|周|星期)[一二三四五六日天].*\\d+.*节.*");
            boolean list=intent.matches(".*清单[：:].+"),event=intent.matches(".*(开会|组会|会议|聚餐|面试|讲座|预约).*")&&(due(intent,now)>0||intent.startsWith("日程"));
            if(!task&&!note&&!habit&&!course&&!list&&!event)continue;
            Ledger.Item i=new Ledger.Item(); i.kind=task?"task":s.matches(".*(灵感|点子|想法).*")?"idea":"note"; i.detail=s; i.category=category(s); i.source=turn;
            i.due=due(intent,now);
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
            String title=(intent.contains("提醒我")?s.replaceFirst("^.*?提醒我",""):s)
                    .replaceFirst("^(?:记一下|记下|备忘|笔记|灵感|待办)[：:，,\\s]*","");
            i.title=Mind.clip(title.isEmpty()?s:title,100); items.add(i);
        }
        String reply=items.isEmpty()?"本机速记可以记「明天下午三点提醒我交实验报告」或「灵感：……」。在设置接入 AI 后，普通聊天也会自动整理。":"已用本机速记整理。";
        if(!items.isEmpty())reply="整理好了，确认后即可存入归档。";
        if(skippedChange)reply=(items.isEmpty()?"":reply+"\n")+"取消或改期请打开原事项修改。";
        if(items.stream().anyMatch(i->i.due==0&&i.kind.equals("task"))) reply+=" 没有确定的提醒时刻，可以在微调时补上。";
        return new Mind.Result(reply,items);
    }
}
