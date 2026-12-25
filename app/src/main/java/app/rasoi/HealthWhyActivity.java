package app.rasoi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;

/** What Health Connect opens when you ask why Rasoi wants to read something. */
public final class HealthWhyActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        new AlertDialog.Builder(this).setTitle("Why Rasoi reads your health data")
                .setMessage("To work out your calorie and protein targets, and to show you what is shared.\n\n"
                        + "Rasoi only reads. What it reads stays on this phone: it is not synced to your Sheet, "
                        + "not backed up, and not sent anywhere. You can forget it under Your targets.")
                .setPositiveButton("OK", null)
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    public void onDismiss(DialogInterface d) { finish(); }
                })
                .show();
    }
}
