package app.shiyu.journal;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class BoardWidget extends AppWidgetProvider {
    public static final class Tasks extends BoardWidget {}
    public static final class Habits extends BoardWidget {}
    public static final class Quick extends BoardWidget {}

    enum Kind {
        TODAY("今日提醒", "今天没有待处理的提醒", BoardWidget.class),
        TASKS("待办清单", "待办已经清空", Tasks.class),
        HABITS("习惯打卡", "今天没有打卡安排", Habits.class),
        QUICK("快捷记录", "", Quick.class);

        final String title, empty;
        final Class<? extends BoardWidget> provider;
        Kind(String title, String empty, Class<? extends BoardWidget> provider) {
            this.title = title; this.empty = empty; this.provider = provider;
        }
    }

    private record Line(long due, String label, String title, String route, long id) {}
    private static final int MAX_ROWS = 6;
    private static final String TASK_COLUMNS = "SELECT id,title,due,deadline_local FROM item ";
    static final List<String> TASK_QUERIES = Arrays.asList(
            TASK_COLUMNS+"INDEXED BY task_deadlines WHERE "+Ledger.OPEN_TASKS+" AND deadline_local IS NOT NULL ORDER BY deadline_local,id DESC LIMIT "+MAX_ROWS,
            TASK_COLUMNS+"INDEXED BY task_reminder_order WHERE "+Ledger.OPEN_TASKS+" AND deadline_local IS NULL ORDER BY (due=0),due,id DESC LIMIT "+MAX_ROWS);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M/d");
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean queued = new AtomicBoolean();

    static void refresh(Context context) {
        if (!queued.compareAndSet(false, true)) return;
        Context c = context.getApplicationContext();
        worker.execute(() -> {
            queued.set(false);
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            for (Kind kind : Kind.values())
                update(c, m, kind, m.getAppWidgetIds(new ComponentName(c, kind.provider)));
        });
    }

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        Kind kind = Arrays.stream(Kind.values()).filter(k -> k.provider == getClass()).findFirst().orElse(Kind.TODAY);
        PendingResult result = goAsync();
        worker.execute(() -> {
            try { update(c.getApplicationContext(), manager, kind, ids); }
            finally { if (result != null) result.finish(); }
        });
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        onUpdate(c, m, new int[]{id});
    }

    private static void update(Context c, AppWidgetManager m, Kind kind, int[] ids) {
        if (ids.length == 0) return;
        Content content = new Content((Shiyu)c, kind);
        for (int id : ids) m.updateAppWidget(id, sized(c, content, m.getAppWidgetOptions(id)));
    }

    private static final class Content {
        final Kind kind;
        final List<Line> rows = new ArrayList<>();
        final LocalDate today = LocalDate.now();
        String badge;
        Content(Shiyu app, Kind kind) {
            this.kind = kind;
            switch (kind) {
                case TODAY -> reminders(app);
                case TASKS -> tasks(app);
                case HABITS -> habits(app);
                case QUICK -> {
                    badge = "AI";
                    rows.add(new Line(0, "对话", "跟智理说", "chat", 0));
                    rows.add(new Line(0, "新建", "手动记一条", "manual", 0));
                    rows.add(new Line(0, "粘贴", "整理聊天记录", "paste", 0));
                }
            }
        }
        String time(long millis) {
            if (millis == 0) return "待办";
            ZonedDateTime t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
            if (t.toLocalDate().equals(today)) return t.format(TIME);
            return (t.toLocalDate().isBefore(today) ? "逾期 " : "") + t.format(DATE);
        }
        void reminders(Shiyu app) {
            long end = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
            int count = 0;
            try (Cursor cursor = app.db.getReadableDatabase().rawQuery(
                    "SELECT id,title,due,kind FROM item WHERE done=0 AND due>0 AND due<? ORDER BY due,id",
                    new String[]{Long.toString(end)})) {
                while (cursor.moveToNext()) {
                    long id = cursor.getLong(0), due = cursor.getLong(2);
                    if ("course".equals(cursor.getString(3)) && app.timetable.ownsAlarm(id)) continue;
                    if (count++ < MAX_ROWS) rows.add(new Line(due, time(due), cursor.getString(1), "item", id));
                }
            }
            for (JournalTimetable.WidgetLine line : app.timetable.widgetLines(System.currentTimeMillis(), end)) {
                long due = line.getDue();
                rows.add(new Line(due, time(due), line.getTitle(), "course", 0));
                count++;
            }
            rows.sort(Comparator.comparingLong(Line::due));
            badge = count + " 项";
        }
        void tasks(Shiyu app) {
            var db = app.db.getReadableDatabase();
            badge = DatabaseUtils.longForQuery(db,"SELECT count(*) FROM item WHERE "+Ledger.OPEN_TASKS,null)+" 项";
            // Bound both index scans before reading titles or formatting dates.
            ZoneId zone = ZoneId.systemDefault();
            for (String query : TASK_QUERIES) try (Cursor cursor = db.rawQuery(query,null)) {
                while (cursor.moveToNext()) {
                    long due = cursor.getLong(2);
                    String deadline = cursor.getString(3);
                    long at = due > 0 ? due : Long.MAX_VALUE;
                    String label = due > 0 ? "提醒 "+taskTime(Instant.ofEpochMilli(due).atZone(zone).toLocalDateTime(),false) : "未设时间";
                    if (deadline != null) {
                        boolean dateOnly = deadline.length() == 10;
                        LocalDateTime local = dateOnly ? LocalDate.parse(deadline).atStartOfDay() : LocalDateTime.parse(deadline);
                        at = local.atZone(zone).toInstant().toEpochMilli();
                        String end = taskTime(local,dateOnly);
                        if (!dateOnly && at == due) label = "截止并提醒 "+end;
                        else label = "截止 "+end+(due>0 ? " · "+label : "");
                    }
                    rows.add(new Line(at,label,cursor.getString(1),"item",cursor.getLong(0)));
                }
            }
            rows.sort(Comparator.comparingLong(Line::due).thenComparing(Comparator.comparingLong(Line::id).reversed()));
        }
        String taskTime(LocalDateTime value,boolean dateOnly) {
            LocalDate date=value.toLocalDate();
            String day=date.equals(today)?"今天":date.equals(today.plusDays(1))?"明天":
                    date.getYear()==today.getYear()?date.format(DATE):date.toString();
            return dateOnly?day:day+" "+value.format(TIME);
        }
        void habits(Shiyu app) {
            int done = 0;
            for (Ledger.Item i : app.db.list("kind='habit' AND done=0")) {
                if (today.getDayOfWeek().getValue() > 5 && "weekdays".equals(Organizer.object(i.metadata).optString("frequency"))) continue;
                boolean checked = app.org.checkedToday(i);
                if (checked) done++;
                rows.add(new Line(checked ? 1 : 0, checked ? "已打卡" : "打卡", i.title, checked ? "item" : "check", i.id));
            }
            rows.sort(Comparator.comparingLong(Line::due));
            badge = done + "/" + rows.size();
        }
    }

    private static RemoteViews sized(Context c, Content content, Bundle options) {
        if (Build.VERSION.SDK_INT >= 31) {
            ArrayList<SizeF> sizes = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            if (sizes != null && !sizes.isEmpty() && sizes.size() <= 16) {
                Map<SizeF, RemoteViews> views = new LinkedHashMap<>();
                for (SizeF size : sizes) views.put(size, render(c, content, size.getHeight()));
                return new RemoteViews(views);
            }
        }
        int small = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 100);
        int large = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, small);
        return new RemoteViews(render(c, content, small), render(c, content, large));
    }

    private static RemoteViews render(Context c, Content data, float height) {
        RemoteViews board = new RemoteViews(c.getPackageName(), R.layout.board);
        board.setTextViewText(R.id.widget_title, data.kind.title);
        board.setTextViewText(R.id.widget_badge, data.badge);
        String primary = switch(data.kind) { case TASKS -> "archive"; case QUICK -> "chat"; default -> "today"; };
        board.setOnClickPendingIntent(R.id.widget_root, open(c, primary, 0));
        board.setOnClickPendingIntent(R.id.widget_chat, open(c, "chat", 0));
        float scale = Math.max(1f, c.getResources().getConfiguration().fontScale);
        float available = height - 18 - 24 * scale;
        boolean footer = data.kind != Kind.QUICK && available >= 92 * scale;
        board.setViewVisibility(R.id.widget_chat, footer ? View.VISIBLE : View.GONE);
        float rowHeight=data.kind==Kind.TASKS?Math.max(40,38*scale):Math.max(36,24*scale);
        int capacity = Math.max(1, Math.min(MAX_ROWS, (int)((available - (footer ? 32 : 0)) / rowHeight)));
        board.removeAllViews(R.id.widget_rows);
        List<Line> rows = data.rows.isEmpty() ? Collections.singletonList(new Line(0, "", data.kind.empty, primary, 0)) : data.rows;
        for (Line line : rows.subList(0, Math.min(rows.size(), capacity))) {
            RemoteViews row = new RemoteViews(c.getPackageName(), data.kind==Kind.TASKS?R.layout.board_task_row:R.layout.board_row);
            row.setTextViewText(R.id.board_label, line.label);
            row.setViewVisibility(R.id.board_label, line.label.isEmpty() ? View.GONE : View.VISIBLE);
            row.setTextViewText(R.id.board_text, line.title);
            row.setOnClickPendingIntent(R.id.board_row, "check".equals(line.route)
                    ? checkHabit(c, line.id, data.today) : open(c, line.route, line.id));
            board.addView(R.id.widget_rows, row);
        }
        return board;
    }

    private static PendingIntent open(Context c, String route, long id) {
        Intent intent = new Intent(c, Home.class).setData(Uri.parse("zhili://widget/" + route + "/" + id))
                .putExtra("widgetRoute", route).putExtra("item", id);
        return PendingIntent.getActivity(c, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent checkHabit(Context c, long id, LocalDate date) {
        Intent intent = new Intent(c, Bells.class).setAction("widgetHabit")
                .setData(Uri.parse("zhili://habit/" + date + "/" + id)).putExtra("day", date.toString());
        return PendingIntent.getBroadcast(c, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }
}
