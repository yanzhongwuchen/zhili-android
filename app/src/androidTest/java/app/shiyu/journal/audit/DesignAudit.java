package app.shiyu.journal.audit;

import android.app.Activity;
import app.shiyu.journal.WidgetAudit;
import app.van.timetable.widget.WidgetSettingsActivity;
import app.shiyu.journal.TimetableAudit;
import app.shiyu.journal.ScheduleChatAudit;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Pixel comparisons use the actual installed release and the original HTML on one WebView engine. */
public class DesignAudit extends Instrumentation {
    private WebView app,reference;
    private FrameLayout frame;
    private File directory;
    private final JSONArray pages=new JSONArray();

    private String agenda;
    private boolean timetableOnly,checkAlarm,performance,motion,profile,widgets;
    @Override public void onCreate(Bundle args){super.onCreate(args);agenda=args==null?null:args.getString("agenda");widgets=args!=null&&"true".equals(args.getString("widgets"));profile=args!=null&&"true".equals(args.getString("profile"));motion=args!=null&&"true".equals(args.getString("motion"));performance=args!=null&&"true".equals(args.getString("performance"));checkAlarm=args!=null&&"true".equals(args.getString("reminder"));timetableOnly=args!=null&&"true".equals(args.getString("timetable"));start();}

    private String asset(String name)throws IOException{
        try(InputStream in=getContext().getAssets().open(name)){
            return new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
    }
    private WebView findWeb(View v){
        if(v instanceof WebView)return (WebView)v;
        if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            WebView found=findWeb(group.getChildAt(i));if(found!=null)return found;
        }
        return null;
    }
    private String js(WebView w,String expression)throws Exception{
        CountDownLatch done=new CountDownLatch(1);AtomicReference<String> result=new AtomicReference<>();
        String wrapper="(()=>{try{return {ok:true,value:(()=>{"+expression+"})()}}catch(e){return {error:String(e),stack:e.stack}}})()";
        runOnMainSync(()->w.evaluateJavascript(wrapper,r->{result.set(r);done.countDown();}));
        if(!done.await(12,TimeUnit.SECONDS))throw new IOException("WebView timed out");
        JSONObject json=new JSONObject(result.get());
        if(json.has("error"))throw new IOException(json.toString());
        return json.optString("value","");
    }
    private void ready(WebView w,String condition)throws Exception{
        for(int n=0;n<60;n++){
            if(js(w,"return "+condition).equals("true"))return;
            SystemClock.sleep(180);
        }
        throw new IOException("Page not ready: "+condition);
    }
    private void show(WebView w){
        runOnMainSync(()->{reference.setVisibility(w==reference?View.VISIBLE:View.INVISIBLE);app.setVisibility(w==app?View.VISIBLE:View.INVISIBLE);});
    }
    private void shot(WebView w,String name)throws Exception{
        js(w,"document.getAnimations().forEach(a=>{try{a.finish()}catch(e){}}); void document.body.offsetHeight;window.auditPaint=false;requestAnimationFrame(()=>requestAnimationFrame(()=>window.auditPaint=true))");
        ready(w,"window.auditPaint");
        CountDownLatch committed=new CountDownLatch(1);
        runOnMainSync(()->w.postVisualStateCallback(1,new WebView.VisualStateCallback(){
            @Override public void onComplete(long id){w.invalidate();committed.countDown();}
        }));
        if(!committed.await(8,TimeUnit.SECONDS))throw new IOException("Frame not committed: "+name);
        SystemClock.sleep(1100);
        int[] rect=new int[4];
        runOnMainSync(()->{w.getLocationOnScreen(rect);rect[2]=w.getWidth();rect[3]=w.getHeight();});
        Bitmap full=getUiAutomation().takeScreenshot();
        if(full==null)throw new IOException("No screen capture");
        Bitmap cropped=Bitmap.createBitmap(full,rect[0],rect[1],rect[2],rect[3]);
        try(FileOutputStream out=new FileOutputStream(new File(directory,name+".png"))){cropped.compress(Bitmap.CompressFormat.PNG,100,out);}
        if(cropped!=full)cropped.recycle();full.recycle();
    }
    private String metrics(WebView w,String selectors)throws Exception{
        return js(w,"const out={};for(const s of "+JSONObject.quote(selectors)+".split('|')){const el=document.querySelector(s);if(!el)throw Error('missing '+s);"
            +"const r=el.getBoundingClientRect(),c=getComputedStyle(el);out[s]=[r.x,r.y,r.width,r.height,c.fontSize,c.borderRadius,c.backgroundColor,c.color].map(v=>typeof v==='number'?Math.round(v*10)/10:v)}return JSON.stringify(out)");
    }
    private void page(String name,String original,String release,String selectors)throws Exception{
        show(reference);js(reference,original);shot(reference,name+"-HTML");JSONObject before=new JSONObject(metrics(reference,selectors));
        show(app);js(app,release);shot(app,name+"-APK");JSONObject after=new JSONObject(metrics(app,selectors));
        pages.put(new JSONObject().put("page",name).put("html",before).put("apk",after));
    }
    private void onScreen(String label,boolean click)throws IOException{
        String owner="";
        for(int n=0;n<65;n++){
            var root=getUiAutomation().getRootInActiveWindow();
            var nodes=new java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();
            if(root!=null){nodes.add(root);owner=String.valueOf(root.getPackageName());}
            while(!nodes.isEmpty()){
                var node=nodes.removeFirst();
                if(node.isVisibleToUser() && (String.valueOf(node.getText()).contains(label)||
                        String.valueOf(node.getContentDescription()).contains(label)||(label.startsWith(":id/") && String.valueOf(node.getViewIdResourceName()).endsWith(label)))){
                    if(!click)return;
                    for(var target=node;target!=null;target=target.getParent()){
                        if(target.isClickable() && target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return;
                    }
                }
                for(int i=0;i<node.getChildCount();i++){var child=node.getChild(i);if(child!=null)nodes.addLast(child);}
            }
            SystemClock.sleep(120);
        }
        throw new IOException("Missing control: "+label+" in "+owner);
    }
    private void verifyCalendarEntry(Activity home)throws Exception{
        var prefs=home.getSharedPreferences("zhili",0);
        String options=prefs.getString("options","{}");
        try {
            js(app,"nav('chat');api('calendarSharing',{schedule:false,calendar:false});refresh();document.querySelector('#chatSchedule').click()");
            ready(app,"sheet.open && !$('#shareSchedule').checked && $('#shareCalendar').disabled");
            js(app,"$('#shareSchedule').click();$('#sheetForm button[type=submit]').click();nav('settings')");
            ready(app,"document.querySelector('[data-id=modelSchedule]').getAttribute('aria-checked')==='true'");
            js(app,"nav('chat');$('#chatSchedule').click();$('#shareCalendar').click();$('#sheetForm button[type=submit]').click()");
            if(home.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                onScreen(":id/permission_deny_button",true);
                ready(app,"!S.options.modelCalendar && !S.calendarGranted");
                js(app,"$('#chatSchedule').click();$('#shareCalendar').click();$('#sheetForm button[type=submit]').click()");
                onScreen(":id/permission_allow_button",true);
            }
            ready(app,"S.options.modelCalendar && S.calendarGranted && $('#chatSchedule').textContent.includes('手机日历')");
            js(app,"nav('settings');document.querySelector('[data-id=modelSchedule]').click();nav('chat')");
            ready(app,"!S.options.modelSchedule && !S.options.modelCalendar && $('#chatSchedule').textContent.includes('关闭')");
        }finally{prefs.edit().putString("options",options).commit();}
    }
    private void courseScreenshot(String name, boolean dark) throws Exception {
        waitForIdleSync();
        SystemClock.sleep(450);
        Bitmap screen=getUiAutomation().takeScreenshot();
        if(screen==null) throw new IOException("Missing screenshot");
        try {
            int matched=0;
            int bg=android.graphics.Color.parseColor(dark?"#0d1117":"#f7f8fa");
            for(int y=screen.getHeight()/12;y<screen.getHeight()*9/10;y+=8)
                for(int x=0;x<screen.getWidth();x+=8) if(screen.getPixel(x,y)==bg) matched++;
            if(matched<100) throw new IOException("Journal background missing on "+name+" ("+matched+")");
            try(FileOutputStream out=new FileOutputStream(new File(directory,name+".png"))) {
                screen.compress(Bitmap.CompressFormat.PNG,100,out);
            }
        } finally { screen.recycle(); }
    }

    private void verifyCourseStyle(boolean dark) throws Exception {
        String mode=dark?"dark":"light";
        js(app,"prefs({theme:'"+mode+"'});nav('course');action('scheduleTools');document.querySelector('[data-a=fullCourse][data-id=main]').click()");
        onScreen("线性代数",false);
        courseScreenshot("week-"+mode,dark);
        onScreen("日课表",true);
        onScreen("前一天",false);
        courseScreenshot("day-"+mode,dark);
        onScreen("周课表",true);
        onScreen("线性代数",true);
        onScreen("课程备注",false);
        courseScreenshot("detail-"+mode,dark);
        onScreen("返回",true);
        onScreen("导入课表",true);
        onScreen("选择本地课表文件",false);
        courseScreenshot("import-"+mode,dark);
        onScreen("返回",true);
        onScreen("课表菜单",true);
        onScreen("课表管理",true);
        onScreen("新建课表",false);
        courseScreenshot("manage-"+mode,dark);
        onScreen("返回",true);
        onScreen("返回",true);
        ready(app,"document.visibilityState==='visible'");
    }

    private void verifyTimetableSetup(app.shiyu.journal.Shiyu application)throws Exception{
        Intent open=new Intent(getTargetContext(),app.van.timetable.ai.AssistantActivity.class);
        Activity assistant=startActivitySync(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ActivityMonitor monitor=addMonitor(application.textSetupIntent().getComponent().getClassName(),null,false);
        try{
            onScreen("管理 API 配置",true);
            onScreen("配置文本模型",true);
            Activity setup=waitForMonitorWithTimeout(monitor,6000);
            if(setup==null)throw new IOException("Missing shared editor");
            AtomicReference<WebView> editor=new AtomicReference<>();
            runOnMainSync(()->editor.set(findWeb(setup.getWindow().getDecorView())));
            ready(editor.get(),"document.querySelector('#sheet')?.open && document.querySelector('[name=model]')?.value==='fixture-text'");
            js(editor.get(),"document.querySelector('[name=model]').value='fixture-reopened';document.querySelector('#sheetForm').requestSubmit()");
            onScreen("fixture-reopened",false);
            if(!setup.isFinishing())throw new IOException("Settings did not return to timetable");
        }finally{removeMonitor(monitor);runOnMainSync(assistant::finish);}
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if(timetableOnly){
                Intent start=getTargetContext().getPackageManager().getLaunchIntentForPackage(getTargetContext().getPackageName());
                start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivitySync(start);
                result.putString("timetable",TimetableAudit.run(getTargetContext(),getContext(),checkAlarm));
                finish(Activity.RESULT_OK,result);return;
            }
            directory=new File(getTargetContext().getExternalFilesDir(null),"design-1.0.1");
            if(!directory.mkdirs()&&!directory.isDirectory())throw new IOException("Cannot create capture directory");
            Intent launch=getTargetContext().getPackageManager().getLaunchIntentForPackage(getTargetContext().getPackageName());
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
            Activity home=startActivitySync(launch);
            runOnMainSync(()->{app=findWeb(home.getWindow().getDecorView());frame=(FrameLayout)app.getParent();});
            ready(app,"typeof S!=='undefined'&&!!S.version");
            if(agenda!=null){
                if(agenda.equals("schedule-chat") || agenda.equals("phone-calendar")){
                    boolean phone=agenda.equals("phone-calendar");
                    if(phone)verifyCalendarEntry(home);
                    result.putString("scheduleChat",ScheduleChatAudit.INSTANCE.run((app.shiyu.journal.Shiyu)home.getApplication(),this,phone));
                    finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.equals("task-range")){
                    result.putString("range",js(app,asset("task-range.js")));
                    directory=new File(getTargetContext().getExternalFilesDir(null),"range-tasks");
                    if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("No capture directory");
                    shot(app,"task-list");
                    finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.equals("settings-md")){
                    directory=new File(getTargetContext().getExternalFilesDir(null),"settings-1.2.7");
                    if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("No capture directory");
                    var prefs=getTargetContext().getSharedPreferences("zhili",0);
                    String before=prefs.getString("options","{}");
                    try {
                        for(String mode:new String[]{"light","dark"}){
                            js(app,"prefs({theme:'"+mode+"'});nav('settings')");
                            shot(app,"settings-"+mode);
                            js(app,"document.querySelector('[data-a=settingsDoc][data-id=guide]').click()");
                            ready(app,"sheet.open && !!sheet.querySelector('.journal-md table td') && !!sheet.querySelector('.journal-md blockquote')");
                            var linkFilter=new android.content.IntentFilter(Intent.ACTION_VIEW);
                            linkFilter.addCategory(Intent.CATEGORY_BROWSABLE);
                            linkFilter.addDataScheme("https");
                            var linkMonitor=addMonitor(linkFilter,new Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null),true);
                            try {
                                js(app,"sheet.querySelector('.journal-md a').click()");
                                if(linkMonitor.getHits()!=1)throw new IOException("Markdown link did not launch browser");
                            } finally {removeMonitor(linkMonitor);}
                            shot(app,"guide-"+mode);
                            js(app,"goBack();document.querySelector('[data-a=settingsDoc][data-id=release]').click()");
                            ready(app,"sheet.open && !!sheet.querySelector('.journal-md li strong')");
                            js(app,"goBack();"+asset("settings-md.js"));
                            shot(app,"release-"+mode);
                            js(app,"goBack()");
                        }
                        Intent widgetIntent=new Intent(getTargetContext(),WidgetSettingsActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,27120);
                        Activity widget=startActivitySync(widgetIntent);
                        try {
                            onScreen("显示课表",false);
                            courseScreenshot("widget-settings-dark",true);
                        } finally {runOnMainSync(widget::finish);}
                        var migration=new app.shiyu.journal.MigrationAudit(this,(app.shiyu.journal.Shiyu)home.getApplication());
                        migration.checkTransferPreview();
                    } finally {prefs.edit().putString("options",before).commit();}
                    result.putString("settings","Markdown offline and remote fixtures, both themes, option sheets, form values and backup confirmation passed");
                    finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.equals("course-style")){
                    directory=new File(getTargetContext().getExternalFilesDir(null),"style-1.2.6");
                    if(!directory.isDirectory()&&!directory.mkdirs()) throw new IOException("No capture directory");
                    var prefs=getTargetContext().getSharedPreferences("zhili",0);
                    String before=prefs.getString("options","{}");
                    try {
                        TimetableAudit.withStyleSchedule((app.shiyu.journal.Shiyu)home.getApplication(),()->{
                            try {verifyCourseStyle(false);verifyCourseStyle(true);}
                            catch(Exception error){throw new IllegalStateException(error);}
                        });
                    } finally {prefs.edit().putString("options",before).commit();}
                    result.putString("appearance","Week, day, course detail, import and management matched the journal in light and dark modes");
                    finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.equals("transfer-seed")){
                    ready(app,"S.version==='1.2.4' && S.items.length===0 && !S.text.active");
                    js(app,"""
                        api('category',{old:'',name:'星图计划',color:'blue',position:0});
                        for(const [kind,title,extra] of [['habit','打卡',{frequency:'daily'}],['course','课程',{weekday:1,period:1,firstWeek:1,lastWeek:53}]])
                          api('edit',{item:{kind,title:'迁移125·'+title,category:'学习/课程',...extra}});
                        refresh();api('toggle',{id:S.items.find(i=>i.kind==='habit').id});
                        api('send',{body:'明天下午三点提醒我迁移125·报告'});refresh()
                        """);
                    ready(app,"S.drafts.length===1&&!S.busy");
                    js(app,"api('accept',{ids:[S.drafts[0].id]});api('send',{body:'明天下午四点提醒我迁移125·待确认'});refresh()");
                    ready(app,"S.drafts.length===1&&!S.busy");
                    finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.startsWith("transfer-")){
                    var application=(app.shiyu.journal.Shiyu)home.getApplication();
                    var audit=new app.shiyu.journal.MigrationAudit(this,application);
                    if(agenda.equals("transfer-export")){
                        audit.categoryCheck();
                        audit.picker(false);
                    }else if(agenda.equals("transfer-restore")){
                        audit.brokenFile();
                        audit.picker(true);audit.verify();audit.restoredAlarm();
                    }else if(agenda.equals("transfer-pending")){
                        audit.simulatePending();
                    }else if(agenda.equals("transfer-resumed")){
                        audit.verify();
                        js(app,"api('send',{body:'明天下午三点提醒我交实验报告'});refresh()");
                        ready(app,"!S.busy&&S.drafts.some(d=>d.item.title==='交实验报告'&&d.item.category==='学业验收')");
                    }else if(agenda.equals("transfer-page")){
                        audit.pagerSeed();
                        try{
                            result.putString("nativeSearch",audit.measurePages());
                            js(app,"refresh();cat='分页125';nav('archive')");
                            ready(app,"!loadingPage&&archiveShown===40");
                            js(app,"""
                                const input=$('#search');input.value='旧关键词';input.dispatchEvent(new Event('input',{bubbles:true}));
                                input.value='中文 搜索 1499';input.dispatchEvent(new Event('compositionend',{bubbles:true}));
                                """);
                            ready(app,"!loadingPage&&$('#results .archive-title')?.textContent==='分页125·1499'");
                            js(app,"$('#search').value='';$('#search').dispatchEvent(new Event('input',{bubbles:true}));tag='百分%_号';draw()");
                            ready(app,"!loadingPage&&archiveShown===40&&!moreArchive.hidden");
                            js(app,"appendArchivePage()");
                            ready(app,"!loadingPage&&archiveShown===80&&new Set([...document.querySelectorAll('.archive-card')].map(n=>n.dataset.id)).size===80");
                        }finally{audit.pagerClean();}
                    }else throw new IOException("Unknown transfer test");
                    result.putString("transfer",agenda+" passed");finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.equals("review-seed")||agenda.equals("review-verify")){
                    if(agenda.equals("review-seed")){
                        ready(app,"S.version==='1.2.3'");
                        js(app,"""
                            for(const [name,kind,fields] of [
                              ['未来截止','task',{planDate:ymd(day(7))}],['今日截止','checklist',{planDate:todayKey()}],
                              ['未来活动','event',{startAt:local(day(2)),endAt:local(day(3))}],
                              ['跨日活动','event',{startAt:local(day(-1)),endAt:local(day(2))}],
                              ['未定日期','task',{}],['已完成','task',{done:true,planDate:todayKey()}]]){
                               api('edit',{item:{kind,title:'智理124回归·'+name,category:'生活',...fields}});
                            }
                            """);
                    }else{
                        ready(app,"S.version==='1.2.4'");
                        js(app,"""
                            reviewPanel();
                            const rows=[...sheet.querySelectorAll('.card strong')].map(el=>el.textContent);
                            for(const [name,expected] of [['未来截止',false],['今日截止',true],['未来活动',false],
                                ['跨日活动',true],['未定日期',true],['已完成',false]]){
                                if(rows.includes('智理124回归·'+name)!==expected)throw Error('review '+name);
                            }
                            closeSheet();for(const item of S.items.filter(i=>i.title.startsWith('智理124回归·')))api('remove',{id:item.id});
                            """);
                    }
                    result.putString("review",agenda);finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.equals("maintenance")){
                    var check=new app.shiyu.journal.MaintenanceAudit((app.shiyu.journal.Home)home);
                    try{
                        long first=check.seedMessages();
                        js(app,"refresh();nav('chat');if(S.messages.length!==50||!S.earlier)throw Error('recent window');action('earlier');if(S.messages.length!==100)throw Error('older cursor');source("+first+");if(!document.querySelector('#msg-"+first+"').classList.contains('focused'))throw Error('source');action('latestChat');if(S.messages.length!==50)throw Error('latest');if(api('state',{itemRevision:S.itemRevision}).items)throw Error('archive recopied')");
                        android.content.IntentFilter filter=new android.content.IntentFilter(Intent.ACTION_CREATE_DOCUMENT);
                        filter.addCategory(Intent.CATEGORY_OPENABLE);filter.addDataType("text/markdown");
                        var picker=addMonitor(filter,null,true);
                        try{
                            js(app,"api('export',{format:'md',text:'归档测试数据'.repeat(120000)})");
                            if(picker.getHits()!=1)throw new IOException("System picker not requested");
                            var created=addMonitor(home.getClass().getName(),null,false);
                            try{
                                runOnMainSync(home::recreate);
                                var recreated=(app.shiyu.journal.Home)waitForMonitorWithTimeout(created,8000);
                                if(recreated==null||recreated==home)throw new IOException("Activity recreation");
                                check.finishExport(this,recreated);
                            }finally{removeMonitor(created);}
                        }finally{removeMonitor(picker);}
                        result.putString("maintenance","WAL; 50/100 messages; historical source; unchanged archive omitted; recreated Activity exported identical 1.8 MB of UTF-8");
                    }finally{check.close();}
                    finish(Activity.RESULT_OK,result);return;
                }
                if(agenda.equals("deadline-seed")||agenda.equals("deadline-verify")){
                    if(agenda.equals("deadline-seed")){
                        ready(app,"['1.2.1','1.2.2'].includes(S.version)");
                        js(app,asset("deadline-seed.js"));
                        result.putString("deadlines","Old-version tasks and checklist saved");
                    }else{
                        WidgetAudit.verifyDeadlines(this,(app.shiyu.journal.Home)home);
                        ready(app,"sheet.open && $('#sheetForm').elements.title.value==='截止回归·定时' && sheet.textContent.includes('2001-01-06 16:30') && sheet.textContent.includes('2001-01-01 09:15')");
                        js(app,"closeSheet();for(const i of S.items.filter(i=>i.title.startsWith('截止回归·')))api('remove',{id:i.id});refresh()");
                        result.putString("deadlines","migrated task widget ordering, two times, no-time checklist, reschedule, completion and detail click passed");
                    }
                    finish(Activity.RESULT_OK,result);return;
                }
                final String token="智理整合验收";
                if(agenda.equals("seed")||agenda.equals("reseed")){
                    ready(app,agenda.equals("seed")?"S.version==='1.1.7'":"S.version==='1.2.0'");
                    js(app,asset("agenda-seed.js"));
                    ready(app,"(api('courseOverview',{date:todayKey(),days:1}).rows||[]).some(i=>i.title==='智理整合验收课程')");
                    long at=System.currentTimeMillis()+86400000L;
                    JSONObject notice=new JSONObject().put("kind","作业").put("title",token+"旧作业")
                        .put("place","").put("details","升级测试").put("zone",java.time.ZoneId.systemDefault().getId()).put("due",at).put("at",at-60000);
                    if(!getTargetContext().getSharedPreferences("notice_alarms",0).edit().putString("agenda-upgrade-fixture",notice.toString()).commit())
                        throw new IOException("fixture save");
                    result.putString("agenda","previous schedule, task and pending homework seeded");
                }else{
                    ready(app,"S.items.some(i=>i.title==='智理整合验收旧作业' && i.endAt && i.due)");
                    js(app,"nav('course')");
                    ready(app,"document.querySelector('#calTimetablePane').textContent.includes('智理整合验收课程')");
                    result.putString("agenda",js(app,asset("agenda-verify.js")));
                    shot(app,"智理日程-周安排");
                    WidgetAudit.openTomorrow(this,(app.shiyu.journal.Home)home,true);
                    ready(app,"tab==='course' && agendaSchedule==='qa-deleted-schedule' && !$('#missingSchedule').hidden && calendarMode==='day' && ymd(day(weekOffset*7-(day().getDay()+6)%7+selectedWeekday))===ymd(day(1))");
                    ready(app,"$('#timelineList').textContent.includes('智理整合验收今日仍在进行') && !$('#timelineList .tl-card[class*=course-tone]')");
                    js(app,"$('#missingSchedule button').click()");
                    ready(app,"agendaSchedule==='' && $('#missingSchedule').hidden && !!$('#view-course .page-subtitle').textContent");
                    result.putString("widgetAgenda","tomorrow from deleted widget binding retained personal event, then switched to active schedule");
                    js(app,"action('scheduleTools');document.querySelector('[data-a=fullCourse][data-id=import]').click()");
                    onScreen("导入课表",false);
                    getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
                    onScreen("课程工具",false);
                    js(app,"for(const i of S.items.filter(i=>i.title.startsWith('智理整合验收')))api('remove',{id:i.id});refresh()");
                }
                finish(Activity.RESULT_OK,result);return;
            }
            if(widgets){
                var application=(app.shiyu.journal.Shiyu)home.getApplication();
                String date=TimetableAudit.widgetTomorrow(application);
                try {
                    js(app,"api('edit',{item:{kind:'course',title:'组件明日跳转验收',category:'学习/课程',weekday:"+java.time.LocalDate.parse(date).getDayOfWeek().getValue()+",period:1,firstWeek:1,lastWeek:53}});refresh()");
                    ready(app,"(api('courseOverview',{date:"+JSONObject.quote(date)+",days:1}).rows||[]).some(i=>i.title==='组件明日跳转验收')");
                    WidgetAudit.openTomorrow(this,(app.shiyu.journal.Home)home,false);
                    ready(app,"tab==='course' && calendarMode==='day' && $('#missingSchedule').hidden && ymd(day(weekOffset*7-(day().getDay()+6)%7+selectedWeekday))==="+JSONObject.quote(date)+" && $('#timelineList').textContent.includes('组件明日跳转验收')");
                    result.putString("widgetCourse","tomorrow list row opened its course date");
                }finally{
                    js(app,"for(const i of S.items.filter(i=>i.title==='组件明日跳转验收'))api('remove',{id:i.id});refresh()");
                }
                result.putString("widgets",WidgetAudit.run(this,(app.shiyu.journal.Home)home));
                ready(app,"tab==='chat'");
                finish(Activity.RESULT_OK,result);return;
            }
            if(profile){
                var application=(app.shiyu.journal.Shiyu)home.getApplication();
                try(var fixture=new app.shiyu.journal.ProfileFixture(application,checkAlarm)){
                    fixture.seedArchive();
                    js(app,"window.testBase="+JSONObject.quote(fixture.base())+";window.testMarker="+JSONObject.quote(fixture.marker)+";"+asset("profile-audit.js"));
                    ready(app,"typeof window.profileAudit!=='undefined'");
                    String report=js(app,"return JSON.stringify(window.profileAudit)");
                    if(!new JSONObject(report).optBoolean("ok"))throw new IOException(report);
                    if(checkAlarm){
                        if(!getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME))
                            throw new IOException("Unable to open launcher for notification check");
                        ready(app,"document.visibilityState==='hidden'");
                    }
                    fixture.verify();
                    if(checkAlarm)result.putString("reminder","matching notification after leaving app for launcher");
                    verifyTimetableSetup(application);
                    result.putString("profile",report);
                }
                finish(Activity.RESULT_OK,result);return;
            }
            if(performance||motion){
                js(app,asset("sample-archive.js")+"\n"+asset(motion?"motion.js":"performance.js"));
                ready(app,"window.performanceProbe !== undefined");
                result.putString("measurements",js(app,"return JSON.stringify(window.performanceProbe)"));
                finish(Activity.RESULT_OK,result);
                return;
            }
            String before=js(app,"return JSON.stringify(S.items.map(i=>[i.id,i.title]))");
            shot(app,"实际数据-首页");
            String html=asset("prototype.html");
            String layout="<style>.demo-toolbar,.status-bar{display:none!important}body{padding:0!important}.phone-frame{width:100vw!important;height:100dvh!important;border-radius:0!important;box-shadow:none!important}</style>";
            String original=html.replace("</head>",layout+"</head>");
            runOnMainSync(()->{
                reference=new WebView(home);reference.getSettings().setJavaScriptEnabled(true);reference.getSettings().setBlockNetworkLoads(true);
                frame.addView(reference,new FrameLayout.LayoutParams(-1,-1));
                reference.loadDataWithBaseURL("https://prototype.invalid/",original,"text/html","UTF-8",null);
            });
            ready(reference,"typeof state!=='undefined'&&!!document.querySelector('.nav-item')");
            js(reference,"state.settings.courseShowNav=true;renderBottomNav()");
            String sample=js(reference,"return JSON.stringify(state)");
            js(app,asset("sample-archive.js")+"\n"+asset("fixture.js")+"\npreviewData("+sample+");draw()");
            page("今日","switchTab('today')","nav('today')",
                ".view.active .page-header|.overdue-card|.todo-row|.habit-card|.bottom-nav|.nav-item.active");
            page("课表","switchTab('calendar')","nav('course')",
                ".view.active .page-header|.segmented|.week-nav|.bottom-nav");
            page("时间轴","setCalMode('timeline')","calendarMode='day';draw()",
                ".day-strip|.day-pill.active|.timeline-item|.tl-card|.bottom-nav");
            page("归档","switchTab('archive')","S.items=S.items.filter(i=>auditArchiveIds.includes(i.id));nav('archive')",
                ".view.active .page-header|.search-box|.chip-strip|.cat-chip.active|.archive-card|.type-badge|.bottom-nav");
            page("对话","switchTab('chat')","S.items=auditItems;nav('chat')",
                ".chat-header|.persona-select|.chat-messages|.msg-row.user .msg-bubble|.extract-card|.quick-tools|.composer-row|.bottom-nav");
            page("设置","switchTab('settings')","nav('settings')",
                ".view.active .page-header|.settings-profile|.settings-group-title|.settings-card|.settings-item|.toggle|.bottom-nav");
            page("深色首页","document.documentElement.dataset.theme='dark';switchTab('today')","S.options.theme='dark';nav('today')",
                ".page-title|.overdue-card|.todo-row|.habit-card|.bottom-nav|.nav-item.active");
            page("编辑记录","document.documentElement.dataset.theme='light';switchTab('archive');openItemDetail('i1')","S.options.theme='light';nav('archive');detail(1)",
                ".sheet|.sheet-handle|.sheet-title|.form-input|.form-textarea");
            page("新建分类","closeModal();openNewCategoryModal()","closeSheet();action('editCategory','')",
                ".sheet|.sheet-title|.sheet .form-input|.sheet .primary-btn");
            page("粘贴聊天","closeModal();switchTab('chat');openExternalImportModal()","closeSheet();nav('chat');action('paste')",
                ".sheet|.sheet-title|.sheet .form-textarea|.sheet .primary-btn");
            page("四栏首页","closeModal();state.settings.courseShowNav=false;switchTab('today')","closeSheet();S.options.navSchedule=false;nav('today')",
                ".bottom-nav|.nav-item.active|.view.active .section-head");
            page("今日课程","state.settings.courseShowHome=true;renderToday()","S.options.homeCourse=true;draw()",
                ".course-strip|.course-mini-card|.course-badge|.course-name|.bottom-nav");
            js(app,"nav('chat');document.querySelector('[data-a=editDraft]').click();if(!sheet.open||!sheet.querySelector('[name=title]'))throw Error('draft editing');closeSheet();restoreAuditClock();refresh();nav('today')");
            js(app,"nav('archive');const sample=S.items.find(i=>i.kind==='checklist');if(sample){$('#search').value=sample.title;$('#search').dispatchEvent(new Event('input',{bubbles:true}));}");
            ready(app,"!loadingPage&&!archiveTimer");
            String liveChecks=js(app,"""
                const navTo=t=>document.querySelector('[data-a="nav"][data-id="'+t+'"]').click();
                const expect=(v,t)=>{if(!v)throw Error(t)};
                navTo("archive");
                const item=S.items.find(i=>i.kind==="checklist");
                if(item){
                    const search=document.querySelector("#search");
                    search.value=item.title;search.dispatchEvent(new Event("input",{bubbles:true}));
                    const card=document.querySelector(".archive-card");
                    expect(card?.querySelector(".archive-title")?.textContent===item.title,"archive search");
                    card.querySelector(".archive-title").click();
                    expect(sheet.open&&sheet.querySelector('[name="title"]').value===item.title,"record editor");
                    if(item.source){
                        sheet.querySelector('[data-a="source"]').click();
                        expect(tab==="chat"&&document.getElementById("msg-"+item.source)?.classList.contains("focused"),"source jump");
                    }else closeSheet();
                }
                navTo("chat");document.querySelector('[data-a="paste"]').click();
                expect(sheet.open&&sheet.querySelector('[name="external"]'),"paste form");
                goBack();
                navTo("settings");document.querySelector('[data-a="profile"][data-id="text"]').click();
                expect(sheet.open&&sheet.querySelector('[name="key"]').type==="password","BYOK sheet");goBack();
                const initial=S.options.navSchedule!==false;
                const toggleCourse=()=>document.querySelector('[data-a="switch"][data-id="navSchedule"]').click();
                toggleCourse();expect(!!document.querySelector('.nav-item[data-id="course"]')!==initial,"course navigation");
                toggleCourse();expect(!!document.querySelector('.nav-item[data-id="course"]')===initial,"preference restore");
                navTo("today");document.querySelector('[data-a="widget"]').click();
                expect(sheet.open&&sheet.querySelectorAll('[data-a="pinWidget"]').length===7,"widget catalog");
                sheet.querySelector('[data-a="widgetPreview"]').click();
                expect(sheet.querySelector(".widget-wallpaper"),"widget preview");goBack();
                return "release controls passed";
                """);
            result.putString("controls",liveChecks);
            if(!before.equals(js(app,"return JSON.stringify(S.items.map(i=>[i.id,i.title]))")))throw new IOException("Saved data changed");
            try(FileOutputStream out=new FileOutputStream(new File(directory,"layout.json"))){out.write(pages.toString(2).getBytes(StandardCharsets.UTF_8));}
            result.putString("captures",directory.toString());finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){
            result.putString("failure",android.util.Log.getStackTraceString(failure));finish(Activity.RESULT_CANCELED,result);
        }
    }
}
