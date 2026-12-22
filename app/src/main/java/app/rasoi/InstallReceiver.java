package app.rasoi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** The installer reports here: either "ask the person" or what went wrong. */
public class InstallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm == null) return;
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(confirm);
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                Toast.makeText(context, "Update cancelled", Toast.LENGTH_SHORT).show();
                return;
            }
            String why = status == PackageInstaller.STATUS_FAILURE_BLOCKED
                    ? "Blocked. Turn off Samsung Auto Blocker, then try again."
                    : String.valueOf(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            if (Updater.current != null) Updater.current.failed(why);
            else Toast.makeText(context, why, Toast.LENGTH_LONG).show();
        }
    }
}
