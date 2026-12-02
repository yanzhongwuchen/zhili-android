package app.shiyu.journal.audit;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import app.shiyu.journal.TimetableAudit;

/** Exercise the release build on a dedicated emulator. */
public class TimetableRunner extends Instrumentation {
    private boolean checkReminder;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        checkReminder = args != null && "true".equals(args.getString("reminder"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Intent intent = getTargetContext().getPackageManager()
                .getLaunchIntentForPackage(getTargetContext().getPackageName());
            startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            result.putString("timetable", TimetableAudit.run(getTargetContext(), getContext(), checkReminder));
            finish(Activity.RESULT_OK, result);
        } catch (Throwable e) {
            result.putString("failure", android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
