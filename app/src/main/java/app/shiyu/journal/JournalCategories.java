package app.shiyu.journal;

import android.database.Cursor;
import java.util.*;

final class JournalCategories {
    private static final Set<String> DEFAULTS=new HashSet<>(Arrays.asList("学习/课程","工作","生活","灵感笔记","习惯","清单"));
    final LinkedHashSet<String> names=new LinkedHashSet<>();
    final Map<String,String> aliases=new HashMap<>();
    final Set<String> defined=new LinkedHashSet<>();
    JournalCategories(Ledger ledger){
        var db=ledger.getReadableDatabase();
        try(Cursor rows=db.rawQuery("SELECT name FROM category ORDER BY position,name",null)){
            while(rows.moveToNext())names.add(rows.getString(0));
            defined.addAll(names);
        }
        try(Cursor rows=db.rawQuery("SELECT alias,name FROM category_alias",null)){
            while(rows.moveToNext())aliases.put(rows.getString(0),rows.getString(1));
        }
        // Manually entered categories also appear in the user's category picker.
        try(Cursor rows=db.rawQuery("SELECT DISTINCT category FROM item ORDER BY category",null)){
            while(rows.moveToNext()){
                String name=rows.getString(0);
                if(defined.contains(name)||!defined.contains(aliases.get(name)))names.add(name);
            }
        }
    }
    private String current(String name){
        if(defined.contains(name))return name;
        String target=aliases.get(name);
        return target!=null&&names.contains(target)?target:names.contains(name)?name:null;
    }
    String choose(Ledger.Item item){
        String text=item.title+" "+item.detail;
        if(defined.contains(item.category)&&!DEFAULTS.contains(item.category))return item.category;
        String explicit=null;
        for(String name:defined)if(!DEFAULTS.contains(name)&&text.contains(name)&&(explicit==null||name.length()>explicit.length()))explicit=name;
        if(explicit!=null&&item.id==0)return explicit;
        for(String suggestion:new String[]{item.category,Pocket.category(text),"生活"}){
            String name=current(suggestion);
            if(name!=null)return name;
        }
        return names.isEmpty()?"生活":names.iterator().next();
    }
}
