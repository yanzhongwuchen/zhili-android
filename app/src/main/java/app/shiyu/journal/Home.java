package app.shiyu.journal;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.FutureTask;

public class Home extends Activity {
    WebView web;
    Shiyu app;
    private String exportToken, pickedUri="",pickedType="";
    private volatile String pickedName="";
    private long replacementMessage,replacementAt,showMessage;
    private static final java.util.concurrent.ExecutorService exportWriter=java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean ready;
    private final java.util.concurrent.ExecutorService profileWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private java.util.concurrent.Future<?> profileJob;
    private final java.util.concurrent.ExecutorService archiveWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private java.util.concurrent.Future<?> archiveJob;
    private static final int PICK=4,EXPORT=5,REPLACE_FILE=47,CALENDAR_PERMISSION=45,CALENDAR_SETTINGS=46;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);app=(Shiyu)getApplication();
        if(saved!=null){pickedUri=saved.getString("uri","");pickedName=saved.getString("name","");pickedType=saved.getString("mime","");exportToken=saved.getString("exportToken");replacementMessage=saved.getLong("replacementMessage");replacementAt=saved.getLong("replacementAt");showMessage=saved.getLong("showMessage");}
        FrameLayout frame=new FrameLayout(this);
        try{web=new WebView(this);}catch(RuntimeException unavailable){
            TextView help=new TextView(this);help.setPadding(44,100,44,44);help.setTextSize(18);
            help.setText("智理需要 Android System WebView 来显示界面。请在系统设置中启用或更新 WebView，再重新打开智理。你的记录仍保存在手机上。");
            setContentView(help);return;
        }
        frame.addView(web);setContentView(frame);
        if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);frame.setOnApplyWindowInsetsListener((v,ins)->{
            android.graphics.Insets s=ins.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(s.left,s.top,s.right,s.bottom);return ins;});}
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true);web.getSettings().setDomStorageEnabled(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
            @Override public void onPageFinished(WebView w,String url){if(url.equals("file:///android_asset/index.html")){ready=true;refresh();route();showReplacement();}}
        });
        web.addJavascriptInterface(new Bridge(),"Device");web.loadUrl("file:///android_asset/index.html");
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
    }
    @Override public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("uri",pickedUri);b.putString("name",pickedName);b.putString("mime",pickedType);b.putString("exportToken",exportToken);b.putLong("replacementMessage",replacementMessage);b.putLong("replacementAt",replacementAt);b.putLong("showMessage",showMessage);}
    void js(String s){if(ready)web.evaluateJavascript(s,null);}
    private void showReplacement(){
        if(ready && showMessage>0){js("source("+showMessage+")");showMessage=0;}
    }
    void refresh(){js("refresh()");}
    void route(){Intent i=getIntent();if(!ready||i==null)return;
        String widgetRoute=i.getStringExtra("widgetRoute");
        if(widgetRoute!=null){
            setIntent(new Intent());
            switch(widgetRoute){
                case "chat":js("closeSheet();openTarget(0,true)");break;
                case "item":js("openTarget("+i.getLongExtra("item",0)+",false)");break;
                case "manual":js("action('manual')");break;
                case "paste":js("action('paste')");break;
                case "course":case "schedule":
                    js("closeSheet();openAgenda("+JSONObject.quote(i.getStringExtra("date")==null?"":i.getStringExtra("date"))+","+JSONObject.quote(i.getStringExtra("scheduleId")==null?"":i.getStringExtra("scheduleId"))+")");break;
                case "archive":js("closeSheet();nav('archive')");break;
                case "today":js("closeSheet();nav('today')");break;
            }
            return;
        }
        if(i.getBooleanExtra("review",false)){js("reviewPanel()");setIntent(new Intent());return;}
        long id=i.getLongExtra("item",0);
        if(id==0&&i.getData()!=null)try{id=Long.parseLong(i.getData().getLastPathSegment());}catch(Exception ignored){}
        if(id>0||i.getBooleanExtra("chat",false)){js("openTarget("+id+","+i.getBooleanExtra("chat",false)+")");setIntent(new Intent());}
    }
    @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);route();}
    @Override public void onResume(){super.onResume();
        if(!PhoneCalendar.INSTANCE.allowed(this) && app.org.options().optBoolean("modelCalendar"))setCalendarSharing(false);
        app.updates.resumed(this);app.observer=this::refresh;app.refreshAlarms();if(app.timetable!=null)app.timetable.changed();refresh();}
    @Override public void onPause(){app.updates.paused(this);app.observer=null;super.onPause();}
    void back(){if(!ready){finish();return;}web.evaluateJavascript("goBack()",v->{if(!"true".equals(v))finish();});}
    @Override public void onBackPressed(){back();}
    @Override public void onDestroy(){ready=false;archiveWorker.shutdownNow();profileWorker.shutdownNow();if(web!=null){web.removeJavascriptInterface("Device");web.destroy();}super.onDestroy();}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    final class Bridge {
        @JavascriptInterface public void searchHistory(int request,String term,long before){
            archiveWorker.execute(()->{
                JSONObject result=new JSONObject();
                try{result.put("rows",app.org.searchMessages(term,before>0?before:Long.MAX_VALUE));}
                catch(Exception failure){try{result.put("error","查询失败，请重试");}catch(JSONException ignored){}}
                String response="historyResult("+request+","+JSONObject.quote(result.toString())+")";
                runOnUiThread(()->js(response));
            });
        }
        @JavascriptInterface public void archivePage(int request,String raw){
            if(archiveJob!=null)archiveJob.cancel(false);
            archiveJob=archiveWorker.submit(()->{
                JSONObject result;
                try{result=ArchivePage.read(app.db,new JSONObject(raw));}
                catch(Exception failure){result=new JSONObject();try{result.put("error","读取归档失败，请重试");}catch(JSONException ignored){}}
                String response="archiveResult("+request+","+JSONObject.quote(result.toString())+")";
                runOnUiThread(()->js(response));
            });
        }
        @JavascriptInterface public String call(String op,String raw){
            JSONObject response=new JSONObject();
            File staged=null;
            try{
                JSONObject p=new JSONObject(raw);
                if(op.equals("settingsDocument")){
                    String name=switch(p.getString("id")){
                        case "guide" -> "settings-guide.md";
                        case "release" -> "release-notes.md";
                        default -> throw new IllegalArgumentException("未知说明");
                    };
                    try(Reader reader=new InputStreamReader(getAssets().open(name),StandardCharsets.UTF_8)){
                        StringBuilder source=new StringBuilder();
                        char[] buffer=new char[2048];int n;
                        while((n=reader.read(buffer))!=-1)source.append(buffer,0,n);
                        return response.put("value",source.toString()).toString();
                    }
                }
                if(op.equals("export")){
                    staged=File.createTempFile("archive-",".tmp",getCacheDir());
                    try(Writer out=new OutputStreamWriter(new FileOutputStream(staged),StandardCharsets.UTF_8)){out.write(p.getString("text"));}
                    p.remove("text");p.put("token",staged.getName());
                }
                if(op.equals("state")||op.equals("courseOverview")||op.equals("sessions")||op.equals("messagePage")||op.equals("messageSource")||op.equals("exportSources")||op.equals("reviewIds")){
                    response.put("value",act(op,p));
                }else{
                    FutureTask<Object> task=new FutureTask<>(()->act(op,p));
                    runOnUiThread(task);
                    try{response.put("value",task.get());}
                    catch(java.util.concurrent.ExecutionException e){throw e.getCause() instanceof Exception cause?cause:e;}
                }
                staged=null;
            }catch(Exception e){
                try{response.put("error",e.getMessage()==null?"操作未完成":e.getMessage());}catch(JSONException ignored){}
            }finally{if(staged!=null)staged.delete();}
            return response.toString();
        }
    }
    private void checkProfile(Keys.Connection config,boolean list,boolean vision,int id){
        JSONObject result=new JSONObject();
        try{
            if(list)result.put("models",Mind.listModels(config));
            else{
                Mind.probe(config,vision);
                result.put("message",vision?"模型已接受测试图片并返回回复。":"模型已回复测试消息。");
            }
        }catch(Exception e){
            String hint="连接失败，请检查网络和接口地址。";
            if(e instanceof java.net.SocketTimeoutException)hint="连接超时，请检查网络或稍后重试。";
            else if(e instanceof javax.net.ssl.SSLException)hint="HTTPS 验证失败，请检查证书和接口域名。";
            else if(e instanceof java.net.UnknownHostException)hint="无法解析服务商域名，请检查地址和网络。";
            else if(e instanceof JSONException)hint="返回格式不兼容，请核对接口地址。";
            else if(e.getMessage()!=null && (e.getMessage().startsWith("接口")||e.getMessage().startsWith("服务商")))hint=e.getMessage();
            try{result.put("error",hint);}catch(JSONException ignored){}
        }
        if(!Thread.currentThread().isInterrupted()){
            String payload=JSONObject.quote(result.toString());
            runOnUiThread(()->js("profileResult("+id+", JSON.parse("+payload+"))"));
        }
    }
    Object act(String op,JSONObject p)throws Exception{
        Organizer o=app.org;long id=p.optLong("id");
        if(app.restoring&&!java.util.Arrays.asList("state","courseOverview","reviewIds","theme","transfer").contains(op))
            throw new IllegalStateException("换机恢复尚未完成，请在设置中打开恢复数据");
        switch(op){
            case "transfer":{
                startActivity(new Intent(this,TransferActivity.class).putExtra("restore",p.optBoolean("restore")));return true;
            }
            case "reviewIds":return new JSONArray(app.db.reviewIds(false));
            case "widgetList":return widgetList();
            case "pinWidget":{
                android.appwidget.AppWidgetManager m=android.appwidget.AppWidgetManager.getInstance(this);
                if(!m.isRequestPinAppWidgetSupported())return "请长按桌面空白处，打开「小组件」，在智理中选择。";
                String name=p.getString("provider");
                for(var info:m.getInstalledProvidersForPackage(getPackageName(),android.os.Process.myUserHandle())){
                    if(info.provider.getClassName().equals(name) && m.requestPinAppWidget(info.provider,null,null))
                        return "请在桌面弹窗中确认添加。";
                }
                return "桌面未接受添加请求，可长按桌面空白处手动添加。";
            }
            case "updateState":return app.updates.snapshot();
            case "updateSources":app.updates.select(p.getString("query"),p.getString("download"));return true;
            case "checkUpdate":app.updates.check();return true;
            case "downloadUpdate":app.updates.download();return true;
            case "installUpdate":app.updates.install(this);return true;
            case "sessions":return o.sessions(p.optLong("before",Long.MAX_VALUE));
            case "deleteSession":{
                if(app.current!=null)throw new IllegalStateException("请等待本轮整理完成后删除会话");
                app.db.deleteSession(p.getLong("session"));
                return true;
            }
            case "messagePage":return o.messagePage(p.optLong("session",app.db.currentSession()),p.getLong("through"),50);
            case "messageSource":{
                String key=Long.toString(id);
                return o.rows("SELECT id,body,at,session_id,(SELECT MAX(id) FROM (SELECT id FROM msg WHERE session_id=(SELECT session_id FROM msg WHERE id=?) AND id>=? ORDER BY id LIMIT 20)) AS through FROM msg WHERE id=?",key,key,key).optJSONObject(0);
            }
            case "exportSources":{
                String category=p.optString("category");
                String query="SELECT m.id,m.body FROM msg m WHERE m.id IN (SELECT source FROM item WHERE source>0";
                return category.isEmpty()?o.rows(query+")"):o.rows(query+" AND category=?)",category);
            }
            case "state":return o.snapshot(p.optLong("session"),p.optLong("through",Long.MAX_VALUE),p.optInt("count",50),p.optLong("itemRevision",-1)).put("calendarGranted",PhoneCalendar.INSTANCE.allowed(this)).put("nativeTimetable",true).put("version",getPackageManager().getPackageInfo(getPackageName(),0).versionName)
                .put("build",getPackageManager().getPackageInfo(getPackageName(),0).versionCode).put("file",pickedName).put("reduceMotion", !android.animation.ValueAnimator.areAnimatorsEnabled()).put("systemDark",
                (getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES);
            case "courseOverview":return app.timetable.overview(p.getString("date"),p.optInt("days",1),p.optString("scheduleId"),p.optJSONObject("week"));
            case "openTimetable":app.timetable.launch(this,p);return true;
            case "send":{
                long retry=p.optLong("retry");String body=retry>0?app.db.source(retry):p.optString("body").trim();
                if(body.isEmpty()&&pickedUri.isEmpty())throw new IllegalArgumentException("请输入内容");
                if(body.isEmpty())body="整理附件："+pickedName;
                app.send(body,retry,retry==0?pickedUri:"",pickedType,pickedName,p.optBoolean("batch"));
                if(retry==0){
                    pickedUri="";pickedName="";pickedType="";
                    getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(web.getWindowToken(),0);
                }break;
            }
            case "stop":app.cancel(id);return true;
            case "edit":o.edit(p.getJSONObject("item"),p.optLong("draft"));break;
            case "accept":o.accept(p.getJSONArray("ids"),p.optString("category"));break;
            case "dismiss":o.sql().delete("draft","id=?",new String[]{""+id});break;
            case "category":o.category(p.optString("old"),p.getString("name").trim(),p.getString("color"),p.getInt("position"));break;
            case "reviewOptions":o.options(p.getJSONObject("options"));Bells.scheduleReview(this);break;
            case "toggle":o.toggle(id);break;
            case "remove":app.db.remove(id);Bells.cancel(this,id);break;
            case "options":{
                JSONObject opts=p.getJSONObject("options");boolean semester=!opts.optString("semester").equals(o.options().optString("semester"));o.options(opts);
                if(semester)for(Ledger.Item i:app.db.list("kind='course' AND done=0")){o.recurring(i,System.currentTimeMillis());app.db.save(i);Bells.sync(this,i);}break;
            }
            case "listModels":case "testProfile":case "profile":{
                boolean vision="vision".equals(p.getString("role"));
                Keys channel=vision?app.vision:app.keys;
                String base=p.getString("base").trim();
                boolean list="listModels".equals(op);
                synchronized(channel){
                    Keys.Connection config=channel.preview(base,p.optString("model"),p.optString("key"),p.optBoolean("clearKey"));
                    if(!list&&config.model().isEmpty())throw new IllegalArgumentException("请选择或填写模型 ID。");
                    if("profile".equals(op)){
                        channel.save(base,config.model(),config.token(),p.optBoolean("active"));
                        break;
                    }
                    int requestId=p.getInt("requestId");
                    if(profileJob!=null)profileJob.cancel(true);
                    profileJob=profileWorker.submit(()->checkProfile(config,list,vision,requestId));
                }
                return true;
            }
            case "calendarSharing":{
                boolean schedule=p.getBoolean("schedule"), calendar=schedule && p.getBoolean("calendar");
                boolean granted=PhoneCalendar.INSTANCE.allowed(this);
                o.options(o.options().put("modelSchedule",schedule).put("modelCalendar",calendar && granted));
                if(calendar && !granted){
                    if(getPreferences(0).getBoolean("askedCalendar",false) && !shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR)){
                        startActivityForResult(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())),CALENDAR_SETTINGS);
                    }else{
                        getPreferences(0).edit().putBoolean("askedCalendar",true).apply();
                        requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},CALENDAR_PERMISSION);
                    }
                }
                return true;
            }
            case "permission":
                if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&& !getPreferences(0).getBoolean("asked",false)){
                    getPreferences(0).edit().putBoolean("asked",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8);
                }else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));break;
            case "openDocumentLink":{
                java.net.URI url=new java.net.URI(p.getString("url"));
                if(!("https".equalsIgnoreCase(url.getScheme())||"http".equalsIgnoreCase(url.getScheme()))
                    ||url.getHost()==null||url.getRawUserInfo()!=null)throw new IllegalArgumentException("链接地址无效");
                startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url.toASCIIString())).addCategory(Intent.CATEGORY_BROWSABLE));
                break;
            }
            case "exact":if(Build.VERSION.SDK_INT>=31)startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));break;
            case "replaceFile":{
                JSONObject target=attachmentTarget(id);
                if(app.current!=null)throw new IllegalStateException("请等待当前整理完成后补选");
                if(target==null || ("ok".equals(target.optString("state")) && !target.optString("uri").isEmpty()))
                    throw new IllegalArgumentException("原消息已处理或已删除");
                Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","text/*","application/pdf"});
                replacementMessage=id;replacementAt=target.getLong("at");
                startActivityForResult(pick,REPLACE_FILE);return true;
            }
            case "file":{
                Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                if("image".equals(p.optString("kind")))pick.setType("image/*");
                else pick.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"text/*","application/pdf"});startActivityForResult(pick,PICK);break;
            }
            case "webpage":{
                Uri link=Uri.parse(p.getString("url").trim());if(!"https".equals(link.getScheme())||link.getHost()==null||link.getUserInfo()!=null)throw new IllegalArgumentException("请填写 HTTPS 网页地址");
                pickedUri=link.toString();pickedName=link.getHost();pickedType="text/html";break;
            }
            case "unfile":pickedName="";pickedUri="";pickedType="";break;
            case "sourceFile":{
                JSONArray found=o.rows("SELECT uri,mime FROM attachment WHERE message=?",""+id);if(found.length()>0){
                    JSONObject f=found.getJSONObject(0);
                    if(f.optString("uri").isEmpty())throw new IllegalArgumentException("原附件在旧设备上，请在新设备重新选择文件");
                    Uri uri=Uri.parse(f.getString("uri"));
                    Intent open=new Intent(Intent.ACTION_VIEW);if("https".equals(uri.getScheme()))open.setData(uri);else open.setDataAndType(uri,f.getString("mime")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(open);}break;
            }
            case "calendar":{
                Intent event=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE,p.getString("title")).putExtra(CalendarContract.Events.EVENT_LOCATION,p.optString("location")).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,p.getLong("at"));
                if(p.optLong("end")>0)event.putExtra(CalendarContract.EXTRA_EVENT_END_TIME,p.getLong("end"));startActivity(event);break;
            }
            case "export":{
                if(exportToken!=null)throw new IllegalStateException("请先完成当前导出");
                boolean csv=p.optString("format").equals("csv");
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(csv?"text/csv":"text/markdown").putExtra(Intent.EXTRA_TITLE,"智理归档."+(csv?"csv":"md")),EXPORT);
                exportToken=p.getString("token");return true;
            }
            case "theme":{
                boolean dark=p.optBoolean("dark");int bg=Color.parseColor(dark?"#0B0E14":"#F4F6F9");((View)web.getParent()).setBackgroundColor(bg);
                getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);return true;
            }
            default:throw new IllegalArgumentException("未知操作");
        }
        if((op.equals("edit")||op.equals("accept"))&&Build.VERSION.SDK_INT>=33&&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&
            !getPreferences(0).getBoolean("asked",false)&&app.db.hasPendingAlarm()){
            getPreferences(0).edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8);
        }
        if(op.equals("accept")||op.equals("edit")||op.equals("toggle")||op.equals("remove"))app.timetable.changed();
        BoardWidget.refresh(this);return true;
    }
    private JSONArray widgetList() throws JSONException {
        JSONArray list=new JSONArray();
        var widgets=android.appwidget.AppWidgetManager.getInstance(this)
                .getInstalledProvidersForPackage(getPackageName(),android.os.Process.myUserHandle());
        for(var info:widgets){
            CharSequence description=Build.VERSION.SDK_INT>=31?info.loadDescription(this):null;
            list.put(new JSONObject().put("provider",info.provider.getClassName()).put("name",info.loadLabel(getPackageManager()))
                    .put("description",description==null?"":description.toString()));
        }
        return list;
    }
    private void setCalendarSharing(boolean enabled){
        JSONObject options=app.org.options();
        try{app.org.options(options.put("modelCalendar",enabled && options.optBoolean("modelSchedule")));}
        catch(JSONException e){throw new IllegalStateException(e);}
    }
    private void finishCalendarPermission(){
        boolean granted=PhoneCalendar.INSTANCE.allowed(this);
        setCalendarSharing(granted);
        toast(granted?"已允许对话附上手机日历":"手机日历未开启，仍可使用智理日程和课表");
        refresh();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] result){super.onRequestPermissionsResult(request,permissions,result);
        if(request==CALENDAR_PERMISSION){finishCalendarPermission();return;}
        app.refreshAlarms();if(app.timetable!=null)app.timetable.changed();refresh();}
    private JSONObject attachmentTarget(long id)throws JSONException{
        return app.org.rows("SELECT m.at,m.body,m.state,a.uri FROM msg m JOIN attachment a ON a.message=m.id WHERE m.role='user' AND m.id=?",Long.toString(id)).optJSONObject(0);
    }
    private void replaceAttachment(long id,long at,String uri,String mime,String name)throws Exception{
        if(app.restoring || app.current!=null)throw new IllegalStateException("请在当前操作完成后重新补选");
        JSONObject target=attachmentTarget(id);
        if(target==null || target.getLong("at")!=at)throw new IllegalStateException("原消息已变更，请重新选择");
        if("ok".equals(target.getString("state"))){
            if(!target.getString("uri").isEmpty())throw new IllegalStateException("附件已补选");
            app.org.sql().execSQL("UPDATE attachment SET uri=?,mime=?,name=? WHERE message=?",new Object[]{uri,mime,name,id});
        }else app.send(target.getString("body"),id,uri,mime,name,false);
        showMessage=id;refresh();showReplacement();
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req==CALENDAR_SETTINGS){finishCalendarPermission();return;}
        if(req==EXPORT){
            String token=exportToken;exportToken=null;
            boolean save=result==RESULT_OK&&data!=null&&data.getData()!=null;
            if(token==null){if(save)toast("导出内容已失效，请重新导出");return;}
            File staged=new File(getCacheDir(),token);
            if(!save){staged.delete();return;}
            Uri dest=data.getData();
            exportWriter.execute(()->{
                String message="已导出";
                try(InputStream in=new FileInputStream(staged);OutputStream out=getContentResolver().openOutputStream(dest,"wt")){
                    if(out==null)throw new IOException("无法打开保存位置");
                    byte[] bytes=new byte[16384];int count;
                    while((count=in.read(bytes))!=-1)out.write(bytes,0,count);
                }catch(Exception e){message="文件导出失败："+e.getMessage();}
                finally{staged.delete();}
                String notice=message;runOnUiThread(()->Toast.makeText(app,notice,Toast.LENGTH_LONG).show());
            });return;
        }
        if(req!=PICK && req!=REPLACE_FILE)return;
        long target=replacementMessage,at=replacementAt;
        if(req==REPLACE_FILE){replacementMessage=0;replacementAt=0;}
        if(result!=RESULT_OK || data==null || data.getData()==null)return;
        Uri uri=data.getData();
        try{
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String type=getContentResolver().getType(uri),name="附件";
            if(type==null)type="text/plain";
            try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null && c.moveToFirst() && !c.isNull(0))name=c.getString(0);
            }
            if(req==REPLACE_FILE)replaceAttachment(target,at,uri.toString(),type,name);
            else{pickedUri=uri.toString();pickedType=type;pickedName=name;refresh();}
        }catch(Exception e){toast("文件操作失败："+e.getMessage());}
    }
}
