package app.shiyu.journal;

import android.app.Instrumentation;
import android.appwidget.*;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.SizeF;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static app.shiyu.journal.R.id.widget_date;

/** Bind real provider IDs on a dedicated emulator and exercise launcher-sized RemoteViews. */
public final class WidgetAudit {
    private final Instrumentation test;
    private final Home home;
    private final Shiyu app;
    private final AppWidgetManager manager;
    private final AppWidgetHost host;
    private AppWidgetHostView view;
    private final File output;
    private WidgetAudit(Instrumentation test, Home home) {
        this.test=test; this.home=home; app=(Shiyu)home.getApplication();
        manager=AppWidgetManager.getInstance(app);host=new AppWidgetHost(app,11507);
        output=new File(app.getExternalFilesDir(null),"widget-audit");
    }

    private int dp(int dp){return Math.round(dp*app.getResources().getDisplayMetrics().density);}
    private Bundle options(int width,int height){
        Bundle b=new Bundle();
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,width);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,width);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,height);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,height);
        b.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,new ArrayList<>(Collections.singletonList(new SizeF(width,height))));
        return b;
    }
    private void bind(Class<?> provider,int width,int height){
        int id=host.allocateAppWidgetId();
        if(!manager.bindAppWidgetIdIfAllowed(id,new ComponentName(app,provider),options(width,height)))
            throw new AssertionError("test host cannot bind "+provider.getSimpleName());
        test.runOnMainSync(()->{
            FrameLayout content=home.findViewById(android.R.id.content);
            if(view!=null)content.removeView(view);
            view=host.createView(home,id,manager.getAppWidgetInfo(id));
            content.addView(view,new FrameLayout.LayoutParams(dp(width),dp(height)));
            view.setPadding(0,0,0,0);
        });
    }
    private interface Match {boolean matches();}
    private void waitFor(String step,Match match){
        for(int n=0;n<70;n++){
            boolean[] yes={false};test.runOnMainSync(()->yes[0]=match.matches());
            if(yes[0])return;
            SystemClock.sleep(120);
        }
        throw new AssertionError(step);
    }
    private LinearLayout rows(){return view.findViewById(R.id.widget_rows);}
    private View row(String text){
        LinearLayout rows=rows();
        if(rows!=null)for(int i=0;i<rows.getChildCount();i++){
            View r=rows.getChildAt(i);TextView title=r.findViewById(R.id.board_text);
            if(title!=null&&text.contentEquals(title.getText()))return r;
        }
        return null;
    }
    private void awaitTitle(String name){
        waitFor(name,()->{TextView title=view.findViewById(R.id.widget_title);
            return title!=null&&name.contentEquals(title.getText())&&rows()!=null&&rows().getChildCount()>0;});
    }
    private void capture(String name) throws Exception {
        AtomicReference<Bitmap> bitmap=new AtomicReference<>();
        test.runOnMainSync(()->{
            Bitmap b=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(b));bitmap.set(b);
        });
        try(OutputStream stream=new FileOutputStream(new File(output,name+".png"))){
            bitmap.get().compress(Bitmap.CompressFormat.PNG,100,stream);
        }finally{bitmap.get().recycle();}
    }
    private String run() throws Exception {
        output.mkdirs();
        Ledger.Item habit=new Ledger.Item();habit.kind="habit";habit.title="午间散步 · 桌面验收";habit.due=1;
        long id=app.db.save(habit);
        try{
            test.getUiAutomation().adoptShellPermissionIdentity(android.Manifest.permission.BIND_APPWIDGET);
            test.runOnMainSync(host::startListening);
            for(Class<?> provider:Arrays.asList(app.van.timetable.widget.TodayWidget.class,
                    app.van.timetable.widget.DualWidget.class,app.van.timetable.widget.NextWidget.class)){
                bind(provider,300,190);
                waitFor(provider.getSimpleName(),()->{
                    TextView date=view.findViewById(widget_date);
                    return date!=null&&date.length()>0;
                });
            }
            for(BoardWidget.Kind k:BoardWidget.Kind.values()){
                bind(k.provider,300,190);awaitTitle(k.title);
                if(k==BoardWidget.Kind.HABITS){
                    waitFor("seed habit visible",()->row(habit.title)!=null);
                    test.runOnMainSync(()->row(habit.title).performClick());
                    waitFor("one-tap check-in",()->app.org.checkedToday(app.db.get(id)));
                    waitFor("widget redraw after check-in",()->{
                        View r=row(habit.title);
                        return r!=null&&"已打卡".contentEquals(((TextView)r.findViewById(R.id.board_label)).getText());});
                }
                if(k==BoardWidget.Kind.QUICK){
                    waitFor("expanded shortcuts",()->rows().getChildCount()==3);
                    capture("快捷记录-展开");
                    test.runOnMainSync(()->{
                        view.setLayoutParams(new FrameLayout.LayoutParams(dp(150),dp(80)));
                        manager.updateAppWidgetOptions(view.getAppWidgetId(),options(150,80));
                    });
                    waitFor("small height",()->rows().getChildCount()==1&&view.getHeight()==dp(80));
                    capture("快捷记录-紧凑");
                    test.runOnMainSync(()->row("跟智理说").performClick());
                }
            }
            return "7 providers bound and rendered, habit logged and redrawn, quick rows 3 to 1, chat shortcut clicked";
        }finally{
            test.runOnMainSync(()->{
                if(view!=null)((FrameLayout)home.findViewById(android.R.id.content)).removeView(view);
                host.stopListening();host.deleteHost();
            });
            test.getUiAutomation().dropShellPermissionIdentity();
            app.db.remove(id);Bells.cancel(app,id);BoardWidget.refresh(app);
        }
    }
    public static String run(Instrumentation test, Home home)throws Exception{return new WidgetAudit(test,home).run();}
    public static void verifyDeadlines(Instrumentation test,Home home)throws Exception{
        WidgetAudit audit=new WidgetAudit(test,home);
        Shiyu app=audit.app;
        for(String query:BoardWidget.TASK_QUERIES){
            try(var c=app.db.getReadableDatabase().rawQuery("EXPLAIN QUERY PLAN "+query,null)){
                while(c.moveToNext())if(c.getString(3).contains("TEMP B-TREE"))throw new AssertionError("widget sorts entire task set: "+query);
            }
        }
        test.getUiAutomation().adoptShellPermissionIdentity(android.Manifest.permission.BIND_APPWIDGET);
        try{
            test.runOnMainSync(audit.host::startListening);
            audit.bind(BoardWidget.Tasks.class,340,320);
            audit.awaitTitle("待办清单");
            String[] titles={"旧格式","仅日期","仅提醒","定时"};
            String[] labels={"截止 2001-01-02 10:25","截止 2001-01-03","提醒 2001-01-04 11:15",
                    "截止 2001-01-06 16:30 · 提醒 2001-01-01 09:15"};
            for(int n=0;n<titles.length;n++){
                final int position=n;
                audit.waitFor("deadline row "+titles[n],()->{
                    View row=audit.row("截止回归·"+titles[position]);
                    return row!=null && audit.rows().indexOfChild(row)==position &&
                            labels[position].contentEquals(((TextView)row.findViewById(R.id.board_label)).getText());
                });
            }
            if(audit.row("截止回归·已完成")!=null)throw new AssertionError("completed task on widget");
            audit.output.mkdirs();audit.capture("待办清单-截止与提醒");
            Ledger.Item item=app.db.list("title=?","截止回归·仅日期").get(0);
            item.metadata=Organizer.object(item.metadata).put("planDate","2001-01-01").toString();
            app.db.save(item);BoardWidget.refresh(app);
            audit.waitFor("rescheduled checklist first",()->audit.rows().getChildAt(0)==audit.row(item.title));
            app.org.toggle(item.id);BoardWidget.refresh(app);
            audit.waitFor("completed checklist removed",()->audit.row(item.title)==null);
            test.runOnMainSync(()->audit.row("截止回归·定时").performClick());
        }finally{
            test.runOnMainSync(()->{
                if(audit.view!=null)((FrameLayout)home.findViewById(android.R.id.content)).removeView(audit.view);
                audit.host.stopListening();audit.host.deleteHost();
            });
            test.getUiAutomation().dropShellPermissionIdentity();
        }
    }
    public static void openTomorrow(Instrumentation test, Home home, boolean deleted){
        WidgetAudit audit=new WidgetAudit(test,home);
        test.getUiAutomation().adoptShellPermissionIdentity(android.Manifest.permission.BIND_APPWIDGET);
        try{
            test.runOnMainSync(audit.host::startListening);
            Class<?> provider=app.van.timetable.widget.DualWidget.class;
            audit.bind(provider,300,190);
            int id=audit.view.getAppWidgetId();
            if(deleted){
                home.getSharedPreferences("widgets",0).edit().putString("schedule_"+id,"qa-deleted-schedule").commit();
                home.sendBroadcast(new Intent(home,provider).setAction("app.van.timetable.REFRESH")
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id));
                audit.waitFor("deleted binding visible",()->{
                    TextView label=audit.view.findViewById(R.id.widget_name);
                    return label!=null&&"绑定课表已删除".contentEquals(label.getText());
                });
                test.runOnMainSync(()->audit.view.findViewById(R.id.tomorrow_empty).performClick());
            }else{
                audit.waitFor("tomorrow course row",()->{
                    ListView list=audit.view.findViewById(R.id.tomorrow_list);
                    return list!=null&&list.getChildCount()>0&&list.getChildAt(0).findViewById(R.id.item_name)!=null;
                });
                test.runOnMainSync(()->{
                    ListView list=audit.view.findViewById(R.id.tomorrow_list);
                    list.performItemClick(list.getChildAt(0),0,list.getItemIdAtPosition(0));
                });
            }
        }finally{
            test.runOnMainSync(()->{
                if(audit.view!=null)((FrameLayout)home.findViewById(android.R.id.content)).removeView(audit.view);
                audit.host.stopListening();audit.host.deleteHost();
            });
            test.getUiAutomation().dropShellPermissionIdentity();
        }
    }
}
