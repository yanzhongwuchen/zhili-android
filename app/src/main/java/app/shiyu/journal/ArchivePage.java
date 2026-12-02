package app.shiyu.journal;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class ArchivePage {
    static final int SIZE=40;
    private static String tagKey(String tag){
        return "|"+Base64.encodeToString(tag.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP)+"|";
    }
    static void index(ContentValues v,String title,String detail,String category,String metadata){
        StringBuilder words=new StringBuilder(title).append(' ').append(detail).append(' ').append(category);
        StringBuilder keys=new StringBuilder();
        JSONArray tags=Organizer.object(metadata).optJSONArray("tags");
        if(tags!=null)for(int n=0;n<tags.length();n++){
            String tag=tags.optString(n);
            words.append(' ').append(tag);keys.append(tagKey(tag));
        }
        v.put("search_text",words.toString().toLowerCase(Locale.ROOT));
        v.put("tag_keys",keys.toString());
    }
    static void reindex(SQLiteDatabase db,String category){
        try(Cursor rows=db.rawQuery("SELECT id,title,detail,category,metadata FROM item"+
                (category==null?"":" WHERE category=?")+" ORDER BY id",category==null?null:new String[]{category})){
            while(rows.moveToNext()){
                ContentValues v=new ContentValues();
                index(v,rows.getString(1),rows.getString(2),rows.getString(3),rows.getString(4));
                db.update("item",v,"id=?",new String[]{rows.getString(0)});
            }
        }
    }
    static JSONObject read(Ledger ledger,JSONObject p)throws JSONException{
        StringBuilder sql=new StringBuilder("SELECT "+Ledger.ITEM_FIELDS+",(SELECT value FROM archive_revision) AS rev FROM item WHERE 1");
        List<String> args=new ArrayList<>();
        for(String field:new String[]{"category","kind"})if(!p.optString(field).isEmpty()){
            sql.append(" AND ").append(field).append("=?");args.add(p.getString(field));
        }
        if(!p.optString("tag").isEmpty()){sql.append(" AND instr(tag_keys,?)>0");args.add(tagKey(p.getString("tag")));}
        if(!p.optString("query").isEmpty()){sql.append(" AND instr(search_text,?)>0");args.add(p.getString("query").toLowerCase(Locale.ROOT));}
        int offset=Math.max(0,p.optInt("offset"));
        args.add(Integer.toString(offset));
        sql.append(" ORDER BY done,(due=0),due,id DESC LIMIT 41 OFFSET ?");
        JSONArray items=new JSONArray();
        try(Cursor c=ledger.getReadableDatabase().rawQuery(sql.toString(),args.toArray(new String[0]))){
            long revision=c.moveToFirst()?c.getLong(c.getColumnIndexOrThrow("rev")):
                android.database.DatabaseUtils.longForQuery(ledger.getReadableDatabase(),"SELECT value FROM archive_revision",null);
            if(revision!=p.optLong("revision",revision))return new JSONObject().put("stale",true);
            c.moveToPosition(-1);
            while(items.length()<SIZE&&c.moveToNext())items.put(Organizer.json(new Ledger.Item(c)));
            return new JSONObject().put("items",items).put("more",c.moveToNext());
        }
    }
}
