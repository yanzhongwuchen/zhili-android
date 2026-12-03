package app.shiyu.journal;

import android.content.SharedPreferences;
import android.content.Context;
import android.app.Notification;
import android.app.NotificationManager;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.json.*;

/** An in-device provider with transient model settings and isolated test records. */
public final class ProfileFixture implements AutoCloseable {
    private final Shiyu app;
    private final ServerSocket server;
    private final Thread worker;
    private final Map<String,Map<String,?>> previous=new HashMap<>();
    private volatile Throwable failure;
    private volatile JSONArray scheduleRequest;
    private int budgetCalls, rejectedCalls, fileCalls, archiveLimitCalls, archiveFirstSize;
    private int firstSize;
    private String requiredTitle;
    private String firstPrompt;
    void verifyBudget(long turn,long oldItem)throws Exception{
        requiredTitle=app.db.get(oldItem).title;
        String text=marker+"预算 #"+oldItem;
        long requestTurn=app.db.message(app.db.sessionOf(turn),"user",text,"ok");
        Mind.Result result=Mind.ask(app.keys,app.db,text,requestTurn,"",null,false);
        if(!result.reply().equals("缩短成功") || budgetCalls!=2)throw new AssertionError("budget retry");
        String archiveQuestion="保研材料清单"+marker+"归档预算";
        Mind.Result lookup=Mind.ask(app.keys,app.db,"查归档："+archiveQuestion,turn,"",null,false);
        if(archiveLimitCalls!=2 || lookup.archiveMatches()==null || !lookup.archiveMatches().contains(oldItem) || !lookup.reply().equals("归档缩短成功"))
            throw new AssertionError("archive retry");
        try{Mind.ask(app.keys,app.db,"字".repeat(25000),turn,"",null,false);throw new AssertionError("oversize accepted");}
        catch(IllegalArgumentException e){if(!e.getMessage().contains("分段"))throw e;}
        try{Mind.ask(app.keys,app.db,marker+"普通400",turn,"",null,false);throw new AssertionError("400 accepted");}
        catch(IOException e){if(rejectedCalls!=1 || !e.getMessage().contains("400"))throw e;}
    }
    int fileCalls(){return fileCalls;}
    boolean sentHistory(String body)throws JSONException{
        if(scheduleRequest==null)throw new AssertionError("no captured request");
        for(int i=0;i<scheduleRequest.length();i++){
            JSONObject message=scheduleRequest.getJSONObject(i);
            if(body.equals(message.optString("content")))return true;
        }
        return false;
    }
    public String scheduleSummary() throws JSONException {
        if(scheduleRequest==null)throw new AssertionError("no captured schedule query");
        for(int n=0;n<scheduleRequest.length();n++){
            String content=scheduleRequest.getJSONObject(n).optString("content");
            if(content.startsWith("【本机日程摘要"))return content;
        }
        return null;
    }
    public final String marker="接入验收"+System.nanoTime();
    private final String recoveredTitle="交项目报告"+marker;
    private final String reminderCommand="18秒后提醒我"+recoveredTitle;
    private final String emptyBatchCommand="明天下午三点提醒我交实验报告"+marker;
    private volatile int emptyBatches;
    private volatile int reminderAnswers,reminderCorrections;
    private volatile boolean image,chat,scopeChecked;
    private volatile int firstReplies, corrections, proseRequests, httpFailures, validRequests;
    private final boolean checkAlarm;

    public ProfileFixture(Shiyu app,boolean checkAlarm)throws Exception{
        this.app=app;
        this.checkAlarm=checkAlarm;
        for(String name:Arrays.asList("provider","vision"))
            previous.put(name,app.getSharedPreferences(name,Context.MODE_PRIVATE).getAll());
        server=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));
        worker=new Thread(this::serve,"profile-fixture");
        worker.start();
    }
    public String base(){return "http://127.0.0.1:"+server.getLocalPort();}
    public void seedArchive()throws Exception{
        var sql=app.org.sql();
        sql.beginTransaction();
        try{
            sql.execSQL("INSERT INTO category SELECT ?,'blue',coalesce(max(position),-1)+1 FROM category",new Object[]{marker+"分类"});
            var old=new Ledger.Item();
            old.title="保研材料清单"+marker;old.kind="note";old.done=true;
            old.detail="归档正文".repeat(200)+"纸质版在蓝色文件袋";
            old.metadata=new JSONObject().put("tags",new JSONArray().put("远航标签")).toString();
            app.db.save(old);
            for(int n=0;n<121;n++){
                var other=new Ledger.Item();
                other.title="无关占位"+marker+n;other.kind="note";app.db.save(other);
            }
            if(app.db.contextItems(0,0).stream().anyMatch(item->item.id==old.id))
                throw new AssertionError("fixture still in generic catalog");
            for(String q:new String[]{"保研材料清单","远航标签","蓝色文件袋"}){
                var hit=ArchiveLookup.find(app.db,q).get(0);
                if(hit.item().id!=old.id || (q.equals("蓝色文件袋")&&!hit.detail().contains(q)))
                    throw new AssertionError("archive search by "+q);
            }
            sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
    }
    private static String line(InputStream in)throws IOException{
        StringBuilder result=new StringBuilder();
        for(int b;(b=in.read())!=-1 && b!='\n';){
            if(b!='\r')result.append((char)b);
            if(result.length()>8192)throw new IOException("header limit");
        }
        return result.toString();
    }
    private void serve(){
        try{
            while(!server.isClosed())try(Socket socket=server.accept()){
                socket.setSoTimeout(5000);
                InputStream in=new BufferedInputStream(socket.getInputStream());
                String[] start=line(in).split(" ");
                Map<String,String> headers=new HashMap<>();
                for(String header;!(header=line(in)).isEmpty();){
                    int n=header.indexOf(':');
                    headers.put(header.substring(0,n).toLowerCase(Locale.ROOT),header.substring(n+1).trim());
                }
                int length=Integer.parseInt(headers.getOrDefault("content-length","0"));
                if(length<0||length>1024*1024)throw new IOException("body limit");
                byte[] bytes=new byte[length];new DataInputStream(in).readFully(bytes);
                String path=start[1], auth=headers.getOrDefault("authorization","");
                JSONObject data=new JSONObject();
                int status=200;
                if(path.startsWith("/wrong/")){
                    if(!auth.isEmpty())throw new AssertionError("key crossed endpoints");
                    scopeChecked=true;status=401;
                }else if(path.equals("/manual/models")){status=404;}
                else if(path.startsWith("/slow/")){Thread.sleep(400);data.put("data",new JSONArray().put(new JSONObject().put("id","stale")));}
                else{
                    boolean visual=path.startsWith("/vision/");
                    String expected="Bearer "+(visual?"fixture-v":"fixture-t");
                    if(!expected.equals(auth))status=401;
                    else if(path.endsWith("/models")){
                        if(!"GET".equals(start[0]))throw new AssertionError("models method");
                        String id=visual?"fixture-vision":"fixture-text";
                        data.put("data",new JSONArray().put(new JSONObject().put("id",id)).put(new JSONObject().put("id",id)));
                    }else if(path.endsWith("/chat/completions") && "POST".equals(start[0])){
                        JSONObject req=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
                        JSONArray messages=req.getJSONArray("messages");
                        Object prompt=messages.getJSONObject(messages.length()-1).get("content");
                        String answer;
                        if(visual){
                            JSONArray parts=(JSONArray)prompt;
                            String url=parts.getJSONObject(1).getJSONObject("image_url").getString("url");
                            if(!url.startsWith("data:image/png;base64,")||messages.length()!=1)throw new AssertionError("synthetic image");
                            image=true;answer="蓝色";
                        }else if(prompt instanceof String body && body.startsWith(marker+"预算 #")){
                            int size=0;
                            for(int i=0;i<messages.length();i++)size+=messages.getJSONObject(i).getString("content").length();
                            if(size>ModelContext.LIMIT || !messages.getJSONObject(0).getString("content").contains(requiredTitle))
                                throw new AssertionError("lost explicit item or exceeded limit");
                            if(++budgetCalls==1){
                                firstPrompt=body;firstSize=size;status=400;
                                data.put("error",new JSONObject().put("code","context_length_exceeded"));
                            }else if(budgetCalls!=2 || !body.equals(firstPrompt) || size>=firstSize)
                                throw new AssertionError("same context sent again");
                            answer="{\"reply\":\"缩短成功\",\"items\":[]}";
                        }else if((marker+"普通400").equals(prompt)){rejectedCalls++;status=400;answer="";
                        }else if(prompt instanceof String body && body.startsWith(marker+"补选重试\n")){
                            if(!body.contains("synthetic attachment"))throw new AssertionError("selected file missing");
                            fileCalls++;answer=new JSONObject().put("reply",marker+"重试成功")
                                .put("items",new JSONArray().put(new JSONObject().put("title",marker+"补选整理卡").put("kind","note"))).toString();
                        }else if(prompt instanceof String lookup && lookup.startsWith("{") && new JSONObject(lookup).has("匹配记录")){
                            if(new JSONObject(lookup).getString("问题").equals("保研材料清单"+marker+"归档预算")){
                                if(++archiveLimitCalls==1){archiveFirstSize=lookup.length();status=422;data.put("error",new JSONObject().put("code","context_length_exceeded"));}
                                else if(archiveLimitCalls!=2 || lookup.length()>=archiveFirstSize)throw new AssertionError("archive request did not shrink");
                                answer="归档缩短成功";
                            }else{
                            if(messages.length()!=2 || !lookup.contains("保研材料清单"+marker) || lookup.contains("无关占位"))
                                throw new AssertionError("archive search included wrong context");
                            answer=new JSONObject().put("reply","已找到旧清单。"+marker)
                                .put("items",new JSONArray().put(new JSONObject().put("kind","task").put("title","不可保存"))).toString();
                            }
                        }else if(prompt instanceof String text && text.contains(marker+"问课")){
                            scheduleRequest=messages;
                            answer=new JSONObject().put("reply",marker+"核对完成").put("items",new JSONArray()).toString();
                        }else if((marker+"自定义归类").equals(prompt)){
                            if(!messages.getJSONObject(0).getString("content").contains(marker+"分类"))throw new AssertionError("empty category missing from prompt");
                            answer=new JSONObject().put("reply","已整理。").put("items",new JSONArray().put(new JSONObject()
                                .put("title",marker+"整理卡").put("kind","note").put("category",marker+"分类"))).toString();
                        }else if(marker.equals(prompt)){
                            firstReplies++;
                            answer="已识别到一项工作安排。";
                        }else if((marker+"停止").equals(prompt)){
                            socket.setSoTimeout(5000);
                            if(in.read()!=-1)throw new AssertionError("cancelled connection received more data");
                            continue;
                        }else if(prompt instanceof String text && text.startsWith("{") && new JSONObject(text).has("上次可见回复")){
                            JSONObject material=new JSONObject(text);
                            if(messages.length()!=2 || messages.toString().contains("以下是尚待确认的标题")
                                    || messages.toString().contains("data:image/"))throw new AssertionError("correction context");
                            if(marker.equals(material.getString("原始输入"))){
                                corrections++;
                                OffsetDateTime now=OffsetDateTime.now(ZoneOffset.ofHours(8));
                                JSONObject item=new JSONObject().put("kind","待办").put("category","工作")
                                    .put("title",marker).put("endAt",now.plusDays(1).plusHours(3).withNano(0).toString())
                                    .put("remindAt",now.plusDays(1).withNano(0).toString());
                                chat=true;
                                answer="整理如下\n```json\n"+new JSONObject().put("reply","确认"+marker)
                                    .put("items",new JSONArray().put(new JSONObject().put("id",-23)).put(item))+"\n```";
                            }else if(reminderCommand.equals(material.getString("原始输入"))){
                                reminderCorrections++;answer="我理解你的安排。"+marker;
                            }else{proseRequests++;answer="第二次自然语言回复。";}
                        }else if(reminderCommand.equals(prompt)){reminderAnswers++;answer="你想按时提交项目报告。"+marker;}
                        else if(emptyBatchCommand.equals(prompt)){emptyBatches++;answer="{\"reply\":\"知道了。\",\"items\":[]}";}
                        else if((marker+"正常").equals(prompt)){validRequests++;answer="{\"reply\":\"明白了。\",\"items\":[]}";}
                        else if((marker+"闲聊").equals(prompt)){proseRequests++;answer="可以先休息一下。";}
                        else if((marker+"限流").equals(prompt)){httpFailures++;status=429;answer="";}
                        else if((marker+"拒答").equals(prompt)){httpFailures++;answer="";
                        }else if("仅回复 OK。".equals(prompt)){
                            if(messages.length()!=1)throw new AssertionError("test history");answer="OK";
                        }else{throw new AssertionError("unexpected request");}
                        Object content="OK".equals(answer)?answer:new JSONArray().put(new JSONObject().put("type","text").put("text",answer));
                        JSONObject message=new JSONObject().put("content",content);
                        if((marker+"拒答").equals(prompt))message.put("refusal","fixture refusal");
                        data.put("choices",new JSONArray().put(new JSONObject().put("message",message)));
                    }else status=404;
                }
                byte[] payload=data.toString().getBytes(StandardCharsets.UTF_8);
                OutputStream out=socket.getOutputStream();
                out.write(("HTTP/1.1 "+status+" Fixture\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: "+payload.length+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                out.write(payload);out.flush();
            }
        }catch(Throwable e){if(!server.isClosed()){failure=e;android.util.Log.e("ProfileFixture","Synthetic provider failed",e);}}
    }
    public void verify()throws Exception{
        if(failure!=null)throw new AssertionError("fixture",failure);
        if(!chat||!image||!scopeChecked)throw new AssertionError("provider flow");
        if(firstReplies!=1||corrections!=1)throw new AssertionError("duplicate organization request");
        if(reminderAnswers!=2||reminderCorrections!=2||!app.db.hasOpenTitle(recoveredTitle))
            throw new AssertionError("recovered reminder or duplicate check");
        Mind.Result valid=Mind.ask(app.keys,app.db,marker+"正常",0,"",null,false);
        if(validRequests!=1||proseRequests!=0||!"明白了。".equals(valid.reply())||!valid.items().isEmpty())
            throw new AssertionError("valid chat needs just one request");
        long emptyTurn=app.db.message("user",emptyBatchCommand,"ok");
        Mind.Result missing=Mind.ask(app.keys,app.db,emptyBatchCommand,emptyTurn,"",null,false);
        if(emptyBatches!=1 || proseRequests!=0 || missing.items().size()!=1 ||
                !missing.items().get(0).category.equals("学习/课程") || missing.items().get(0).source!=emptyTurn)
            throw new AssertionError("structured empty batch recovered without another request");
        Mind.Result fallback=Mind.ask(app.keys,app.db,marker+"闲聊",0,"",null,false);
        if(proseRequests!=2||!fallback.reply().contains("可以先休息一下")||!fallback.items().isEmpty())
            throw new AssertionError("plain conversation fallback");
        try{
            Mind.ask(app.keys,app.db,marker+"限流",0,"",null,false);
            throw new AssertionError("expected rate limit");
        }catch(IOException e){if(!e.getMessage().contains("429")||httpFailures!=1)throw e;}
        try{
            Mind.ask(app.keys,app.db,marker+"拒答",0,"",null,false);
            throw new AssertionError("expected refusal");
        }catch(IOException e){if(!e.getMessage().contains("未能回答")||httpFailures!=2)throw e;}
        ArrangementAudit.run();
        if(checkAlarm)verifyReminder();
    }
    private void verifyReminder()throws Exception{
        Ledger.Item item=app.db.list("title=?",recoveredTitle).get(0);
        NotificationManager notifications=app.getSystemService(NotificationManager.class);
        if(!Bells.permitted(app)||!Bells.precise(app)||System.currentTimeMillis()>=item.due)
            throw new AssertionError("notification test needs permission and a future due time");
        while(System.currentTimeMillis()<item.due+12000){
            for(var active:notifications.getActiveNotifications()){
                if(!("item-"+item.id).equals(active.getTag()))continue;
                String title=active.getNotification().extras.getString(Notification.EXTRA_TITLE);
                if(!recoveredTitle.equals(title)||active.getPostTime()<item.due)throw new AssertionError("wrong reminder");
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("confirmed AI reminder did not arrive");
    }
    public void close()throws Exception{
        server.close();worker.join(2000);
        app.org.sql().delete("category","name=?",new String[]{marker+"分类"});
        app.org.sql().execSQL("DELETE FROM msg WHERE id IN (SELECT archive_turn FROM msg WHERE archive_turn IS NOT NULL AND instr(body,?)>0)",new Object[]{marker});
        app.org.sql().delete("item","title=? OR title LIKE ?",new String[]{"保研材料清单"+marker,"无关占位"+marker+"%"});
        for(var record:app.db.list("title IN (?,?)",marker,recoveredTitle)){Bells.cancel(app,record.id);app.db.remove(record.id);}
        app.org.sql().execSQL("DELETE FROM draft WHERE source IN (SELECT id FROM msg WHERE instr(body,?)>0)",new Object[]{marker});
        app.org.sql().delete("msg","instr(body,?)>0",new String[]{marker});
        for(var entry:previous.entrySet()){
            SharedPreferences.Editor editor=app.getSharedPreferences(entry.getKey(),0).edit().clear();
            for(var p:entry.getValue().entrySet()){
                if(p.getValue() instanceof String text)editor.putString(p.getKey(),text);
                else if(p.getValue() instanceof Boolean flag)editor.putBoolean(p.getKey(),flag);
                else throw new AssertionError("unexpected preference type");
            }
            if(!editor.commit())throw new IOException("restore failed");
        }
    }
}
