package app.rasoi.core;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Dates are "yyyy-MM-dd" strings; weeks start on Monday. */
public final class Dates {
    private Dates() { }

    private static SimpleDateFormat iso() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    }

    public static String today() {
        return iso().format(new Date());
    }

    /** The day a moment falls on, on this phone's clock. */
    public static String of(long millis) {
        return iso().format(new Date(millis));
    }

    private static Calendar calendar(String date) {
        try {
            Calendar c = Calendar.getInstance();
            c.setTime(iso().parse(date));
            // Noon, so a daylight-saving jump can never move us to another day.
            c.set(Calendar.HOUR_OF_DAY, 12);
            return c;
        } catch (ParseException e) {
            throw new IllegalArgumentException("Bad date: " + date, e);
        }
    }

    public static String plusDays(String date, int days) {
        Calendar c = calendar(date);
        c.add(Calendar.DAY_OF_MONTH, days);
        return iso().format(c.getTime());
    }

    public static String weekStart(String date) {
        int dow = calendar(date).get(Calendar.DAY_OF_WEEK); // Sunday = 1
        return plusDays(date, -((dow + 5) % 7));
    }

    public static String label(String date, String pattern) {
        return new SimpleDateFormat(pattern, Locale.ENGLISH).format(calendar(date).getTime());
    }
}
