package app.shiyu.journal.audit;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.webkit.WebView;
import android.view.View;
import android.view.ViewGroup;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import app.shiyu.journal.TimetableAudit;

/** Exercise the release build on a dedicated emulator. */
public class TimetableRunner extends Instrumentation {
    private boolean checkReminder;
    private boolean performance;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        checkReminder = args != null && "true".equals(args.getString("reminder"));
        performance = args != null && "true".equals(args.getString("performance"));
        start();
    }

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
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            app.shiyu.journal.ArrangementAudit.run();
            Intent intent = getTargetContext().getPackageManager()
                .getLaunchIntentForPackage(getTargetContext().getPackageName());
            Activity home = startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if (performance) {
                AtomicReference<WebView> target = new AtomicReference<>();
                runOnMainSync(() -> target.set(findWeb(home.getWindow().getDecorView())));
                WebView web = target.get();
                ready(web, "typeof S!=='undefined'&&!!S.version");
                js(web, asset("performance.js"));
                ready(web, "window.performanceProbe !== undefined");
                String data = js(web, "return JSON.stringify(window.performanceProbe)");
                result.putString("measurements", data);
                if (!new JSONObject(data).optBoolean("ok")) throw new IOException(data);
            } else {
                result.putString("timetable", TimetableAudit.run(getTargetContext(), getContext(), checkReminder));
            }
            finish(Activity.RESULT_OK, result);
        } catch (Throwable e) {
            result.putString("failure", android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
