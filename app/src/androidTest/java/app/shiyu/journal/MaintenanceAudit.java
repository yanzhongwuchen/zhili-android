package app.shiyu.journal;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

public final class MaintenanceAudit implements AutoCloseable {
    private final Home home;
    private final String prefix="分页验收"+System.nanoTime()+"/";
    public MaintenanceAudit(Home home){this.home=home;}
    public long seedMessages(){
        var change=new Intent(Intent.ACTION_TIMEZONE_CHANGED).setPackage(home.getPackageName());
        if(home.getPackageManager().queryBroadcastReceivers(change,0).stream().noneMatch(
                receiver->receiver.activityInfo.name.equals("app.van.timetable.ai.NoticeAlarmReceiver")))
            throw new AssertionError("Legacy timetable reminder missing timezone broadcast");
        var sql=home.app.org.sql();
        if(!sql.isWriteAheadLoggingEnabled())throw new AssertionError("WAL inactive");
        long first;
        sql.beginTransaction();
        try{
            first=home.app.db.message("user",prefix+"0","ok");
            for(int i=1;i<118;i++)home.app.db.message("user",prefix+i,"ok");
            sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        return first;
    }
    public void finishExport(Instrumentation test,Home recreated)throws Exception{
        File dest=File.createTempFile("checked-archive-",".md",home.getCacheDir());
        try{
            test.runOnMainSync(()->recreated.onActivityResult(5,Activity.RESULT_OK,new Intent().setData(Uri.fromFile(dest))));
            byte[] expected="归档测试数据".repeat(120000).getBytes(StandardCharsets.UTF_8);
            long until=SystemClock.elapsedRealtime()+8000;
            while(dest.length()!=expected.length && SystemClock.elapsedRealtime()<until)SystemClock.sleep(50);
            if(!Arrays.equals(expected,Files.readAllBytes(dest.toPath())))throw new AssertionError("export contents differ after recreation");
        }finally{dest.delete();}
    }
    @Override public void close(){home.app.org.sql().delete("msg","body LIKE ?",new String[]{prefix+"%"});}
}
