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
    private String exportBody="", pickedUri="",pickedName="",pickedType="";
    private boolean ready;
    private static final int PICK=4,EXPORT=5;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);app=(Shiyu)getApplication();
        if(saved!=null){pickedUri=saved.getString("uri","");pickedName=saved.getString("name","");pickedType=saved.getString("mime","");exportBody=saved.getString("export","");}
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
            @Override public void onPageFinished(WebView w,String url){if(url.equals("file:///android_asset/index.html")){ready=true;refresh();route();}}
        });
        web.addJavascriptInterface(new Bridge(),"Device");web.loadUrl("file:///android_asset/index.html");
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
    }
    @Override public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("uri",pickedUri);b.putString("name",pickedName);b.putString("mime",pickedType);}
    void js(String s){if(ready)web.evaluateJavascript(s,null);}
    void refresh(){js("refresh()");}
    void route(){Intent i=getIntent();if(!ready||i==null)return;
        if(i.getBooleanExtra("review",false)){js("reviewPanel()");setIntent(new Intent());return;}
        long id=i.getLongExtra("item",0);
        if(id==0&&i.getData()!=null)try{id=Long.parseLong(i.getData().getLastPathSegment());}catch(Exception ignored){}
        if(id>0||i.getBooleanExtra("chat",false)){js("openTarget("+id+","+i.getBooleanExtra("chat",false)+")");setIntent(new Intent());}
    }
    @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);route();}
    @Override public void onResume(){super.onResume();app.observer=this::refresh;app.refreshAlarms();if(app.timetable!=null)app.timetable.changed();refresh();}
    @Override public void onPause(){app.observer=null;super.onPause();}
    void back(){if(!ready){finish();return;}web.evaluateJavascript("goBack()",v->{if(!"true".equals(v))finish();});}
    @Override public void onBackPressed(){back();}
    @Override public void onDestroy(){if(web!=null){web.removeJavascriptInterface("Device");web.destroy();}super.onDestroy();}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    final class Bridge {
        @JavascriptInterface public String call(String op,String raw){
            FutureTask<String> task=new FutureTask<>(()->{
                JSONObject response=new JSONObject();try{response.put("value",act(op,new JSONObject(raw)));}
                catch(Exception e){response.put("error",e.getMessage()==null?"操作未完成":e.getMessage());}return response.toString();});
            runOnUiThread(task);try{return task.get();}catch(Exception e){return "{\"error\":\"页面已关闭\"}";}
        }
    }
    Object act(String op,JSONObject p)throws Exception{
        Organizer o=app.org;long id=p.optLong("id");
        switch(op){
            case "state":return o.snapshot().put("nativeTimetable",true).put("version",getPackageManager().getPackageInfo(getPackageName(),0).versionName)
                .put("build",getPackageManager().getPackageInfo(getPackageName(),0).versionCode).put("file",pickedName).put("reduceMotion", !android.animation.ValueAnimator.areAnimatorsEnabled()).put("systemDark",
                (getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES);
            case "courseOverview":return app.timetable.overview(p.getString("date"),p.optInt("days",1));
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
            case "testProfile":{
                Keys k=p.optString("role").equals("vision")?app.vision:app.keys;
                String base=p.getString("base").trim(),model=p.getString("model").trim(),key=p.optString("key").trim();
                if(model.isEmpty())throw new IllegalArgumentException("请填写模型名称");
                if(key.isEmpty()&&!p.optBoolean("clearKey")&&Keys.endpoint(base).toExternalForm().equals(Keys.endpoint(k.base()).toExternalForm()))key=k.token();
                Keys.Connection test=new Keys.Connection(Keys.endpoint(base),model,key);
                app.worker.execute(()->{try{
                    JSONObject request=new JSONObject().put("model",model).put("messages",new JSONArray().put(Mind.msg("user","仅回复 OK。"))).put("stream",false);
                    if(Mind.complete(test,request).isEmpty())throw new IOException("接口未返回文本");
                    app.main.post(()->toast("连接成功，模型已回复测试消息"));
                }catch(Exception e){app.main.post(()->toast("连接测试失败："+e.getMessage()));}});return true;
            }
            case "profile":{
                Keys k=p.optString("role").equals("vision")?app.vision:app.keys;
                String base=p.getString("base").trim(),key=p.optString("key").trim();
                if(key.isEmpty()&&!p.optBoolean("clearKey")&&Keys.endpoint(base).toExternalForm().equals(Keys.endpoint(k.base()).toExternalForm()))key=k.token();
                k.save(base,p.getString("model").trim(),key,p.optBoolean("active"));break;
            }
            case "permission":
                if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&& !getPreferences(0).getBoolean("asked",false)){
                    getPreferences(0).edit().putBoolean("asked",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8);
                }else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));break;
            case "exact":if(Build.VERSION.SDK_INT>=31)startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));break;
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
                    JSONObject f=found.getJSONObject(0);Uri uri=Uri.parse(f.getString("uri"));
                    Intent open=new Intent(Intent.ACTION_VIEW);if("https".equals(uri.getScheme()))open.setData(uri);else open.setDataAndType(uri,f.getString("mime")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(open);}break;
            }
            case "calendar":{
                Intent event=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE,p.getString("title")).putExtra(CalendarContract.Events.EVENT_LOCATION,p.optString("location")).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,p.getLong("at"));
                if(p.optLong("end")>0)event.putExtra(CalendarContract.EXTRA_EVENT_END_TIME,p.getLong("end"));startActivity(event);break;
            }
            case "export":{
                boolean csv=p.optString("format").equals("csv");exportBody=p.getString("text");
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(csv?"text/csv":"text/markdown").putExtra(Intent.EXTRA_TITLE,"智理归档."+(csv?"csv":"md")),EXPORT);break;
            }
            case "theme":{
                boolean dark=p.optBoolean("dark");int bg=Color.parseColor(dark?"#0D1117":"#F7F8FA");((View)web.getParent()).setBackgroundColor(bg);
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
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] result){super.onRequestPermissionsResult(request,permissions,result);app.refreshAlarms();if(app.timetable!=null)app.timetable.changed();refresh();}
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        try{
            if(req==PICK){getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                pickedUri=uri.toString();pickedType=getContentResolver().getType(uri);if(pickedType==null)pickedType="text/plain";pickedName="附件";
                try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())pickedName=c.getString(0);}refresh();
            }else if(req==EXPORT){if(exportBody.isEmpty())throw new IOException("请重新选择导出");
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){out.write(exportBody.getBytes(StandardCharsets.UTF_8));}exportBody="";toast("已导出");}
        }catch(Exception e){toast("文件操作失败："+e.getMessage());}
    }
}
