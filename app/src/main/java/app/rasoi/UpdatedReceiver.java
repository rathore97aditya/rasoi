package app.rasoi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Android closes the app while updating it; this says it is safe to open again. */
public class UpdatedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        // Updating forgets the alarm.
        Reminders.schedule(context);
        Toast.makeText(context, "Rasoi is updated. Open it again.", Toast.LENGTH_LONG).show();
    }
}
