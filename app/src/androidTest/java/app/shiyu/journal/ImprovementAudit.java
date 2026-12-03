package app.shiyu.journal;

import android.app.Activity;
import android.content.ContentValues;
import android.database.DatabaseUtils;
import android.net.Uri;
import android.provider.MediaStore;
import java.nio.charset.StandardCharsets;

/** Isolated sessions and a document that the real system picker can grant back to Home. */
public final class ImprovementAudit implements AutoCloseable {
    private final Shiyu app;
    private final ProfileFixture provider;
    private final long original,older,active;
    private Uri document;
    public final String token,fileName;
    public long success,failed,current,oldCard,newCard;
    public ImprovementAudit(Activity home)throws Exception{
        app=(Shiyu)home.getApplication();
        provider=new ProfileFixture(app,false);
        original=app.db.currentSession();older=original+1;active=older+1;
        token="全文验收"+System.nanoTime();
        fileName="zhili-audit-"+System.nanoTime()+".txt";
    }
    public void arrange()throws Exception{
        provider.seedArchive();
        app.keys.save(provider.base()+"/v1","fixture-text","fixture-t",true);
        app.org.sql().execSQL("UPDATE chat_state SET active=?",new Object[]{active});
        success=app.db.message(older,"user",token+"旧附件","ok");
        long reply=app.db.message(older,"assistant","答复"+token,"ok");
        oldCard=propose(success,reply,"旧会话卡");
        failed=app.db.message(older,"user",provider.marker+"补选重试","原附件未复制");
        for(long id:new long[]{success,failed})app.org.sql().execSQL("INSERT INTO attachment VALUES(?,?,?,?)",new Object[]{id,"content://old-device/document/example","text/plain","old.txt"});
        java.io.File transfer=java.io.File.createTempFile("attachment-audit-",".zip",app.getCacheDir());
        try{
            JournalTransfer.write(app,transfer);
            try(var imported=new JournalTransfer.Prepared(app,transfer)){
                for(long id:new long[]{success,failed}){
                    String portable=DatabaseUtils.stringForQuery(imported.stage,"SELECT uri FROM attachment WHERE message=?",new String[]{""+id});
                    if(!portable.isEmpty())throw new AssertionError("device grant in exported backup");
                    app.org.sql().execSQL("UPDATE attachment SET uri=? WHERE message=?",new Object[]{portable,id});
                }
            }
        }finally{transfer.delete();}
        for(int i=0;i<52;i++)app.db.message(older,"assistant","回复"+i+" "+token,"ok");
        current=app.db.message(active,"user",token+"本会话","ok");
        newCard=propose(current,app.db.message(active,"assistant","本会话回复","ok"),"当前会话卡");
        long oldItem=app.db.list("title=?","保研材料清单"+provider.marker).get(0).id;
        provider.verifyBudget(current,oldItem);
        ContentValues v=new ContentValues();v.put(MediaStore.Downloads.DISPLAY_NAME,fileName);
        v.put(MediaStore.Downloads.MIME_TYPE,"text/plain");v.put(MediaStore.Downloads.RELATIVE_PATH,"Download");
        document=app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
        try(var out=app.getContentResolver().openOutputStream(document)){out.write("synthetic attachment".getBytes(StandardCharsets.UTF_8));}
    }
    private long propose(long source,long reply,String title)throws Exception{
        var item=new Ledger.Item();item.title=title;app.org.propose(reply,source,item);
        return number("SELECT id FROM draft WHERE source=?",source);
    }
    private long number(String q,long id){return DatabaseUtils.longForQuery(app.org.sql(),q,new String[]{""+id});}
    private long replies(){return number("SELECT count(*) FROM msg WHERE session_id=?",older);}
    private long baseline;
    public void beforePicker(){baseline=replies();}
    public void verifyFile(long id,boolean linked,boolean retry)throws Exception{
        String uri=app.org.rows("SELECT uri FROM attachment WHERE message=?",""+id).getJSONObject(0).getString("uri");
        if(linked!=uri.startsWith("content:") || replies()!=baseline+(retry?1:0) || provider.fileCalls()!=(retry?1:0) ||
                number("SELECT count(*) FROM draft WHERE source=?",id)!=(retry||id==success?1:0))
            throw new AssertionError("file association, original session, request or draft count");
        if(linked && app.getContentResolver().getPersistedUriPermissions().stream().noneMatch(p->p.getUri().toString().equals(uri)))
            throw new AssertionError("read grant did not persist");
    }
    @Override public void close()throws Exception{
        try{
            app.db.deleteSession(older);app.db.deleteSession(active);
        }finally{
            provider.close();
            app.org.sql().execSQL("UPDATE chat_state SET active=?",new Object[]{original});
            if(document!=null)app.getContentResolver().delete(document,null,null);
        }
    }
}
