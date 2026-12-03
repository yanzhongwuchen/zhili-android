package app.shiyu.journal;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import java.io.*;
import java.time.LocalDate;
import java.util.*;
import org.json.*;

public final class MigrationAudit {
    private final Shiyu app;
    private final Instrumentation test;
    public MigrationAudit(Instrumentation test,Shiyu app){this.test=test;this.app=app;}
    File backup(){return new File(app.getExternalFilesDir(null),"migration-125.zip");}
    public void categoryCheck()throws Exception{
        app.org.category("学习/课程","学业验收","blue",0);
        app.keys.save("https://example.invalid/v1","transfer-fixture-model","transfer-fixture-key-only-on-source",false);
        var source=app.db.list("title='迁移125·报告'").get(0).source;
        app.org.sql().execSQL("INSERT OR REPLACE INTO attachment VALUES(?,?,?,?)",new Object[]{source,"content://fixture.invalid/private-file","text/plain","迁移125附件.txt"});
        JournalCategories catalog=new JournalCategories(app.db);
        var item=new Ledger.Item();item.title="交实验报告";item.category="学习";
        if(!catalog.choose(item).equals("学业验收")||!catalog.names.contains("星图计划"))throw new AssertionError("renamed or empty category missing");
        item.title="星图计划的实验报告";if(!catalog.choose(item).equals("星图计划"))throw new AssertionError("custom category ignored");
        item.title="工作日打卡";item.category="习惯";
        if(!catalog.choose(item).equals("习惯"))throw new AssertionError("weekday habit misclassified as work");
    }
    public void pagerSeed(){
        var db=app.org.sql();db.beginTransaction();
        try{
            for(int i=0;i<1500;i++){
                var item=new Ledger.Item();item.title="分页125·"+i;item.category="分页125";item.kind="note";
                item.detail="中文 搜索 "+i;item.metadata="{\"tags\":[\"百分%_号\"]}";app.db.save(item);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public void pagerClean(){app.org.sql().delete("item","category=? AND title LIKE ?",new String[]{"分页125","分页125·%"});}
    public String measurePages()throws Exception{
        JSONObject query=new JSONObject().put("category","分页125").put("tag","百分%_号");
        Set<Long> ids=new HashSet<>();boolean more=true;int offset=0;
        while(more){
            JSONObject page=ArchivePage.read(app.db,query.put("offset",offset));
            JSONArray items=page.getJSONArray("items");
            for(int n=0;n<items.length();n++)if(!ids.add(items.getJSONObject(n).getLong("id")))throw new AssertionError("duplicate page row");
            offset+=items.length();more=page.getBoolean("more");
        }
        if(ids.size()!=1500)throw new AssertionError("incomplete archive pages: "+ids.size());
        long[] samples=new long[7];
        for(int n=0;n<samples.length;n++){
            int number=1499-n;
            long start=SystemClock.elapsedRealtimeNanos();
            JSONObject page=ArchivePage.read(app.db,query.put("offset",0).put("query","中文 搜索 "+number));
            samples[n]=(SystemClock.elapsedRealtimeNanos()-start)/1000;
            if(page.getJSONArray("items").length()!=1)throw new AssertionError("unexpected native search result");
        }
        Arrays.sort(samples);
        return "1500 unique rows across 38 pages; 7 SQLite lookups median "+samples[3]+" us, max "+samples[6]+" us";
    }
    private void clickButton(String label)throws Exception{
        long end=SystemClock.elapsedRealtime()+18000;
        StringBuilder visible=new StringBuilder();
        while(SystemClock.elapsedRealtime()<end){
            visible.setLength(0);
            var root=test.getUiAutomation().getRootInActiveWindow();
            if(root!=null){
                var nodes=new java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();
                nodes.add(root);
                while(!nodes.isEmpty()){
                    var node=nodes.removeFirst();
                    if(node.isVisibleToUser()&&node.getText()!=null){
                        visible.append(node.getText()).append(' ');
                        if(label.contentEquals(node.getText())){
                            for(var target=node;target!=null;target=target.getParent())
                                if(target.isEnabled()&&target.isClickable()&&target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return;
                        }
                    }
                    for(int i=0;i<node.getChildCount();i++){var child=node.getChild(i);if(child!=null)nodes.add(child);}
                }
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Missing transfer action "+label+"; screen: "+visible);

    }
    public void picker(boolean restore)throws Exception{
        File file=backup();
        IntentFilter filter=new IntentFilter(restore?Intent.ACTION_OPEN_DOCUMENT:Intent.ACTION_CREATE_DOCUMENT);
        filter.addCategory(Intent.CATEGORY_OPENABLE);filter.addDataType("*/*");
        var monitor=test.addMonitor(filter,new Instrumentation.ActivityResult(Activity.RESULT_OK,new Intent().setData(Uri.fromFile(file))),true);
        try{
            Activity activity=test.startActivitySync(new Intent(app,TransferActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("restore",restore));
            if(restore){
                clickButton("恢复到此设备");
                clickButton("确认恢复");
            }
            clickButton("完成");
            if(monitor.getHits()!=1)throw new AssertionError("file picker not used");
        }finally{test.removeMonitor(monitor);}
    }
    public void checkTransferPreview()throws Exception{
        File copy=File.createTempFile("style-preview-",".zip",app.getCacheDir());
        try {
            JournalTransfer.write(app,copy);
            IntentFilter filter=new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
            filter.addCategory(Intent.CATEGORY_OPENABLE);filter.addDataType("*/*");
            var monitor=test.addMonitor(filter,new Instrumentation.ActivityResult(Activity.RESULT_OK,new Intent().setData(Uri.fromFile(copy))),true);
            Activity preview=null;
            try {
                preview=test.startActivitySync(new Intent(app,TransferActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("restore",true));
                clickButton("恢复到此设备");
                clickButton("取消");
                clickButton("恢复到此设备");
                clickButton("取消");
                if(monitor.getHits()!=1)throw new AssertionError("picker flow");
            } finally {
                if(preview!=null)test.runOnMainSync(preview::finish);
                test.removeMonitor(monitor);
            }
        } finally {copy.delete();}
    }
    public void brokenFile()throws Exception{
        File broken=File.createTempFile("broken-",".zip",app.getCacheDir());
        try{
            try(var out=new FileOutputStream(broken)){out.write(new byte[]{1,2,3});}
            try(var ignored=new JournalTransfer.Prepared(app,broken)){throw new AssertionError("accepted truncated backup");}
            catch(java.util.zip.ZipException expected){}
            if(app.db.countItems()!=0)throw new AssertionError("changed destination during preview");
            JournalTransfer.write(app,broken);
            try(var empty=new JournalTransfer.Prepared(app,broken)){if(empty.courses!=0)throw new AssertionError("empty timetable");}
        }finally{broken.delete();}
    }
    public void verify()throws Exception{
        Ledger.Item course=app.db.list("kind='course' AND title='迁移125·课程'").get(0);
        if(!app.timetable.ownsAlarm(course.id))throw new AssertionError("missing course mapping");
        if(!app.org.checkedToday(app.db.list("kind='habit' AND title='迁移125·打卡'").get(0)))throw new AssertionError("lost habit log");
        if(app.org.rows("SELECT * FROM draft").length()==0)throw new AssertionError("lost draft");
        var saved=app.db.list("title='迁移125·报告'").get(0);
        if(saved.source<=0||!app.db.source(saved.source).contains("迁移125·报告")||
                app.org.rows("SELECT * FROM message_item WHERE item_id=?",""+saved.id).length()==0)throw new AssertionError("lost source or reply link");
        if(!new JournalCategories(app.db).names.contains("星图计划"))throw new AssertionError("empty category lost");
        if(!"学业验收".equals(new JournalCategories(app.db).aliases.get("学习")))throw new AssertionError("lost renamed category route");
        if(app.keys.hasKey()||app.vision.hasKey())throw new AssertionError("model key imported");
        var attachment=app.org.rows("SELECT name,uri FROM attachment WHERE message=?",""+saved.source).getJSONObject(0);
        if(!attachment.getString("name").equals("迁移125附件.txt")||!attachment.getString("uri").isEmpty())throw new AssertionError("local attachment grant copied or missing name");
        var info=PortableCourses.snapshot(app);
        if(info.getJSONArray("links").length()!=1||info.getJSONObject("backup").getJSONArray("schedules").length()!=1)
            throw new AssertionError("course duplicated or missing");
    }
    public void restoredAlarm()throws Exception{
        var item=new Ledger.Item();item.title="迁移125·恢复投递";item.due=System.currentTimeMillis()+9000;
        app.db.save(item); // The only scheduling path in this test is the backup restore.
        File f=File.createTempFile("alarm-restore-",".zip",app.getCacheDir());
        try{
            JournalTransfer.write(app,f);app.db.remove(item.id);
            try(var prepared=new JournalTransfer.Prepared(app,f)){JournalTransfer.restore(app,f,prepared);}
            long until=SystemClock.elapsedRealtime()+25000;
            while(SystemClock.elapsedRealtime()<until){
                for(var note:app.getSystemService(NotificationManager.class).getActiveNotifications())
                    if(item.title.contentEquals(note.getNotification().extras.getString(Notification.EXTRA_TITLE,"")))return;
                SystemClock.sleep(150);
            }
            throw new AssertionError("restored future alarm not delivered");
        }finally{Bells.cancel(app,item.id);app.db.remove(item.id);f.delete();}
    }
    public void simulatePending()throws Exception{
        File redo=File.createTempFile("zhili-restore-",".zip",app.getNoBackupFilesDir());
        try(var in=new FileInputStream(backup());var out=new FileOutputStream(redo)){JournalTransfer.copy(in,out,Long.MAX_VALUE);out.getFD().sync();}
        app.org.sql().execSQL("INSERT INTO transfer_pending VALUES(1,?)",new Object[]{redo.getName()});
        JSONObject blank=PortableCourses.snapshot(app);
        blank.getJSONObject("backup").put("schedules",new JSONArray()).getJSONObject("preferences").put("activeScheduleId",JSONObject.NULL);
        blank.put("links",new JSONArray());PortableCourses.apply(app,blank);
    }
}
