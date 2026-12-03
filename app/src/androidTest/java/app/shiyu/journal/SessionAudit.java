package app.shiyu.journal;

import android.app.Activity;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONObject;
import java.io.File;

/** Data is synthetic. The release upgrade test is seeded while the previous APK is installed. */
public final class SessionAudit implements AutoCloseable {
    final Shiyu app;
    final SQLiteDatabase sql;
    final long original;
    final long savedSource;
    public final long previous;
    public long archivedId;
    public final String secret="audit-old-session-"+System.nanoTime();
    private final ProfileFixture fixture;

    public static void seedLegacy(Activity home)throws Exception{
        Shiyu app=(Shiyu)home.getApplication();
        if(app.org.sql().getVersion()!=9)throw new AssertionError("seed on 1.2.11");
        long source=app.db.message("user","会话升级验收原话","ok");
        long reply=app.db.message("assistant","会话升级验收回复","ok");
        app.getSharedPreferences("audit-sessions",0).edit().putLong("source",source).putLong("reply",reply).commit();
        JournalTransfer.write(app,new File(app.getCacheDir(),"audit-session-v1.zip"));
    }
    public SessionAudit(Activity home)throws Exception{
        app=(Shiyu)home.getApplication();
        sql=app.org.sql();
        original=app.db.currentSession();
        previous=original+1;
        savedSource=app.getSharedPreferences("audit-sessions",0).getLong("source",0);
        check(savedSource>0 && app.db.sessionOf(savedSource)==1 && app.db.source(savedSource).equals("会话升级验收原话"),"old messages");
        File v1=new File(app.getCacheDir(),"audit-session-v1.zip");
        try(var restored=new JournalTransfer.Prepared(app,v1)){
            check(DatabaseUtils.longForQuery(restored.stage,"SELECT session_id FROM msg WHERE id=?",new String[]{""+savedSource})==1,"v1 backup");
        }
        fixture=new ProfileFixture(app,false);
    }
    public void arrange()throws Exception{
        sql.execSQL("UPDATE chat_state SET active=?",new Object[]{previous});
        long first=app.db.message("user",secret,"ok");
        for(int n=1;n<24;n++)app.db.message(n%2==0?"user":"assistant","历史验收 "+n,"ok");
        Ledger.Item item=new Ledger.Item();
        item.title="验收已入库事项";item.source=first;item.due=System.currentTimeMillis()+600000;
        archivedId=app.db.save(item);
        app.db.link(first,archivedId);
        sql.execSQL("INSERT INTO attachment VALUES(?,?,?,?)",new Object[]{first,"","text/plain","history-test.txt"});
        app.keys.save(fixture.base()+"/v1","fixture-text","fixture-t",true);
    }
    public String prompt(){return fixture.marker+"问课";}
    public void verifyBoundary()throws Exception{
        long active=app.db.currentSession();
        check(active==previous+1 && count(active)==2 && count(previous)==24,"count rollover/pair");
        check(!fixture.sentHistory(secret),"previous raw message reached model");
    }
    public void verifyBackup()throws Exception{
        File zip=new File(app.getCacheDir(),"audit-session-v2.zip");
        try{
            JournalTransfer.write(app,zip);
            try(var data=new JournalTransfer.Prepared(app,zip)){
                check(DatabaseUtils.longForQuery(data.stage,"SELECT count(*) FROM msg WHERE session_id=?",new String[]{""+previous})==24,"session in backup");
                check(DatabaseUtils.longForQuery(data.stage,"SELECT active FROM chat_state",null)==app.db.currentSession(),"active in backup");
            }
        }finally{zip.delete();}
    }
    private long count(long session){
        return DatabaseUtils.longForQuery(sql,"SELECT COUNT(*) FROM msg WHERE session_id=?",new String[]{""+session});
    }
    public void verifyDeleteAndSize()throws Exception{
        check(count(previous)==0 && app.db.get(archivedId).source==0 && app.db.get(archivedId).due>0,"delete kept archive");
        app.db.message("user","x".repeat(16000),"ok");
        long turn=app.db.beginTurn("新消息",false);
        check(app.db.sessionOf(turn)==previous+2 && app.db.recentThrough(turn,25).size()==1,"size rollover");
        long active=app.db.currentSession();
        app.db.deleteSession(active);
        check(app.db.currentSession()>active && count(previous+1)==3,"delete current kept earlier");
    }
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    @Override public void close()throws Exception{
        try{
            fixture.close();
        }finally{
            if(archivedId!=0)app.db.remove(archivedId);
            for(long id=previous;id<=previous+2;id++)app.db.deleteSession(id);
            sql.execSQL("UPDATE chat_state SET active=?",new Object[]{original});
            var prefs=app.getSharedPreferences("audit-sessions",0);
            sql.delete("msg","id IN (?,?)",new String[]{""+savedSource,""+prefs.getLong("reply",0)});
            prefs.edit().clear().commit();
            new File(app.getCacheDir(),"audit-session-v1.zip").delete();
        }
    }
}
