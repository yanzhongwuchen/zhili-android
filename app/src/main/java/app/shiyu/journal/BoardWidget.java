package app.shiyu.journal;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import java.time.*;

public class BoardWidget extends AppWidgetProvider {
    static void refresh(Context c){
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        int[] ids=manager.getAppWidgetIds(new ComponentName(c,BoardWidget.class));
        if(ids.length>0)new BoardWidget().onUpdate(c,manager,ids);
    }
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids){
        Shiyu app=(Shiyu)c.getApplicationContext(); Ledger db=app.db;
        java.util.List<JournalTimetable.WidgetLine> lines=new java.util.ArrayList<>();
        StringBuilder body=new StringBuilder();ZoneId zone=ZoneId.systemDefault();
        long end=LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        for(Ledger.Item i:db.list("done=0 AND due>0 AND due<?",""+end)){
            if(!i.kind.equals("course")||app.timetable==null||!app.timetable.ownsAlarm(i.id))
                lines.add(new JournalTimetable.WidgetLine(i.due,i.title));
        }
        if(app.timetable!=null)lines.addAll(app.timetable.widgetLines(System.currentTimeMillis(),end));
        lines.sort(java.util.Comparator.comparingLong(JournalTimetable.WidgetLine::getDue));
        int count=lines.size();
        for(JournalTimetable.WidgetLine line:lines.subList(0,Math.min(count,3)))
            body.append(Mind.clock(line.getDue()),11,16).append("   ").append(line.getTitle()).append("\n");
        for(int id:ids){
            RemoteViews w=new RemoteViews(c.getPackageName(),R.layout.board);
            w.setTextViewText(R.id.widget_title,"今日提醒  ·  "+count);w.setTextViewText(R.id.widget_items,count==0?"今天没有待处理的提醒":body.toString().trim());
            w.setOnClickPendingIntent(R.id.widget_root,PendingIntent.getActivity(c,70,new Intent(c,Home.class),PendingIntent.FLAG_IMMUTABLE));
            w.setOnClickPendingIntent(R.id.widget_chat,PendingIntent.getActivity(c,71,new Intent(c,Home.class).putExtra("chat",true),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
            manager.updateAppWidget(id,w);
        }
    }
}
