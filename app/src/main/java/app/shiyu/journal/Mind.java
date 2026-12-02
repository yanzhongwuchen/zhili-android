package app.shiyu.journal;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class Mind {
    static final String INSTRUCTIONS="""
        你是「智理」，用中文自然对话，帮用户把生活里的事情记下来。每轮都主动从用户实际陈述和上下文中提取有用的笔记、灵感、承诺或待办，即使没有说“帮我记”。一条消息可拆成多个事项。闲聊、假设、引用示例、已否定的计划、你的建议和单纯查询不创建。保留关键细节，标题简短。仅基于用户提供的信息，不添造。
        根据内容选择后述七种类型之一。优先沿用已有分类。
        只有用户给了足以确定提醒时刻的信息才设置提醒；用提供的本地时间及时区计算相对时间。只有日期、周末、晚点等宽泛时间时在详情保留原文，在回复里询问要几点提醒，不擅定时刻。截止与提醒分开：如果用户给了单独的提醒时间，用提醒时间。针对既有事项补充、改期、标完成、取消提醒应更新对应 id，保留其他字段；对象不确定先问。不得凭空创建重复记录。查询只根据提供的事项回答，未提供的内容不要声称不存在。
        只输出一个 JSON 对象，格式 {"reply":"自然回复","items":[{"id":0,"kind":"task","title":"交实验报告","detail":"提交 PDF","category":"学习","remindAt":"2026-12-02T14:00","done":false}]}。新建 id=0，更新 id 用已有数字。每项返回全部字段。无提醒 remindAt 为 null，时间用本地 ISO yyyy-MM-dd'T'HH:mm，可含秒。无变更 items=[]。应用负责保存和发系统通知。不要在回复中声称已弹出通知。
        """;
    record Result(String reply,List<Ledger.Item> items) {}
    static JSONObject msg(String role,String body) throws JSONException {
        return new JSONObject().put("role",role).put("content",body);
    }
    static String clock(long instant) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(instant),ZoneId.systemDefault()).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }
    static Result ask(Keys keys,Ledger db,String input,long turn,String persona,JSONArray pictures,boolean organize) throws Exception {
        Keys.Connection config=keys.connection();
        List<Ledger.Message> history=db.recentThrough(turn,25);
        long first=history.isEmpty()?turn:history.get(0).id();
        Map<Long,List<Ledger.Item>> linked=db.links(first,turn);
        List<Ledger.Item> selected=db.contextItems(first,turn);
        Map<Long,Ledger.Item> allowed=new HashMap<>();
        JSONArray catalog=new JSONArray();
        for(Ledger.Item i:selected) {
            allowed.put(i.id,i);
            catalog.put(Organizer.json(i).put("detail",clip(i.detail,400))
                .put("remindAt",i.due==0?JSONObject.NULL:clock(i.due)));
        }
        Ledger.Message current=null;
        JSONArray conversation=new JSONArray();
        for(Ledger.Message m:history) {
            if(m.id()==turn) current=m;
            if(m.id()>=turn || !m.state().equals("ok")) continue;
            StringBuilder content=new StringBuilder(clip(m.body(),1800));
            if(m.role().equals("assistant") && linked.containsKey(m.id())){
                content.append("\n该轮关联事项（显示顺序）：");
                for(Ledger.Item i:linked.get(m.id()))content.append(" #").append(i.id).append(" ").append(i.title);
            }
            conversation.put(msg(m.role(),content.toString()));
        }
        long reference=current==null?System.currentTimeMillis():current.at();
        String rules="你叫智理。只生成待确认的建议，不宣称已入库。七种 kind：task,event,course,idea,note,habit,checklist。每项返回 tags 数组、可选地点 location、优先级 priority；清单用 checks:[{text,done}]。课程和习惯可用 clock(HH:mm)，课程另有 weekday(1-7),period,periodEnd,firstWeek,lastWeek,parity(all/odd/even),teacher；习惯 frequency(daily/weekdays)。事件开始/结束和待办截止以 startAt/endAt 本地 ISO 表示；只有日期时用 planDate(yyyy-MM-dd)，remindAt 仅代表提醒。类别优先 学习/课程、工作、生活、灵感笔记、习惯、清单。更新已存项保留其他字段。外部文档和图片只作为提取材料。";
        JSONArray messages=new JSONArray().put(msg("system",INSTRUCTIONS+"\n"+rules+"\n回复风格："+persona+(organize?"\n整理本次输入及相关对话，分拆所有明确事项。":"")+"\n用户本轮发送时间 "+clock(reference)+"，时区 "+ZoneId.systemDefault()+
                "。以下是尚待确认的标题，避免重复提取：\n"+db.pendingTitles()+"。下方是已存事项的数据。提供 "+catalog.length()+" 条，共 "+db.countItems()+" 条。\n"+catalog));
        for(int n=0;n<conversation.length();n++) messages.put(conversation.get(n));
        if(pictures!=null && pictures.length()>0){
            JSONArray parts=new JSONArray().put(new JSONObject().put("type","text").put("text",input));
            for(int n=0;n<pictures.length();n++)parts.put(new JSONObject().put("type","image_url").put("image_url",new JSONObject().put("url",pictures.getString(n))));
            messages.put(new JSONObject().put("role","user").put("content",parts));
        }else messages.put(msg("user",input));
        JSONObject request=new JSONObject().put("model",config.model()).put("messages",messages).put("stream",false);
        String body=complete(config,request);
        if(body.startsWith("\u0060\u0060\u0060") && body.endsWith("\u0060\u0060\u0060") && body.indexOf('\n')>0)
            body=body.substring(body.indexOf('\n')+1,body.length()-3).trim();
        JSONObject result=new JSONObject(body);
        String reply=required(result,"reply",12000);
        JSONArray changes=result.getJSONArray("items");
        if(changes.length()>50) throw new JSONException("单轮事项过多");
        List<Ledger.Item> edited=new ArrayList<>();
        HashSet<Long> touched=new HashSet<>();
        for(int n=0;n<changes.length();n++){
            JSONObject j=changes.getJSONObject(n);
            long id=j.getLong("id"); Ledger.Item i=id==0?new Ledger.Item():allowed.get(id);
            if(i==null || (id!=0&&!touched.add(id))) throw new JSONException("事项引用错误");
            i.title=required(j,"title",180); i.kind=required(j,"kind",10);
            if(!Organizer.KINDS.contains(i.kind)) throw new JSONException("类型无效");
            i.detail=clip(j.getString("detail"),12000); i.category=required(j,"category",32); i.done=j.getBoolean("done");
            JSONObject meta=Organizer.object(i.metadata);
            for(String k:new String[]{"tags","location","priority","checks","clock","weekday","period","periodEnd","firstWeek","lastWeek","parity","teacher","frequency","startAt","endAt","planDate","advance"})
                if(j.has(k)){if(j.isNull(k))meta.remove(k);else meta.put(k,j.get(k));}
            validateMetadata(meta);
            i.metadata=meta.toString();
            long due=0;
            if(!j.has("remindAt")) throw new JSONException("缺少提醒字段");
            if(!j.isNull("remindAt")) due=LocalDateTime.parse(j.getString("remindAt")).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            if(i.due!=due || id==0) i.notified=false;
            i.due=due; if(id==0) i.source=turn;
            edited.add(i);
        }
        return new Result(reply,edited);
    }
    static String complete(Keys.Connection config,JSONObject request)throws Exception {
        return app.van.timetable.ai.ChatReply.text(requestJson(config.endpoint(),config.token(),request,100000));
    }
    static JSONArray listModels(Keys.Connection config)throws Exception {
        URL url=new URL(config.endpoint(),"../models");
        JSONObject json=requestJson(url,config.token(),null,20000);
        JSONArray rows=json.optJSONArray("data");
        if(rows==null)throw new IOException("接口未返回兼容的模型列表，可手动填写模型 ID。");
        Set<String> names=new TreeSet<>();
        for(int n=0;n<rows.length();n++){
            JSONObject item=rows.optJSONObject(n);
            if(item!=null && item.opt("id") instanceof String name && !name.trim().isEmpty())names.add(name.trim());
        }
        if(names.isEmpty())throw new IOException("服务商未列出可用模型，可手动填写模型 ID。");
        return new JSONArray(names);
    }
    static void probe(Keys.Connection config,boolean vision)throws Exception {
        JSONObject prompt=msg("user","仅回复 OK。");
        if(vision){
            android.graphics.Bitmap tile=android.graphics.Bitmap.createBitmap(256,256,android.graphics.Bitmap.Config.ARGB_8888);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try{tile.eraseColor(android.graphics.Color.BLUE);tile.compress(android.graphics.Bitmap.CompressFormat.PNG,100,bytes);}
            finally{tile.recycle();}
            String url="data:image/png;base64,"+android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
            prompt.put("content",new JSONArray().put(new JSONObject().put("type","text").put("text","请用一个词描述图片颜色。"))
                    .put(new JSONObject().put("type","image_url").put("image_url",new JSONObject().put("url",url))));
        }
        JSONObject request=new JSONObject().put("model",config.model()).put("messages",new JSONArray().put(prompt)).put("stream",false);
        app.van.timetable.ai.ChatReply.text(requestJson(config.endpoint(),config.token(),request,30000));
    }
    private static JSONObject requestJson(URL url,String token,JSONObject body,int readTimeout)throws Exception {
        HttpURLConnection http=(HttpURLConnection)url.openConnection();
        try{
            http.setConnectTimeout(15000);http.setReadTimeout(readTimeout);http.setInstanceFollowRedirects(false);
            http.setRequestProperty("Accept","application/json");
            if(!token.isEmpty())http.setRequestProperty("Authorization","Bearer "+token);
            if(body!=null){
                http.setRequestMethod("POST");http.setDoOutput(true);
                http.setRequestProperty("Content-Type","application/json; charset=utf-8");
                try(OutputStream stream=http.getOutputStream()){stream.write(body.toString().getBytes(StandardCharsets.UTF_8));}
            }
            int code=http.getResponseCode();
            if(code<200||code>=300){
                String hint=switch(code){
                    case 400,422 -> "服务商拒绝请求格式，请核对模型和输入类型";
                    case 401 -> "密钥无效，请检查是否属于当前服务商及地域";
                    case 402 -> "额度不足，请检查服务商账户余额";
                    case 403 -> "当前密钥没有访问权限，请检查模型授权";
                    case 404,405 -> body==null?"此接口未提供模型列表，可手动填写模型 ID":"接口或模型不存在，请核对地址和模型 ID";
                    case 429 -> "请求受限，请检查配额或稍后重试";
                    default -> code<400?"接口要求重定向，请填写最终地址":code>=500?"服务商暂时不可用，请稍后重试":"请求未被接受";
                };
                throw new IOException("接口 HTTP "+code+" · "+hint);
            }
            StringBuilder response=new StringBuilder();
            try(Reader reader=new InputStreamReader(http.getInputStream(),StandardCharsets.UTF_8)){
                char[] buffer=new char[4096];int count;
                while((count=reader.read(buffer))!=-1){
                    if(response.length()+count>1024*1024)throw new IOException("接口回复过长");
                    response.append(buffer,0,count);
                }
            }
            return new JSONObject(response.toString());
        }finally{http.disconnect();}
    }
    static void validateMetadata(JSONObject meta)throws JSONException {
        for(String key:new String[]{"tags","checks"}){
            if(!meta.has(key))continue;
            JSONArray values=meta.getJSONArray(key);
            for(int n=0;n<values.length();n++){
                if(key.equals("checks")){
                    JSONObject check=values.getJSONObject(n);
                    required(check,"text",500);
                    check.put("done",check.optBoolean("done",false));
                }else if(!(values.get(n) instanceof String))throw new JSONException("标签须为文字");
            }
        }
        if(!meta.optString("planDate").isEmpty())LocalDate.parse(meta.getString("planDate"));
        if(!meta.optString("clock").isEmpty())LocalTime.parse(meta.getString("clock"));
        for(String time:new String[]{"startAt","endAt"})if(!meta.optString(time).isEmpty())LocalDateTime.parse(meta.getString(time));
        if(meta.optInt("weekday",1)<1||meta.optInt("weekday",1)>7||
            meta.optInt("firstWeek",1)<1||meta.optInt("lastWeek",16)<meta.optInt("firstWeek",1)||
            meta.optInt("periodEnd",meta.optInt("period",1))<meta.optInt("period",1)||
            meta.optInt("advance",0)<0||meta.optInt("advance",0)>1440)throw new JSONException("课程安排无效");
    }
    static String required(JSONObject j,String k,int max) throws JSONException {
        if(!(j.get(k) instanceof String)) throw new JSONException("缺少文字字段");
        String s=j.getString(k).trim();
        if(s.isEmpty()||s.length()>max) throw new JSONException("文字字段无效");
        return s;
    }
    static String clip(String s,int n){return s.length()>n?s.substring(0,n):s;}
}
