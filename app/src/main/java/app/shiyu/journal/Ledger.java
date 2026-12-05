package app.shiyu.journal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import org.json.JSONObject;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

final class Ledger extends SQLiteOpenHelper {
    static final String OPEN_TASKS = "done=0 AND kind IN ('task','checklist')";
    static final String ITEM_FIELDS="id,title,detail,category,kind,due,done,source,notified,version,metadata";

    // Keep local dates local. A time-zone change must not shift a date-only deadline.
    static String plannedTime(String kind, String metadata) {
        boolean event="event".equals(kind);
        if (!event && !"task".equals(kind) && !"checklist".equals(kind)) return null;
        JSONObject fields = Organizer.object(metadata);
        String[] keys=event?new String[]{"startAt","endAt","planDate"}:new String[]{"endAt","startAt","planDate"};
        for (String key : keys) {
            String raw = fields.optString(key);
            if (raw.isEmpty()) continue;
            try {
                return raw.length() == 10 ? LocalDate.parse(raw).toString() : LocalDateTime.parse(raw).toString();
            } catch (DateTimeParseException ignored) { /* Try the next field in a legacy record. */ }
        }
        return null;
    }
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
        void setArchivedAt(long timestamp) {
            JSONObject fields=Organizer.object(metadata);
            try {
                if(timestamp>0)fields.put("archivedAt",timestamp);
                else fields.remove("archivedAt");
            } catch(org.json.JSONException ex) { throw new IllegalStateException(ex); }
            metadata=fields.toString();
        }
        ContentValues values() {
            ContentValues v=new ContentValues();
            v.put("title",title); v.put("detail",detail); v.put("category",category); v.put("kind",kind);
            v.put("due",due); v.put("done",done); v.put("source",source); v.put("notified",notified);
            v.put("metadata",metadata);v.put("version",version+1);
            v.put("deadline_local",plannedTime(kind,metadata));
            ArchivePage.index(v,title,detail,category,metadata);
            return v;
        }
    }
    record Message(long id, String role, String body, String state, long at) {}
    Ledger(Context ctx) { super(ctx,"journal.db",null,10);setWriteAheadLoggingEnabled(true); }
    @Override public void onConfigure(SQLiteDatabase db) {db.setForeignKeyConstraintsEnabled(true);}
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE msg(id INTEGER PRIMARY KEY AUTOINCREMENT,role TEXT NOT NULL,body TEXT NOT NULL,state TEXT NOT NULL,at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE item(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,detail TEXT NOT NULL,category TEXT NOT NULL,kind TEXT NOT NULL,due INTEGER NOT NULL,done INTEGER NOT NULL,source INTEGER NOT NULL,notified INTEGER NOT NULL,version INTEGER NOT NULL)");
        createLinks(db);
        extend(db);
        createCategories(db);
        createNoticeLinks(db);
        addTaskDeadlines(db);
        addLookupIndexes(db);
        addArchiveAnswerColumn(db);
        addPortableSchema(db);
        addSessions(db);
    }
    private static void addLookupIndexes(SQLiteDatabase db){
        db.execSQL("CREATE INDEX item_alarm ON item(done,due)");
        db.execSQL("CREATE INDEX item_category ON item(category)");
        db.execSQL("CREATE TABLE archive_revision(value INTEGER NOT NULL)");
        db.execSQL("INSERT INTO archive_revision VALUES(1)");
        for(String event:new String[]{"INSERT","UPDATE","DELETE"}){
            db.execSQL("CREATE TRIGGER revision_after_"+event+" AFTER "+event+
                    " ON item BEGIN UPDATE archive_revision SET value=value+1; END");
        }
    }
    private static void addTaskDeadlines(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE item ADD COLUMN deadline_local TEXT");
        // Walk by primary key so updates do not change which records the cursor visits.
        try(Cursor c=db.rawQuery("SELECT id,kind,metadata FROM item WHERE kind IN ('task','checklist') ORDER BY id",null)){
            while(c.moveToNext()){
                String deadline=plannedTime(c.getString(1),c.getString(2));
                if(deadline!=null)db.execSQL("UPDATE item SET deadline_local=? WHERE id=?",new Object[]{deadline,c.getLong(0)});
            }
        }
        db.execSQL("CREATE INDEX task_deadlines ON item(deadline_local,id DESC) WHERE "+OPEN_TASKS);
        db.execSQL("CREATE INDEX task_reminder_order ON item((due=0),due,id DESC) WHERE "+OPEN_TASKS+" AND deadline_local IS NULL");
    }
    private static void createNoticeLinks(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE course_notice(id TEXT PRIMARY KEY,item_id INTEGER NOT NULL REFERENCES item(id) ON DELETE CASCADE)");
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
    private static void addArchiveAnswerColumn(SQLiteDatabase db){
        db.execSQL("ALTER TABLE msg ADD COLUMN archive_turn INTEGER");
    }
    private static void addPortableSchema(SQLiteDatabase db){
        db.execSQL("CREATE TABLE category_alias(alias TEXT PRIMARY KEY,name TEXT NOT NULL)");
        db.execSQL("INSERT INTO category_alias VALUES('学习','学习/课程'),('灵感','灵感笔记'),('健康','生活')");
        db.execSQL("CREATE TABLE transfer_pending(id INTEGER PRIMARY KEY, payload TEXT NOT NULL)");
        db.execSQL("CREATE TABLE transfer_alarm(id INTEGER PRIMARY KEY)");
        db.execSQL("ALTER TABLE item ADD COLUMN search_text TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE item ADD COLUMN tag_keys TEXT NOT NULL DEFAULT ''");
        db.execSQL("CREATE INDEX archive_order ON item(done,(due=0),due,id DESC)");
        ArchivePage.reindex(db,null);
    }
    public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) {
        if(oldVersion==1) {
            createLinks(db);
            // The old schema stores the original user message, but no reliable ID for its reply.
            db.execSQL("INSERT INTO message_item SELECT m.id,i.id FROM item i JOIN msg m ON m.id=i.source WHERE m.role='user'");
        }
        if(oldVersion<=2)extend(db);
        if(oldVersion<=3)createCategories(db);
        if(oldVersion<5)createNoticeLinks(db);
        if(oldVersion<6)addTaskDeadlines(db);
        if(oldVersion<7)addLookupIndexes(db);
        if(oldVersion<8){
            addArchiveAnswerColumn(db);
            try(Cursor rows=db.rawQuery("SELECT id,metadata FROM item WHERE kind='event' ORDER BY id",null)){
                while(rows.moveToNext()){
                    String planned=plannedTime("event",rows.getString(1));
                    if(planned!=null)db.execSQL("UPDATE item SET deadline_local=? WHERE id=?",new Object[]{planned,rows.getLong(0)});
                }
            }
        }
        if(oldVersion<9)addPortableSchema(db);
        if(oldVersion<10)addSessions(db);
    }
    private static void addSessions(SQLiteDatabase db){
        db.execSQL("ALTER TABLE msg ADD COLUMN session_id INTEGER NOT NULL DEFAULT 1 CHECK(session_id>0)");
        db.execSQL("CREATE TABLE chat_state(active INTEGER NOT NULL CHECK(active>0))");
        db.execSQL("INSERT INTO chat_state VALUES(1)");
        db.execSQL("CREATE INDEX messages_by_session ON msg(session_id,id)");
    }
    long currentSession(){
        return android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT active FROM chat_state",null);
    }
    long sessionOf(long turn){
        return android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT session_id FROM msg WHERE id=?",new String[]{Long.toString(turn)});
    }
    // Keep each question and its reply together. Never repartition existing history.
    long beginTurn(String body,boolean extractHistory){
        SQLiteDatabase sql=getWritableDatabase();
        sql.beginTransaction();
        try{
            long session=currentSession();
            boolean split=false;
            try(Cursor rows=sql.rawQuery("SELECT COUNT(*),COALESCE(SUM(size),0) FROM (SELECT length(body) AS size FROM msg WHERE session_id=? ORDER BY id DESC LIMIT 24)",new String[]{Long.toString(session)})){
                rows.moveToFirst();
                split=!extractHistory && rows.getInt(0)>0 &&
                    (rows.getInt(0)>=24 || rows.getLong(1)+body.length()>16000);
            }
            if(split){
                sql.execSQL("UPDATE chat_state SET active=active+1");
                session++;
            }
            long turn=message(session,"user",body,"pending");
            sql.setTransactionSuccessful();
            return turn;
        }finally{sql.endTransaction();}
    }
    void deleteSession(long session){
        SQLiteDatabase sql=getWritableDatabase();
        sql.beginTransaction();
        String[] key={Long.toString(session)};
        String messages="(SELECT id FROM msg WHERE session_id=?)";
        try{
            sql.delete("attachment","message IN "+messages,key);
            sql.delete("draft","source IN "+messages,key);
            sql.delete("draft","reply IN "+messages,key);
            sql.execSQL("UPDATE item SET source=0,version=version+1 WHERE source IN "+messages,key);
            sql.execSQL("UPDATE chat_state SET active=active+1 WHERE active=?",key);
            sql.delete("msg","session_id=?",key); // message_item cascades; saved items and reminders survive.
            sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
    }
    List<Long> reviewIds(boolean firstOnly){
        java.time.ZoneId zone=java.time.ZoneId.systemDefault();
        LocalDate tomorrow=LocalDate.now(zone).plusDays(1);
        String query="SELECT id FROM item WHERE done=0 AND kind IN ('task','event','checklist') AND "+
                "(deadline_local<? OR (deadline_local IS NULL AND due<?))"+(firstOnly?" LIMIT 1":"");
        List<Long> result=new ArrayList<>();
        try(Cursor rows=getReadableDatabase().rawQuery(query,new String[]{tomorrow.toString(),
                Long.toString(tomorrow.atStartOfDay(zone).toInstant().toEpochMilli())})){
            while(rows.moveToNext())result.add(rows.getLong(0));
        }
        return result;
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
        return message(currentSession(),role,body,state);
    }
    long message(long session,String role,String body,String state) {
        ContentValues v=new ContentValues(); v.put("session_id",session);v.put("role",role); v.put("body",body); v.put("state",state); v.put("at",System.currentTimeMillis());
        return getWritableDatabase().insertOrThrow("msg",null,v);
    }
    void status(long id,String state) {
        ContentValues v=new ContentValues(); v.put("state",state);
        getWritableDatabase().update("msg",v,"id=?",new String[]{String.valueOf(id)});
    }
    List<Message> recent(int limit) {
        return recentInSession(currentSession(),Long.MAX_VALUE,limit);
    }
    List<Message> recentThrough(long turn,int limit) {
        if(turn==0)return java.util.Collections.emptyList();
        return recentInSession(sessionOf(turn),turn,limit);
    }
    private List<Message> recentInSession(long session,long turn,int limit){
        ArrayList<Message> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM (SELECT * FROM msg WHERE session_id=? AND id<=? ORDER BY id DESC LIMIT ?) ORDER BY id",new String[]{""+session,""+turn,""+limit})){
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
    boolean hasOpenTitle(String title) {
        SQLiteDatabase sql=getReadableDatabase();
        try(Cursor c=sql.rawQuery("SELECT 1 FROM item WHERE done=0 AND title=? LIMIT 1",new String[]{title})){
            if(c.moveToFirst())return true;
        }
        try(Cursor c=sql.rawQuery("SELECT payload FROM draft",null)){
            while(c.moveToNext())if(title.equals(Organizer.object(c.getString(0)).optString("title")))return true;
        }
        return false;
    }
    List<Item> namedItems(String utterance){
        LinkedHashMap<Long,Item> items=new LinkedHashMap<>();
        java.util.regex.Matcher ids=java.util.regex.Pattern.compile("#([1-9][0-9]{0,17})(?![0-9])").matcher(utterance);
        Set<Long> lookedUp=new HashSet<>();
        while(ids.find() && lookedUp.size()<24 && items.size()<12){
            long id=Long.parseLong(ids.group(1));
            if(!lookedUp.add(id))continue;
            Item item=get(id);
            if(item!=null)items.put(item.id,item);
        }
        String q=Mind.clip(utterance,2400);
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+ITEM_FIELDS+" FROM item WHERE length(title)>1 AND instr(lower(?),lower(title))>0 ORDER BY length(title) DESC,id DESC LIMIT 12",new String[]{q})){
            while(c.moveToNext()){Item item=new Item(c);items.putIfAbsent(item.id,item);}
        }
        return new ArrayList<>(items.values());
    }
    List<Item> contextItems(long first,long last) {
        String sql="SELECT i.* FROM item i LEFT JOIN (SELECT item_id,MAX(message_id) AS last_msg FROM message_item WHERE message_id BETWEEN ? AND ? AND message_id IN (SELECT id FROM msg WHERE session_id=(SELECT session_id FROM msg WHERE id=?)) GROUP BY item_id) r ON r.item_id=i.id ORDER BY r.last_msg DESC,i.done,CASE WHEN i.due=0 THEN 1 ELSE 0 END,i.due,i.id DESC LIMIT 120";
        ArrayList<Item> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{""+first,""+last,""+last})){
            while(c.moveToNext()) result.add(new Item(c));
        }
        return result;
    }
    String source(long id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM msg WHERE id=?",new String[]{String.valueOf(id)})){return c.moveToFirst()?c.getString(0):"";}
    }
    List<Item> list(String where, String... args) {
        ArrayList<Item> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+ITEM_FIELDS+" FROM item WHERE "+where+" ORDER BY done,(due=0),due,id DESC",args)){
            while(c.moveToNext()) out.add(new Item(c));
        }
        return out;
    }
    Item get(long id) { List<Item> rows=list("id=?",String.valueOf(id)); return rows.isEmpty()?null:rows.get(0); }
    long save(Item item) {
        SQLiteDatabase db=getWritableDatabase();
        if(item.id==0) {
            item.setArchivedAt(System.currentTimeMillis());
            item.id=db.insertOrThrow("item",null,item.values());
        }
        else {
            // A notification can arrive while the editor is open or while the model is replying.
            Item current=get(item.id);
            if(current==null || current.version!=item.version) throw new IllegalStateException("事项刚被修改，请重新打开后再试。");
            item.setArchivedAt(Organizer.object(current.metadata).optLong("archivedAt"));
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
