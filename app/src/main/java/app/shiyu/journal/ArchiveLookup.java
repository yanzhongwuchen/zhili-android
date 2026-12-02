package app.shiyu.journal;

import android.database.Cursor;
import android.icu.text.BreakIterator;
import java.util.*;
import org.json.JSONArray;
import java.util.regex.Pattern;

final class ArchiveLookup {
    private static final int LIMIT=8;
    private static final Set<String> FILLER=new HashSet<>(Arrays.asList(
            "请问","帮我","查找","之前","以前","归档","记录","保存","一下","什么","哪些","有没有","内容","我的","还有","看看"));
    record Hit(Ledger.Item item,int score,String detail){}
    private static final Comparator<Hit> ORDER=Comparator.comparingInt(Hit::score)
            .thenComparingLong(hit->hit.item().id);
    private static final Pattern RECALL=Pattern.compile(
            "^(?:帮我|请)?(?:在归档[里中]?|查一下归档|查查归档|搜索归档|搜一下归档).+"
            +"|^(?:帮我|请)?(?:找找|查一下|找一下|翻一下|查找).*(?:清单|笔记|待办|记录|材料|归档).*"
            +"|.*(?:之前记的|以前存的|归档里的|之前保存的).*(?:什么|哪些|哪里|多少|在哪|[？?]).*",Pattern.DOTALL);

    static String question(String input){
        String s=input.trim();
        for(String prefix:new String[]{"请根据已归档的记录回答，不创建整理卡：","帮我在归档中查找：","查归档：","查归档:"})
            if(s.startsWith(prefix))return s.substring(prefix.length()).trim();
        if(RECALL.matcher(s).matches())return s;
        return null;
    }

    static List<Hit> find(Ledger db,String question){
        String query=Mind.clip(question.trim().toLowerCase(Locale.ROOT),400);
        if(query.isEmpty())return Collections.emptyList();
        Set<String> terms=new LinkedHashSet<>();
        terms.add(query);
        BreakIterator words=BreakIterator.getWordInstance(Locale.CHINA);
        words.setText(query);
        for(int start=words.first(),end=words.next();end!=BreakIterator.DONE;start=end,end=words.next()){
            String token=query.substring(start,end);
            if(token.length()>1 && Character.isLetterOrDigit(token.codePointAt(0)) && !FILLER.contains(token))terms.add(token);
        }
        PriorityQueue<Hit> best=new PriorityQueue<>(LIMIT,ORDER);
        try(Cursor rows=db.getReadableDatabase().rawQuery("SELECT "+Ledger.ITEM_FIELDS+" FROM item",null)){
            while(rows.moveToNext()){
                if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
                Ledger.Item item=new Ledger.Item(rows);
                String title=item.title.toLowerCase(Locale.ROOT),detail=item.detail.toLowerCase(Locale.ROOT);
                JSONArray labels=Organizer.object(item.metadata).optJSONArray("tags");
                String kind=switch(item.kind){
                    case "task"->"待办";case "event"->"日程";case "course"->"课程";case "idea"->"灵感";
                    case "note"->"笔记";case "habit"->"习惯";case "checklist"->"清单";default->"";
                };
                String tags=(item.category+" "+kind+" "+(labels==null?"":labels.toString())).toLowerCase(Locale.ROOT);
                int score=title.equals(query)?5000:title.length()>1 && query.contains(title)?2000:0;
                int offset=-1;
                for(String token:terms){
                    if(title.contains(token))score+=20;
                    if(tags.contains(token))score+=12;
                    int pos=detail.indexOf(token);
                    if(pos>=0){score+=5;if(offset<0)offset=pos;}
                }
                if(score==0)continue;
                if(best.size()==LIMIT && score<best.peek().score())continue;
                int from=Math.max(0,Math.min(offset,item.detail.length())-100);
                String excerpt=item.detail.substring(from,Math.min(from+700,item.detail.length()));
                best.offer(new Hit(item,score,(from>0?"…":"")+excerpt));
                if(best.size()>LIMIT)best.remove();
            }
        }
        List<Hit> sorted=new ArrayList<>(best);
        sorted.sort(ORDER.reversed());
        return sorted;
    }
}
