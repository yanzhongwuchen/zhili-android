package app.shiyu.journal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

final class Ledger extends SQLiteOpenHelper {
    static class Item {
        long id, due, source, version;
        String title="", detail="", category="生活", kind="task";
        String metadata="{}";
        boolean done, notified;
        Item() {}
        Item(Cursor c) {
            id=c.getLong(0); title=c.getString(1); detail=c.getString(2); category=c.getString(3);
            kind=c.getString(4); due=c.getLong(5); done=c.getInt(6)!=0; source=c.getLong(7);
            notified=c.getInt(8)!=0; version=c.getLong(9);
            metadata=c.getString(c.getColumnIndexOrThrow("metadata"));
        }
        ContentValues values() {
            ContentValues v=new ContentValues();
            v.put("title",title); v.put("detail",detail); v.put("category",category); v.put("kind",kind);
            v.put("due",due); v.put("done",done); v.put("source",source); v.put("notified",notified);
            v.put("metadata",metadata);v.put("version",version+1); return v;
        }
    }
    record Message(long id, String role, String body, String state, long at) {}
    Ledger(Context ctx) { super(ctx,"journal.db",null,4); }
    @Override public void onConfigure(SQLiteDatabase db) {db.setForeignKeyConstraintsEnabled(true);}
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE msg(id INTEGER PRIMARY KEY AUTOINCREMENT,role TEXT NOT NULL,body TEXT NOT NULL,state TEXT NOT NULL,at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE item(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,detail TEXT NOT NULL,category TEXT NOT NULL,kind TEXT NOT NULL,due INTEGER NOT NULL,done INTEGER NOT NULL,source INTEGER NOT NULL,notified INTEGER NOT NULL,version INTEGER NOT NULL)");
        createLinks(db);
        extend(db);
        createCategories(db);
    }
    private static void createCategories(SQLiteDatabase db){
        db.execSQL("CREATE TABLE category(name TEXT PRIMARY KEY,color TEXT NOT NULL,position INTEGER NOT NULL)");
        String[] names={"学习/课程","工作","生活","灵感笔记","习惯","清单"};
        String[] colors={"blue","indigo","green","violet","amber","rose"};
        for(int n=0;n<names.length;n++)db.execSQL("INSERT INTO category VALUES(?,?,?)",new Object[]{names[n],colors[n],n});
    }
    private static void extend(SQLiteDatabase db){
        db.execSQL("ALTER TABLE item ADD COLUMN metadata TEXT NOT NULL DEFAULT '{}'");
        db.execSQL("CREATE TABLE draft(id INTEGER PRIMARY KEY AUTOINCREMENT,reply INTEGER NOT NULL,source INTEGER NOT NULL,payload TEXT NOT NULL)");
        db.execSQL("CREATE TABLE attachment(message INTEGER PRIMARY KEY,uri TEXT NOT NULL,mime TEXT NOT NULL,name TEXT NOT NULL)");
    }
    private static void createLinks(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE message_item(message_id INTEGER NOT NULL REFERENCES msg(id) ON DELETE CASCADE, item_id INTEGER NOT NULL REFERENCES item(id) ON DELETE CASCADE, PRIMARY KEY(message_id,item_id))");
        db.execSQL("CREATE INDEX message_item_by_item ON message_item(item_id,message_id)");
    }
    public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) {
        if(oldVersion==1) {
            createLinks(db);
            // The old schema stores the original user message, but no reliable ID for its reply.
            db.execSQL("INSERT INTO message_item SELECT m.id,i.id FROM item i JOIN msg m ON m.id=i.source WHERE m.role='user'");
        }
        if(oldVersion<=2)extend(db);
        if(oldVersion<=3)createCategories(db);
    }
    void link(long messageId,long itemId) {
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO message_item VALUES (?,?)",new Object[]{messageId,itemId});
    }
    Map<Long,List<Item>> links(long first,long last) {
        Map<Long,List<Item>> result=new HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT i.*,l.message_id FROM message_item l JOIN item i ON i.id=l.item_id WHERE l.message_id BETWEEN ? AND ? ORDER BY l.message_id,l.rowid",new String[]{""+first,""+last})){
            while(c.moveToNext()) result.computeIfAbsent(c.getLong(c.getColumnIndexOrThrow("message_id")),id->new ArrayList<>()).add(new Item(c));
        }
        return result;
    }
    boolean hasPendingAlarm() {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT 1 FROM item WHERE done=0 AND due>0 AND notified=0 LIMIT 1",null)) {return c.moveToFirst();}
    }
    long message(String role,String body,String state) {
        ContentValues v=new ContentValues(); v.put("role",role); v.put("body",body); v.put("state",state); v.put("at",System.currentTimeMillis());
        return getWritableDatabase().insertOrThrow("msg",null,v);
    }
    void status(long id,String state) {
        ContentValues v=new ContentValues(); v.put("state",state);
        getWritableDatabase().update("msg",v,"id=?",new String[]{String.valueOf(id)});
    }
    List<Message> recent(int limit) {
        return recentThrough(Long.MAX_VALUE,limit);
    }
    List<Message> recentThrough(long turn,int limit) {
        ArrayList<Message> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM (SELECT * FROM msg WHERE id<=? ORDER BY id DESC LIMIT ?) ORDER BY id",new String[]{""+turn,""+limit})){
            while(c.moveToNext()) out.add(new Message(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4)));
        }
        return out;
    }
    String pendingTitles(){
        StringBuilder titles=new StringBuilder();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM draft ORDER BY id DESC LIMIT 80",null)){
            while(c.moveToNext())titles.append(Organizer.object(c.getString(0)).optString("title")).append('\n');
        }return titles.toString();
    }
    long countItems(){return android.database.DatabaseUtils.queryNumEntries(getReadableDatabase(),"item");}
    List<Item> contextItems(long first,long last) {
        String sql="SELECT i.* FROM item i LEFT JOIN (SELECT item_id,MAX(message_id) AS last_msg FROM message_item WHERE message_id BETWEEN ? AND ? GROUP BY item_id) r ON r.item_id=i.id ORDER BY r.last_msg DESC,i.done,CASE WHEN i.due=0 THEN 1 ELSE 0 END,i.due,i.id DESC LIMIT 120";
        ArrayList<Item> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{""+first,""+last})){
            while(c.moveToNext()) result.add(new Item(c));
        }
        return result;
    }
    String source(long id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM msg WHERE id=?",new String[]{String.valueOf(id)})){return c.moveToFirst()?c.getString(0):"";}
    }
    List<Item> list(String where, String... args) {
        ArrayList<Item> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM item WHERE "+where+" ORDER BY done, CASE WHEN due=0 THEN 1 ELSE 0 END,due,id DESC",args)){
            while(c.moveToNext()) out.add(new Item(c));
        }
        return out;
    }
    Item get(long id) { List<Item> rows=list("id=?",String.valueOf(id)); return rows.isEmpty()?null:rows.get(0); }
    long save(Item item) {
        SQLiteDatabase db=getWritableDatabase();
        if(item.id==0) item.id=db.insertOrThrow("item",null,item.values());
        else {
            // A notification can arrive while the editor is open or while the model is replying.
            Item current=get(item.id);
            if(current==null || current.version!=item.version) throw new IllegalStateException("事项刚被修改，请重新打开后再试。");
            item.notified=current.due==item.due && current.notified;
            if(db.update("item",item.values(),"id=? AND version=?",new String[]{""+item.id,""+item.version})!=1)
                throw new IllegalStateException("事项刚被修改，请重新打开后再试。");
        }
        item.version++; return item.id;
    }
    void remove(long id) {getWritableDatabase().delete("item","id=?",new String[]{String.valueOf(id)});}
    void delivered(long id,long due) {
        ContentValues v=new ContentValues(); v.put("notified",true);
        getWritableDatabase().update("item",v,"id=? AND due=? AND done=0",new String[]{""+id,""+due});
    }
}
