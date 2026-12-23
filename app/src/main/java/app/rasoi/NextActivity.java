package app.rasoi;

import android.app.Activity;
import android.os.Bundle;

/**
 * What the notification's Next button opens. It draws nothing: Android only lets an activity, not a
 * background receiver, open another app from a notification.
 */
public class NextActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ShopWalk.press(this, getIntent().getAction(), getIntent().getIntExtra("at", -1));
        finish();
    }
}
