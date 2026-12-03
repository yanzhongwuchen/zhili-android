package app.shiyu.journal;

import android.Manifest;
import android.app.Instrumentation;
import android.content.*;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import java.time.*;

/** Seed a temporary LOCAL calendar using the instrumentation shell identity only. */
public final class CalendarFixture implements AutoCloseable {
    private final Instrumentation test;
    private final ContentResolver resolver;
    private final String account="zhili-audit-"+System.nanoTime();
    private Uri calendar;
    public CalendarFixture(Instrumentation test) {
        this.test=test;
        resolver=test.getTargetContext().getContentResolver();
    }
    private Uri asOwner(Uri base){
        return base.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER,"true")
                .appendQueryParameter(Calendars.ACCOUNT_NAME,account)
                .appendQueryParameter(Calendars.ACCOUNT_TYPE,CalendarContract.ACCOUNT_TYPE_LOCAL).build();
    }
    public void seed(){
        test.getUiAutomation().adoptShellPermissionIdentity(Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR);
        try{
            ContentValues c=new ContentValues();
            c.put(Calendars.ACCOUNT_NAME,account); c.put(Calendars.ACCOUNT_TYPE,CalendarContract.ACCOUNT_TYPE_LOCAL);
            c.put(Calendars.NAME,account); c.put(Calendars.CALENDAR_DISPLAY_NAME,account);
            c.put(Calendars.OWNER_ACCOUNT,account); c.put(Calendars.VISIBLE,1); c.put(Calendars.SYNC_EVENTS,1);
            c.put(Calendars.CALENDAR_ACCESS_LEVEL,Calendars.CAL_ACCESS_OWNER);
            calendar=resolver.insert(asOwner(Calendars.CONTENT_URI),c);
            if(calendar==null)throw new AssertionError("calendar insert");
            LocalDate day=LocalDate.of(2027,2,6);
            ZoneId local=ZoneId.systemDefault();
            add("audit overnight",day.minusDays(1).atTime(23,30).atZone(local),day.atTime(0,30).atZone(local),false,false);
            add("audit midnight end",day.minusDays(1).atTime(22,0).atZone(local),day.atStartOfDay(local),false,false);
            add("audit all day",day.atStartOfDay(ZoneOffset.UTC),day.plusDays(2).atStartOfDay(ZoneOffset.UTC),true,false);
            add("audit repeating",day.minusDays(7).atTime(12,0).atZone(local),day.minusDays(7).atTime(13,0).atZone(local),false,true);
        }finally{test.getUiAutomation().dropShellPermissionIdentity();}
    }
    private void add(String title,ZonedDateTime start,ZonedDateTime end,boolean allDay,boolean weekly){
        ContentValues values=new ContentValues();
        values.put(Events.CALENDAR_ID,ContentUris.parseId(calendar)); values.put(Events.TITLE,title);
        values.put(Events.DESCRIPTION,"audit private description"); values.put(Events.EVENT_LOCATION,"audit private location");
        values.put(Events.ALL_DAY,allDay?1:0); values.put(Events.EVENT_TIMEZONE,allDay?"UTC":start.getZone().getId());
        values.put(Events.DTSTART,start.toInstant().toEpochMilli());
        if(weekly){values.put(Events.RRULE,"FREQ=WEEKLY;COUNT=3");values.put(Events.DURATION,"PT1H");}
        else values.put(Events.DTEND,end.toInstant().toEpochMilli());
        if(resolver.insert(asOwner(Events.CONTENT_URI),values)==null)throw new AssertionError("event insert");
    }
    @Override public void close(){
        if(calendar==null)return;
        test.getUiAutomation().adoptShellPermissionIdentity(Manifest.permission.WRITE_CALENDAR,Manifest.permission.READ_CALENDAR);
        try{resolver.delete(asOwner(ContentUris.withAppendedId(Calendars.CONTENT_URI,ContentUris.parseId(calendar))),null,null);}
        finally{test.getUiAutomation().dropShellPermissionIdentity();}
    }
}
