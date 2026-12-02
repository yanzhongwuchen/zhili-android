package app.shiyu.journal;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

public class Bells extends BroadcastReceiver {
    static final String ACTION="app.shiyu.journal.DUE", CHANNEL="due";
    static boolean permitted(Context c) {
        NotificationChannel channel=c.getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL);
        return c.getSystemService(NotificationManager.class).areNotificationsEnabled()
            && (channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE)
            && (Build.VERSION.SDK_INT<33||c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED);
    }
    static boolean precise(Context c){return Build.VERSION.SDK_INT<31||c.getSystemService(AlarmManager.class).canScheduleExactAlarms();}
    static void channel(Context c){c.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"事项提醒",NotificationManager.IMPORTANCE_HIGH));}
    static PendingIntent action(Context c,long id,String verb){
        Intent i=new Intent(c,Bells.class).setAction(verb).setData(Uri.parse("shiyu://item/"+id));
        return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static void clear(Context c,long id){c.getSystemService(NotificationManager.class).cancel("item-"+id,1);}
    static void cancel(Context c,long id){c.getSystemService(AlarmManager.class).cancel(action(c,id,ACTION));clear(c,id);}
    private static boolean ownedCourse(Context c,Ledger.Item i){
        Shiyu app=(Shiyu)c.getApplicationContext();
        return i.kind.equals("course")&&app.timetable!=null&&app.timetable.ownsAlarm(i.id);
    }
    static void sync(Context c,Ledger.Item item){
        if(ownedCourse(c,item)||item.done||item.due==0){cancel(c,item.id);return;}
        if(item.notified)return;clear(c,item.id);schedule(c,item);
    }
    static void schedule(Context c,Ledger.Item i){
        if(!permitted(c)||i.due==0)return;
        AlarmManager am=c.getSystemService(AlarmManager.class);long at=Math.max(System.currentTimeMillis()+300,i.due);
        PendingIntent pi=action(c,i.id,ACTION);
        if(precise(c))try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);return;}catch(SecurityException ignored){}
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);
    }
    static void scheduleReview(Context c){
        Shiyu app=(Shiyu)c.getApplicationContext();org.json.JSONObject opt=app.org.options();
        AlarmManager am=c.getSystemService(AlarmManager.class);
        PendingIntent pi=PendingIntent.getBroadcast(c,42,new Intent(c,Bells.class).setAction("review"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        if(!opt.optBoolean("review")||!permitted(c)){am.cancel(pi);return;}
        java.time.ZonedDateTime now=java.time.ZonedDateTime.now(),at=now.with(java.time.LocalTime.parse(opt.optString("reviewTime","21:30")));
        if(!at.isAfter(now))at=at.plusDays(1);
        long when=at.toInstant().toEpochMilli();
        if(precise(c))try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);return;}catch(SecurityException ignored){}
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);
    }
    private static boolean quiet(org.json.JSONObject opt){
        if(!opt.optBoolean("quiet"))return false;
        java.time.LocalTime now=java.time.LocalTime.now(),start=java.time.LocalTime.parse(opt.optString("quietStart","23:00")),end=java.time.LocalTime.parse(opt.optString("quietEnd","07:30"));
        return start.isBefore(end)?!now.isBefore(start)&&now.isBefore(end):!now.isBefore(start)||now.isBefore(end);
    }
    static void restore(Context c){
        scheduleReview(c);
        for(Ledger.Item i:((Shiyu)c.getApplicationContext()).db.list("done=0 AND due>0 AND notified=0"))if(!ownedCourse(c,i))schedule(c,i);
    }
    public void onReceive(Context c,Intent intent){
        if ("widgetHabit".equals(intent.getAction()) && intent.getData() != null) {
            Shiyu app = (Shiyu)c.getApplicationContext();
            long id = Long.parseLong(intent.getData().getLastPathSegment());
            Ledger.Item item = app.db.get(id);
            if (item != null && !item.done && "habit".equals(item.kind) && !app.org.checkedToday(item)
                    && java.time.LocalDate.now().toString().equals(intent.getStringExtra("day"))) {
                try { app.org.toggle(id); clear(c,id); app.changed(); }
                catch (Exception e) { android.util.Log.e("Zhili","桌面打卡失败",e); }
            }
            BoardWidget.refresh(c);
            return;
        }
        if("review".equals(intent.getAction())){
            Shiyu app=(Shiyu)c.getApplicationContext();
            if(app.org.options().optBoolean("review")&&permitted(c)&&!quiet(app.org.options())){
                long end=java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
                int n=app.db.list("done=0 AND (kind='task' OR kind='event' OR kind='checklist') AND (due=0 OR due<?)",""+end).size();
                if(n>0){
                    PendingIntent tap=PendingIntent.getActivity(c,92,new Intent(c,Home.class).putExtra("review",true),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                    c.getSystemService(NotificationManager.class).notify("review",2,new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.notification)
                        .setContentTitle("晚间复盘").setContentText("查看未完成事项，安排明天").setContentIntent(tap).setAutoCancel(true).build());
                }
            }
            scheduleReview(c);return;
        }
        if(intent.getData()==null){
            if(Intent.ACTION_TIME_CHANGED.equals(intent.getAction())||Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())){
                Shiyu app=(Shiyu)c.getApplicationContext();
                for(Ledger.Item i:app.db.list("done=0 AND kind IN ('course','habit')"))try{
                    app.org.recurring(i,System.currentTimeMillis());app.db.save(i);sync(c,i);
                }catch(Exception e){android.util.Log.e("Zhili","重新计算周期提醒失败",e);}
            }
            restore(c);BoardWidget.refresh(c);return;
        }
        long id=Long.parseLong(intent.getData().getLastPathSegment());Shiyu app=(Shiyu)c.getApplicationContext();Ledger.Item i=app.db.get(id);
        if(i==null||i.done||ownedCourse(c,i))return;
        try{
            String verb=intent.getAction();
            boolean checked=i.kind.equals("habit")&&app.org.checkedToday(i);
            if("done".equals(verb)){if(!i.kind.equals("course")&&!checked)app.org.toggle(id);clear(c,id);app.changed();return;}
            if("later".equals(verb)){app.org.snooze(id,30);app.changed();return;}
            if(!ACTION.equals(verb)||i.notified||i.due==0||!permitted(c))return;
            if(i.due>System.currentTimeMillis()){schedule(c,i);return;}
            Intent open=new Intent(c,Home.class).setData(intent.getData());
            PendingIntent tap=PendingIntent.getActivity(c,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            PendingIntent chat=PendingIntent.getActivity(c,1,new Intent(open).putExtra("chat",true),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.notification).setContentTitle(i.title)
                .setContentText(i.category+" · "+(i.detail.isEmpty()?"点开查看事项":i.detail)).setContentIntent(tap).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER);
            if(!i.kind.equals("course"))b.addAction(0,i.kind.equals("habit")?"打卡":"已完成",action(c,id,"done"));
            b.addAction(0,"推迟 30 分钟",action(c,id,"later")).addAction(0,"回复 AI",chat);
            if(!checked)c.getSystemService(NotificationManager.class).notify("item-"+id,1,b.build());
            if(i.kind.equals("course")||i.kind.equals("habit")){
                app.org.recurring(i,System.currentTimeMillis());app.db.save(i);schedule(c,i);
            }else app.db.delivered(id,i.due);
            app.changed();
        }catch(Exception e){android.util.Log.e("Zhili","提醒操作失败",e);}
    }
}
