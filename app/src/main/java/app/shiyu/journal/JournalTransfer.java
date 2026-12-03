package app.shiyu.journal;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.zip.*;

/** Only the columns below are portable. Keys, WebView storage and Android URI grants stay on-device. */
final class JournalTransfer {
    static final long ZIP_LIMIT=256L*1024*1024;
    private static final long COURSE_LIMIT=32L*1024*1024;
    private static final int ROW_LIMIT=8*1024*1024;
    private static final String JOURNAL="journal.jsonl", MANIFEST="manifest.json";
    private static final Map<String,String[]> TABLES=new LinkedHashMap<>();
    static {
        table("msg","id role body state at archive_turn session_id");
        table("item","id title detail category kind due done source notified version metadata");
        table("category","name color position");
        table("category_alias","alias name");
        table("draft","id reply source payload");
        table("attachment","message uri mime name");
        table("message_item","message_id item_id");
        table("course_notice","id item_id");
    }
    private static void table(String name,String columns){TABLES.put(name,columns.split(" "));}
    private static String digest(byte[] bytes){
        StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
    private static String portableUri(String raw){
        try{URI uri=URI.create(raw);if("https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null)return raw;}
        catch(IllegalArgumentException ignored){}
        return "";
    }
    private static JSONArray values(Cursor c,String table){
        JSONArray row=new JSONArray();
        for(int i=0;i<c.getColumnCount();i++){
            if(c.isNull(i))row.put(JSONObject.NULL);
            else if(c.getType(i)==Cursor.FIELD_TYPE_INTEGER)row.put(c.getLong(i));
            else row.put(table.equals("attachment")&&c.getColumnName(i).equals("uri")?portableUri(c.getString(i)):c.getString(i));
        }
        return row;
    }
    static void write(Shiyu app,File destination)throws Exception{
        PortableCourses.exclusive(app,()->{
            SQLiteDatabase db=app.org.sql();
            if(app.restoring || DatabaseUtils.queryNumEntries(db,"transfer_pending")!=0)
                throw new IOException("请先完成正在进行的恢复，再备份数据");
            db.beginTransactionNonExclusive();
            try(FileOutputStream file=new FileOutputStream(destination);ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(file))){
                JSONObject counts=new JSONObject();
                MessageDigest sha=MessageDigest.getInstance("SHA-256");
                zip.putNextEntry(new ZipEntry(JOURNAL));
                long total=0;
                for(var table:TABLES.entrySet()){
                    long count=0;
                    try(Cursor c=db.query(table.getKey(),table.getValue(),null,null,null,null,"rowid")){
                        while(c.moveToNext()){
                            byte[] line=(new JSONArray().put(table.getKey()).put(values(c,table.getKey())).toString()+"\n").getBytes(StandardCharsets.UTF_8);
                            if(line.length>ROW_LIMIT)throw new IOException("单条记录超过备份容量");
                            total+=line.length;
                            if(total>ZIP_LIMIT)throw new IOException("归档超过单份备份容量");
                            zip.write(line);sha.update(line);count++;
                        }
                    }
                    counts.put(table.getKey(),count);
                }
                zip.closeEntry();
                JSONObject header=new JSONObject().put("format","zhili-local").put("version",2).put("currentSession",app.db.currentSession()).put("counts",counts)
                        .put("journalSha256",digest(sha.digest())).put("options",app.org.options())
                        .put("courses",PortableCourses.snapshot(app));
                byte[] bytes=header.toString().getBytes(StandardCharsets.UTF_8);
                if(bytes.length>COURSE_LIMIT)throw new IOException("课表超过单份备份容量");
                zip.putNextEntry(new ZipEntry(MANIFEST));zip.write(bytes);zip.closeEntry();
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            return null;
        });
    }
    static void copy(InputStream in,OutputStream out,long limit)throws IOException{
        if(in==null||out==null)throw new IOException("无法打开所选文件");
        byte[] buffer=new byte[32768];long total=0;
        for(int n;(n=in.read(buffer))!=-1;){
            if((total+=n)>limit)throw new IOException("备份文件过大");
            out.write(buffer,0,n);
        }
    }
    private static JSONObject header(ZipFile zip)throws Exception{
        ZipEntry entry=zip.getEntry(MANIFEST);
        if(zip.size()!=2||entry==null||entry.getSize()>COURSE_LIMIT)throw new IOException("请选择智理的完整备份文件");
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        try(InputStream in=zip.getInputStream(entry)){copy(in,data,COURSE_LIMIT);}
        byte[] bytes=data.toByteArray();CRC32 crc=new CRC32();crc.update(bytes);
        if(crc.getValue()!=entry.getCrc())throw new IOException("备份清单损坏");
        JSONObject h=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(!"zhili-local".equals(h.getString("format"))||(h.getInt("version")!=1 && h.getInt("version")!=2))throw new IOException("不支持的智理备份版本");
        JSONObject opt=h.getJSONObject("options");
        LocalDate.parse(opt.getString("semester"));
        for(String k:new String[]{"reviewTime","quietStart","quietEnd"})if(opt.has(k))LocalTime.parse(opt.getString(k));
        return h;
    }
    private static void insert(SQLiteDatabase db,String table,JSONArray row)throws Exception{
        String[] columns=TABLES.get(table);
        if(columns==null||row.length()!=columns.length)throw new IOException("备份记录格式不符");
        ContentValues v=new ContentValues();
        for(int n=0;n<columns.length;n++){
            String key=columns[n];Object value=row.get(n);
            if(value==JSONObject.NULL)v.putNull(key);
            else if(value instanceof Integer||value instanceof Long)v.put(key,((Number)value).longValue());
            else if(value instanceof String s)v.put(key,s);
            else throw new IOException("无效的记录字段");
        }
        if(table.equals("item")){
            String metadata=v.getAsString("metadata");new JSONObject(metadata);
            if(!Organizer.KINDS.contains(v.getAsString("kind")))throw new IOException("无效的归档类型");
            v.put("deadline_local",Ledger.plannedTime(v.getAsString("kind"),metadata));
            ArchivePage.index(v,v.getAsString("title"),v.getAsString("detail"),v.getAsString("category"),metadata);
        }else if(table.equals("draft"))Organizer.item(new JSONObject(v.getAsString("payload")));
        else if(table.equals("attachment"))v.put("uri",portableUri(v.getAsString("uri")));
        db.insertOrThrow(table,null,v);
    }
    private static void clear(SQLiteDatabase db){
        List<String> names=new ArrayList<>(TABLES.keySet());Collections.reverse(names);
        for(String name:names)db.delete(name,null,null);
    }
    static final class Prepared implements AutoCloseable {
        final SQLiteDatabase stage;
        final File path;
        final JSONObject header;
        final int courses;
        Prepared(Shiyu app,File file)throws Exception{
            path=File.createTempFile("migration-",".db",app.getCacheDir());
            stage=SQLiteDatabase.openOrCreateDatabase(path,null);
            try(ZipFile zip=new ZipFile(file)){
                header=header(zip);courses=PortableCourses.validate(header.getJSONObject("courses"));
                ZipEntry entry=zip.getEntry(JOURNAL);
                if(entry==null||entry.getSize()<0||entry.getSize()>ZIP_LIMIT)throw new IOException("缺少可用的归档数据");
                stage.setForeignKeyConstraintsEnabled(true);app.db.onCreate(stage);
                stage.beginTransaction();
                try{
                    clear(stage);
                    MessageDigest hash=MessageDigest.getInstance("SHA-256");
                    try(var stream=new java.security.DigestInputStream(zip.getInputStream(entry),hash)){
                        readRecords(stream,stage,header.getInt("version"));
                    }
                    if(!digest(hash.digest()).equals(header.getString("journalSha256")))throw new IOException("归档校验失败");
                    for(String name:TABLES.keySet())if(DatabaseUtils.queryNumEntries(stage,name)!=header.getJSONObject("counts").getLong(name))
                        throw new IOException("备份记录数不一致");
                    for(String check:new String[]{"SELECT 1 FROM draft WHERE reply NOT IN (SELECT id FROM msg) OR source NOT IN (SELECT id FROM msg)",
                            "SELECT 1 FROM attachment WHERE message NOT IN (SELECT id FROM msg)",
                            "SELECT 1 FROM msg WHERE archive_turn IS NOT NULL AND archive_turn NOT IN (SELECT id FROM msg)"}){
                        try(Cursor bad=stage.rawQuery(check+" LIMIT 1",null)){if(bad.moveToFirst())throw new IOException("备份中的对话关联不完整");}
                    }
                    long current=header.getInt("version")==1?1:header.getLong("currentSession");
                    if(current<1 || DatabaseUtils.longForQuery(stage,"SELECT count(*) FROM msg WHERE session_id>?",new String[]{Long.toString(current)})>0)
                        throw new IOException("备份会话编号无效");
                    stage.execSQL("UPDATE chat_state SET active=?",new Object[]{current});
                    stage.setTransactionSuccessful();
                }finally{stage.endTransaction();}
            }catch(Exception e){close();throw e;}
        }
        String summary()throws Exception{
            JSONObject c=header.getJSONObject("counts");
            return c.getLong("msg")+" 条对话消息，"+c.getLong("item")+" 条归档，"+c.getLong("draft")+" 张待确认卡，"+
                    c.getLong("category")+" 个已定义分类，"+courses+" 份课表。";
        }
        public void close(){stage.close();SQLiteDatabase.deleteDatabase(path);}
    }
    private static void readRecords(InputStream stream,SQLiteDatabase db,int version)throws Exception{
        ByteArrayOutputStream row=new ByteArrayOutputStream();byte[] chunk=new byte[32768];long size=0;
        for(int n;(n=stream.read(chunk))!=-1;){
            if((size+=n)>ZIP_LIMIT)throw new IOException("备份超出容量");
            int start=0;
            for(int i=0;i<=n;i++)if(i==n||chunk[i]=='\n'){
                if(row.size()+i-start>ROW_LIMIT)throw new IOException("备份记录过大");
                row.write(chunk,start,i-start);start=i+1;
                if(i<n){
                    JSONArray record=new JSONArray(row.toString("UTF-8"));
                    String table=record.getString(0);
                    JSONArray values=record.getJSONArray(1);
                    if(version==1 && table.equals("msg") && values.length()==6)values.put(1);
                    insert(db,table,values);row.reset();
                }
            }
        }
        if(row.size()!=0)throw new IOException("备份记录不完整");
    }
    static void restore(Shiyu app,File zipFile,Prepared data)throws Exception{
        synchronized(app){
            if(app.transferRunning)throw new IOException("已有恢复操作正在进行");
            if(app.current!=null)throw new IOException("请先停止正在进行的 AI 整理，再恢复备份");
            app.transferRunning=true;
            app.restoring=true;
        }
        try{
        PortableCourses.exclusive(app,()->{
            if(app.current!=null)throw new IOException("请先停止正在进行的 AI 整理，再恢复备份");
            SQLiteDatabase db=app.org.sql();
            String previousRedo=null;
            try(Cursor c=db.rawQuery("SELECT payload FROM transfer_pending WHERE id=1",null)){
                if(c.moveToFirst())previousRedo=c.getString(0);
            }
            File redo=File.createTempFile("zhili-restore-",".zip",app.getNoBackupFilesDir());
            boolean committed=false;
            try{
                try(InputStream in=new FileInputStream(zipFile);FileOutputStream out=new FileOutputStream(redo)){
                    copy(in,out,ZIP_LIMIT+COURSE_LIMIT+1048576);out.getFD().sync();
                }
                db.beginTransaction();
                try{
                    db.execSQL("INSERT OR IGNORE INTO transfer_alarm SELECT id FROM item WHERE due>0 OR notified<>0");
                    clear(db);
                    for(var table:TABLES.entrySet())try(Cursor c=data.stage.query(table.getKey(),table.getValue(),null,null,null,null,"rowid")){
                        while(c.moveToNext())insert(db,table.getKey(),values(c,table.getKey()));
                    }
                    db.execSQL("UPDATE chat_state SET active=?",new Object[]{DatabaseUtils.longForQuery(data.stage,"SELECT active FROM chat_state",null)});
                    db.execSQL("UPDATE msg SET state='上次整理被中断' WHERE state='pending'");
                    db.execSQL("INSERT OR REPLACE INTO transfer_pending VALUES(1,?)",new Object[]{redo.getName()});
                    db.setTransactionSuccessful();
                }finally{db.endTransaction();}
                committed=true;
                if(previousRedo!=null&&previousRedo.matches("zhili-restore-[A-Za-z0-9-]+\\.zip"))
                    new File(app.getNoBackupFilesDir(),previousRedo).delete();
                finishPending(app);
            }finally{if(!committed)redo.delete();}
            return null;
        });
        }finally{
            synchronized(app){
                app.restoring=DatabaseUtils.queryNumEntries(app.org.sql(),"transfer_pending")!=0;
                app.transferRunning=false;
            }
        }
        app.timetable.changed();app.main.post(app::changed);
        app.onTimetableResumed();
    }
    // A committed intent survives process death between the journal, Room, preferences and alarms.
    static void finishPending(Shiyu app)throws Exception{
        SQLiteDatabase db=app.org.sql();String name;
        try(Cursor c=db.rawQuery("SELECT payload FROM transfer_pending WHERE id=1",null)){
            if(!c.moveToFirst())return;name=c.getString(0);
        }
        if(!name.matches("zhili-restore-[A-Za-z0-9-]+\\.zip"))throw new IOException("恢复记录无效");
        File redo=new File(app.getNoBackupFilesDir(),name);
        try(ZipFile zip=new ZipFile(redo)){
            JSONObject h=header(zip);
            PortableCourses.apply(app,h.getJSONObject("courses"));
            h.getJSONObject("options").remove("modelSchedule");
            h.getJSONObject("options").remove("modelCalendar");
            if(!app.org.prefs.edit().putString("options",h.getJSONObject("options").toString()).commit())throw new IOException("保存设置失败");
        }
        try(Cursor c=db.rawQuery("SELECT id FROM transfer_alarm",null)){while(c.moveToNext())Bells.cancel(app,c.getLong(0));}
        long now=System.currentTimeMillis();
        for(Ledger.Item i:app.db.list("done=0 AND due>0 AND due<=? AND kind IN ('course','habit')",""+now)){
            app.org.recurring(i,now);app.db.save(i);
        }
        db.execSQL("UPDATE item SET notified=1 WHERE due>0 AND due<=?",new Object[]{now});
        Bells.restore(app);
        db.beginTransaction();
        try{db.delete("transfer_pending",null,null);db.delete("transfer_alarm",null,null);db.setTransactionSuccessful();}
        finally{db.endTransaction();}
        redo.delete();
    }
}
