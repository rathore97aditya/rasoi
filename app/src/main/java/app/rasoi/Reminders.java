package app.rasoi;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.widget.TimePicker;
import app.rasoi.core.Dates;
import app.rasoi.core.Soak;
import java.util.Calendar;
import java.util.List;

/**
 * The evening reminder to soak something. One alarm a day at the chosen time; what to say is
 * worked out when it goes off, so it follows the plan as it is then.
 */
final class Reminders {
    static final String ACTION = "app.rasoi.SOAK";
    private static final String PERMISSION = "android.permission.POST_NOTIFICATIONS";
    static final int ASK = 41;
    private static final int NOTE = 7;

    private Reminders() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("rasoi", Context.MODE_PRIVATE);
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean("soakOn", true);
    }

    /** Minutes after midnight; 9 pm until changed. */
    static int at(Context c) {
        return prefs(c).getInt("soakAt", 21 * 60);
    }

    static String time(Context c) {
        int at = at(c);
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, at / 60);
        t.set(Calendar.MINUTE, at % 60);
        return android.text.format.DateFormat.getTimeFormat(c).format(t.getTime());
    }

    private static PendingIntent alarm(Context c, String night) {
        Intent i = new Intent(c, SoakReceiver.class).setAction(ACTION);
        if (night != null) i.putExtra("night", night);
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Sets the next evening's alarm, or takes it away when reminders are off. Safe to call often. */
    static void schedule(Context c) {
        AlarmManager alarms = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (!on(c)) {
            alarms.cancel(alarm(c, null));
            return;
        }
        Calendar next = Calendar.getInstance();
        int at = at(c);
        next.set(Calendar.HOUR_OF_DAY, at / 60);
        next.set(Calendar.MINUTE, at % 60);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DAY_OF_MONTH, 1);
        String night = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(next.getTime());
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), alarm(c, night));
        } catch (SecurityException e) {
            // Exact alarms refused: Android may then deliver it a while after the time.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), alarm(c, night));
        }
    }

    static void show(Context c, List<Soak.Need> needs) {
        PendingIntent open = PendingIntent.getActivity(c, 1,
                new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Newer.notify(c, NOTE, Soak.title(needs), Soak.detail(needs), open);
    }

    private static boolean granted(Context c) {
        return Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean working(Context c) {
        return granted(c) && Newer.canNotify(c);
    }

    /** Once, when the plan first holds something to soak: say why before Android asks. */
    static void offer(final MainActivity app) {
        if (app.tour != null || !on(app) || granted(app) || prefs(app).getBoolean("soakAsked", false)) return;
        String night = Soak.nextNight(app.store, Dates.today());
        if (night == null) return;
        prefs(app).edit().putBoolean("soakAsked", true).apply();
        List<Soak.Need> needs = Soak.on(app.store, night);
        new AlertDialog.Builder(app).setTitle("Soak reminders")
                .setMessage("Rasoi can remind you at " + time(app) + " the evening before, for example to "
                        + Soak.title(needs).toLowerCase(java.util.Locale.US) + ". Android will ask you to allow "
                        + "notifications.")
                .setPositiveButton("Continue", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { ask(app); }
                })
                .setNegativeButton("Not now", null).show();
    }

    private static void ask(Activity app) {
        if (Build.VERSION.SDK_INT >= 33 && !granted(app)) app.requestPermissions(new String[] {PERMISSION}, ASK);
    }

    /** After a no, Android will not ask again, so the switch is on the app's own settings page. */
    private static void allow(MainActivity app) {
        if (!granted(app) && !prefs(app).getBoolean("soakDenied", false)) {
            ask(app);
            return;
        }
        app.startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS",
                Uri.parse("package:" + app.getPackageName())));
        app.toast("Turn on Notifications for Rasoi");
    }

    static String status(Context c) {
        if (!on(c)) return "Off";
        if (!working(c)) return "Notifications are off for Rasoi. Tap to allow";
        return "At " + time(c) + " the evening before";
    }

    static void settings(final MainActivity app) {
        if (on(app) && !working(app)) {
            allow(app);
            return;
        }
        String[] items = on(app) ? new String[] {"Change the time", "Send a test reminder", "Turn reminders off"}
                : new String[] {"Turn reminders on"};
        new AlertDialog.Builder(app).setTitle("Soak reminders").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                if (!on(app)) {
                    prefs(app).edit().putBoolean("soakOn", true).apply();
                    schedule(app);
                    if (!working(app)) allow(app);
                    app.redraw();
                } else if (which == 0) {
                    new TimePickerDialog(app, new TimePickerDialog.OnTimeSetListener() {
                        public void onTimeSet(TimePicker view, int hour, int minute) {
                            prefs(app).edit().putInt("soakAt", hour * 60 + minute).apply();
                            schedule(app);
                            app.redraw();
                        }
                    }, at(app) / 60, at(app) % 60, android.text.format.DateFormat.is24HourFormat(app)).show();
                } else if (which == 1) {
                    test(app);
                } else {
                    prefs(app).edit().putBoolean("soakOn", false).apply();
                    schedule(app);
                    app.redraw();
                }
            }
        }).show();
    }

    /** What the next real reminder will look like, sent now. */
    private static void test(MainActivity app) {
        String night = Soak.nextNight(app.store, Dates.today());
        if (night == null) {
            PendingIntent open = PendingIntent.getActivity(app, 1, new Intent(app, MainActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Newer.notify(app, NOTE, "Test: soak reminder", "Nothing in your plan needs soaking. "
                    + "Plan rajma or chole to get a real one.", open);
        } else {
            show(app, Soak.on(app.store, night));
        }
    }
}
