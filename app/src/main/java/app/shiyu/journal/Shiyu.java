package app.shiyu.journal;

import android.app.Application;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import java.net.SocketTimeoutException;
import org.json.*;

public class Shiyu extends app.shiyu.journal.ScheduleApplication {
    JournalTimetable timetable; Ledger db; Keys keys,vision; Organizer org;
    volatile Generation current;
    volatile boolean restoring;
    boolean transferRunning;
    final class Generation {
        final long turn;
        volatile String stage;
        private java.net.HttpURLConnection connection;
        private Future<?> future;
        Generation(long turn,String stage){this.turn=turn;this.stage=stage;}
        void phase(String value){
            if(current!=this)throw new CancellationException();
            if(value.equals(stage))return;
            stage=value;
            main.post(()->{if(current==this&&observer!=null)observer.run();});
        }
        synchronized void attach(java.net.HttpURLConnection http){
            if(current!=this)throw new CancellationException();
            connection=http;
        }
        synchronized void detach(){connection=null;}
        synchronized void stop(){
            future.cancel(true);
            if(connection!=null){
                java.net.HttpURLConnection http=connection;
                new Thread(http::disconnect,"zhili-disconnect").start();
            }
        }
    }
    void cancel(long turn){
        Generation job=current;
        if(job==null||job.turn!=turn)return;
        db.status(turn,"已停止整理");current=null;job.stop();changed();
    }
    JournalUpdates updates;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler main=new Handler(Looper.getMainLooper());
    Runnable observer;
    private int alarmAccess=-1;
    @Override public android.content.Intent textSetupIntent(){return new android.content.Intent(this,ModelSetup.class);}
    @Override public app.van.timetable.ai.ApiConfig readTextChannel() throws Exception {
        synchronized(keys){
            if(!keys.active())return null;
            Keys.Connection channel=keys.connection();
            return new app.van.timetable.ai.ApiConfig(channel.endpoint().toExternalForm(),channel.model(),channel.token());
        }
    }
    @Override public void saveTextChannel(app.van.timetable.ai.ApiConfig profile) throws Exception {
        keys.save(profile.endpoint().toExternalForm(),profile.getModel(),profile.getKey(),true);
    }
    @Override public void clearTextChannel() throws Exception { keys.save(keys.base(),keys.model(),"",false); }
    void refreshAlarms(){
        int access=(Bells.permitted(this)?1:0) | (Bells.precise(this)?2:0);
        if(access==alarmAccess)return;
        alarmAccess=access;
        if((access&1)!=0)Bells.restore(this);
    }
    @Override public void onCreate() {
        super.onCreate(); db=new Ledger(this); keys=new Keys(this);vision=new Keys(this,"vision");org=new Organizer(this);
        updates=new JournalUpdates(this);
        db.getWritableDatabase().execSQL("UPDATE msg SET state='上次整理被中断' WHERE state='pending'");
        Bells.channel(this); timetable=new JournalTimetable(this);
        try{JournalTransfer.finishPending(this);}
        catch(Exception e){android.util.Log.e("Zhili","换机恢复尚未完成",e);restoring=true;}
        timetable.start();
        app.van.timetable.ai.NoticeAlarms.INSTANCE.onOpen(this);
    }
    void changed(){ if(observer!=null) observer.run(); BoardWidget.refresh(this);}
    synchronized void send(String body,long retry,String uri,String mime,String name,boolean organize) {
        if(restoring)throw new IllegalStateException("请先完成换机恢复");
        if(current!=null)throw new IllegalStateException("上一条消息仍在整理");
        long turn=retry!=0?retry:db.message("user",body,"pending");
        db.status(turn,"pending");
        if(!uri.isEmpty())org.sql().execSQL("INSERT OR REPLACE INTO attachment VALUES(?,?,?,?)",new Object[]{turn,uri,mime,name});
        boolean remote=keys.active();
        Generation job=new Generation(turn,"正在整理");
        current=job;
        job.future=worker.submit(()->{
            try {
                JSONArray files=org.rows("SELECT * FROM attachment WHERE message=?",""+turn);
                JSONArray pictures=null;String prompt=body;
                if(files.length()>0){job.phase("正在读取附件");JSONObject f=files.getJSONObject(0);
                    if(f.optString("uri").isEmpty())throw new IllegalArgumentException("请在新设备重新选择原附件后发送");
                    Media.Input data=Media.read(this,f.getString("uri"),f.getString("mime"),job);pictures=data.images();prompt+="\n"+data.text();}
                boolean visual=pictures!=null&&pictures.length()>0;
                if(visual&&!vision.active())throw new IllegalArgumentException("请先配置并启用视觉模型");
                job.phase(remote||visual?"正在等待模型回复":"正在本机整理");
                JSONObject options=org.options();
                String localAnswer=null;
                if(!organize && files.length()==0 && (ScheduleLanguage.INSTANCE.singleTimeQuestion(body) || PublicHolidays.INSTANCE.relevant(body))){
                    var rows=db.recentThrough(turn,1);
                    long at=rows.isEmpty()?System.currentTimeMillis():rows.get(0).at();
                    localAnswer=PublicHolidays.INSTANCE.localAnswer(body,java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate());
                    if(localAnswer==null)localAnswer=timetable.localSectionAnswer(body,at);
                }
                Mind.Result result;
                if(localAnswer!=null)result=new Mind.Result(localAnswer,java.util.Collections.emptyList());
                else if(remote||visual)result=Mind.ask(visual?vision:keys,db,prompt,turn,options.optString("prompt","高效秘书"),
                        pictures,organize,job,options.optBoolean("modelSchedule")?timetable:null);
                else result=Pocket.capture(prompt,turn,db);
                main.post(()->{if(current==job)apply(turn,result);});
            } catch(Exception e) {
                String problem=e instanceof SocketTimeoutException?"接口响应超时":e instanceof java.io.IOException && e.getMessage()!=null && e.getMessage().matches(".*(接口|密钥|权限|请求受限).*")?e.getMessage():"无法连接模型，请检查网络与接口设置";
                if(e instanceof IllegalArgumentException && e.getMessage()!=null)problem=e.getMessage();
                String message=problem;main.post(()->{if(current==job)fail(turn,message);});
            }
        });
        changed();
    }
    private void fail(long turn,String reason){db.status(turn,reason);current=null;changed();}
    private void apply(long turn,Mind.Result result) {
        SQLiteDatabase sql=db.getWritableDatabase();
        try {
            sql.beginTransaction();
            try {
                long replyId=db.message("assistant",result.reply(),"ok");
                if(result.archiveMatches()!=null){
                    sql.execSQL("UPDATE msg SET archive_turn=? WHERE id=?",new Object[]{turn,replyId});
                    for(long id:result.archiveMatches())
                        sql.execSQL("INSERT INTO message_item SELECT ?,id FROM item WHERE id=?",new Object[]{replyId,id});
                }
                JournalCategories categories=result.items().isEmpty()?null:new JournalCategories(db);
                for(Ledger.Item i:result.items()){
                    i.category=categories.choose(i);
                    org.propose(replyId,turn,i);
                }
                db.status(turn,"ok");
                sql.setTransactionSuccessful();
            } finally {sql.endTransaction();}
        } catch(Exception e) {fail(turn,"整理卡保存失败，请重试");return;}
        current=null; changed();
    }
}
