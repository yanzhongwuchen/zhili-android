package app.shiyu.journal;

import org.json.*;
import java.util.*;

/** Text-character budget plus a reserve per image. Actual tokenization belongs to the provider. */
final class ModelContext {
    static final int LIMIT=24000, IMAGE_RESERVE=1200;
    static final String TOO_LONG="本轮内容超过模型请求预算，请把文字或附件分段发送。";
    record Packed(JSONArray messages,Map<Long,Ledger.Item> allowed,int optionalSize) {}
    private final String instructions,input,pending;
    private final JournalTimetable.ChatContext schedule;
    private final JSONArray history,pictures;
    private final List<Ledger.Item> items;
    private final Set<Long> named;

    ModelContext(String instructions,String input,JSONArray pictures,JournalTimetable.ChatContext schedule,String pending,
                 JSONArray history,List<Ledger.Item> items,Set<Long> named){
        this.instructions=instructions;this.input=input;this.pictures=pictures;this.schedule=schedule;
        this.pending=pending;this.history=history;this.items=items;this.named=named;
    }
    static String excerpt(String text,int max){
        if(text.length()<=max)return text;
        String mark="…（节选）";
        if(max<mark.length())return "";
        int end=max-mark.length();
        if(end>0 && Character.isHighSurrogate(text.charAt(end-1)))end--;
        return text.substring(0,end)+mark;
    }
    Packed pack(boolean compact)throws JSONException{
        int images=pictures==null?0:pictures.length();
        int required=instructions.length()+input.length()+images*IMAGE_RESERVE+160+(schedule==null?0:schedule.getDateRange().length()+32);
        if(required>LIMIT)throw new IllegalArgumentException(TOO_LONG);
        int room=LIMIT-required;
        if(compact)room=Math.min(4000,room/3);
        StringBuilder catalog=new StringBuilder();
        Map<Long,Ledger.Item> allowed=new HashMap<>();
        // Explicit references take precedence over the general archive, including an older item outside the recent window.
        int used=appendItems(catalog,allowed,true,Math.min(room,compact?1400:4500),compact);
        room-=used;
        int reserved=schedule==null?0:schedule.getDateRange().length()+32;
        String agenda=schedule==null?"":schedule.summary(reserved+Math.min(room,compact?1500:9000));
        room-=Math.max(0,agenda.length()-reserved);
        ArrayDeque<JSONObject> recent=new ArrayDeque<>();
        int historyRoom=Math.min(room,compact?800:7000);
        for(int i=history.length()-1;i>=0 && historyRoom>32;i--){
            JSONObject m=history.getJSONObject(i);
            String body=excerpt(m.getString("content"),historyRoom-16);
            recent.addFirst(Mind.msg(m.getString("role"),body));
            int size=body.length()+16;room-=size;historyRoom-=size;
        }
        if(!compact)room-=appendItems(catalog,allowed,false,room,false);
        String drafts=excerpt(pending,Math.min(room,compact?0:1200));
        String system=instructions+"\n已存事项（按相关性节选）\n"+catalog+"\n待确认标题（节选）\n"+drafts;
        JSONArray messages=new JSONArray().put(Mind.msg("system",system));
        for(JSONObject m:recent)messages.put(m);
        if(!agenda.isEmpty())messages.put(Mind.msg("user","【本机日程摘要，仅供参考】\n"+agenda));
        if(images==0)messages.put(Mind.msg("user",input));
        else{
            JSONArray parts=new JSONArray().put(new JSONObject().put("type","text").put("text",input));
            for(int n=0;n<images;n++)parts.put(new JSONObject().put("type","image_url")
                .put("image_url",new JSONObject().put("url",pictures.getString(n))));
            messages.put(new JSONObject().put("role","user").put("content",parts));
        }
        return new Packed(messages,allowed,agenda.length()+catalog.length()+drafts.length()+recent.stream().mapToInt(m->m.optString("content").length()+16).sum());
    }
    private int appendItems(StringBuilder catalog,Map<Long,Ledger.Item> allowed,boolean explicit,int budget,boolean compact)throws JSONException{
        int used=0;
        for(Ledger.Item i:items){
            if(named.contains(i.id)!=explicit || budget-used<40)continue;
            JSONObject row=Organizer.json(i).put("detail",excerpt(i.detail,compact?120:400))
                .put("remindAt",i.due==0?JSONObject.NULL:Mind.clock(i.due));
            String line=row.toString();
            if(line.length()>Math.min(1800,budget-used-1))
                line=new JSONObject().put("id",i.id).put("kind",i.kind).put("title",excerpt(i.title,240)).toString();
            if(line.length()+1>budget-used)continue;
            catalog.append(line).append('\n');used+=line.length()+1;
            allowed.put(i.id,i);
        }
        return used;
    }
}
