package app.rasoi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.health.connect.AggregateRecordsGroupedByPeriodResponse;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.AggregateRecordsResponse;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.LocalTimeRangeFilter;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.ReadRecordsResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.*;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.units.Energy;
import android.health.connect.datatypes.units.Length;
import android.health.connect.datatypes.units.Mass;
import android.health.connect.datatypes.units.Volume;
import android.os.Build;
import android.os.OutcomeReceiver;
import app.rasoi.core.Dates;
import app.rasoi.core.Health;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Reads what Samsung Health and others have put in Health Connect. Only ever reads; uses Android's own
 * Health Connect (Android 14 and later), so there is no library to add.
 */
final class HealthReader {
    private HealthReader() { }

    /** Everything asked for. Some may never be filled; each can be refused on its own. */
    private static final String[] TYPES = {
            "STEPS", "DISTANCE", "EXERCISE", "TOTAL_CALORIES_BURNED", "ACTIVE_CALORIES_BURNED", "SPEED", "POWER",
            "VO2_MAX", "FLOORS_CLIMBED", "ELEVATION_GAINED", "HEART_RATE", "RESTING_HEART_RATE",
            "HEART_RATE_VARIABILITY", "SLEEP", "WEIGHT", "HEIGHT", "BODY_FAT", "BASAL_METABOLIC_RATE",
            "LEAN_BODY_MASS", "BONE_MASS", "BODY_WATER_MASS", "NUTRITION", "HYDRATION", "BLOOD_PRESSURE",
            "BLOOD_GLUCOSE", "OXYGEN_SATURATION", "BODY_TEMPERATURE", "RESPIRATORY_RATE"};
    /** Without this Health Connect only gives the 30 days before you first allowed it. */
    private static final String HISTORY = "android.permission.health.READ_HEALTH_DATA_HISTORY";
    private static final int DAYS = 90;

    static boolean available(Context c) {
        return Build.VERSION.SDK_INT >= 34 && c.getSystemService(Context.HEALTHCONNECT_SERVICE) != null;
    }

    private static String permission(String type) {
        return "android.permission.health.READ_" + type;
    }

    private static boolean granted(Context c, String type) {
        return c.checkSelfPermission(permission(type)) == PackageManager.PERMISSION_GRANTED;
    }

    static int allowed(Context c) {
        int n = 0;
        for (String type : TYPES) if (granted(c, type)) n++;
        return n;
    }

    static int asked() {
        return TYPES.length;
    }

    static void ask(Activity a, int code) {
        List<String> all = new ArrayList<String>();
        for (String type : TYPES) all.add(permission(type));
        all.add(HISTORY);
        a.requestPermissions(all.toArray(new String[0]), code);
    }

    /** Health Connect's own page for this app, where anything can be switched on or off. */
    static boolean manage(Activity a) {
        if (Build.VERSION.SDK_INT < 34) return false;
        try {
            a.startActivity(new Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
                    .putExtra(Intent.EXTRA_PACKAGE_NAME, a.getPackageName()));
            return true;
        } catch (android.content.ActivityNotFoundException e) {
            return false;
        }
    }

    // ---- reading; call off the main thread ----

    private static final Executor DIRECT = new Executor() {
        public void execute(Runnable r) { r.run(); }
    };

    /** Waits for one answer. Null on any failure, so one thing missing never loses the rest. */
    private static final class Wait<T> implements OutcomeReceiver<T, HealthConnectException> {
        private final CountDownLatch done = new CountDownLatch(1);
        private T value;

        public void onResult(T result) {
            value = result;
            done.countDown();
        }

        public void onError(HealthConnectException e) {
            done.countDown();
        }

        T get() {
            try {
                done.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return value;
        }
    }

    private static <T extends Record> List<T> records(HealthConnectManager m, Class<T> type, Instant from, Instant to,
            int most) {
        try {
            Wait<ReadRecordsResponse<T>> wait = new Wait<ReadRecordsResponse<T>>();
            m.readRecords(new ReadRecordsRequestUsingFilters.Builder<T>(type)
                    .setTimeRangeFilter(new TimeInstantRangeFilter.Builder().setStartTime(from).setEndTime(to).build())
                    .setAscending(false).setPageSize(most).build(), DIRECT, wait);
            ReadRecordsResponse<T> answer = wait.get();
            if (answer != null) return answer.getRecords();
        } catch (RuntimeException e) {
            // Refused or not supported on this phone.
        }
        return new ArrayList<T>();
    }

    private interface Keep<T> {
        void keep(String date, T value);
    }

    private static <T> void daily(HealthConnectManager m, AggregationType<T> type, LocalDateTime from,
            LocalDateTime to, Keep<T> keep) {
        try {
            Wait<List<AggregateRecordsGroupedByPeriodResponse<T>>> wait =
                    new Wait<List<AggregateRecordsGroupedByPeriodResponse<T>>>();
            m.aggregateGroupByPeriod(new AggregateRecordsRequest.Builder<T>(
                    new LocalTimeRangeFilter.Builder().setStartTime(from).setEndTime(to).build())
                    .addAggregationType(type).build(), Period.ofDays(1), DIRECT, wait);
            List<AggregateRecordsGroupedByPeriodResponse<T>> answer = wait.get();
            if (answer == null) return;
            for (AggregateRecordsGroupedByPeriodResponse<T> day : answer) {
                T value = day.get(type);
                if (value != null) keep.keep(day.getStartTime().toLocalDate().toString(), value);
            }
        } catch (RuntimeException e) {
            // Refused or not supported on this phone.
        }
    }

    private static <T> T during(HealthConnectManager m, AggregationType<T> type, Instant from, Instant to) {
        try {
            Wait<AggregateRecordsResponse<T>> wait = new Wait<AggregateRecordsResponse<T>>();
            m.aggregate(new AggregateRecordsRequest.Builder<T>(
                    new TimeInstantRangeFilter.Builder().setStartTime(from).setEndTime(to).build())
                    .addAggregationType(type).build(), DIRECT, wait);
            AggregateRecordsResponse<T> answer = wait.get();
            return answer == null ? null : answer.get(type);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Keep<Long> count(final Health h, final String key, final double divide) {
        return new Keep<Long>() {
            public void keep(String date, Long v) { h.day(date, key, v / divide); }
        };
    }

    private static void last(Health h, String key, double value, double other, Instant at) {
        h.latest.put(key, new Health.Reading(value, other, at.toEpochMilli()));
    }

    static Health read(Context c) {
        final Health h = new Health();
        h.readAt = System.currentTimeMillis();
        if (!available(c)) return h;
        HealthConnectManager m = (HealthConnectManager) c.getSystemService(Context.HEALTHCONNECT_SERVICE);
        Instant now = Instant.now();
        Instant year = now.minusSeconds(365L * 24 * 3600);
        LocalDateTime to = LocalDateTime.now();
        LocalDateTime from = LocalDate.now().minusDays(DAYS).atStartOfDay();

        if (granted(c, "STEPS")) daily(m, StepsRecord.STEPS_COUNT_TOTAL, from, to, count(h, "steps", 1));
        if (granted(c, "DISTANCE")) daily(m, DistanceRecord.DISTANCE_TOTAL, from, to, new Keep<Length>() {
            public void keep(String date, Length v) { h.day(date, "distance", v.getInMeters() / 1000); }
        });
        if (granted(c, "FLOORS_CLIMBED")) daily(m, FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL, from, to,
                new Keep<Double>() {
                    public void keep(String date, Double v) { h.day(date, "floors", v); }
                });
        if (granted(c, "ELEVATION_GAINED")) daily(m, ElevationGainedRecord.ELEVATION_GAINED_TOTAL, from, to,
                new Keep<Length>() {
                    public void keep(String date, Length v) { h.day(date, "climb", v.getInMeters()); }
                });
        if (granted(c, "SLEEP")) daily(m, SleepSessionRecord.SLEEP_DURATION_TOTAL, from, to,
                count(h, "sleep", 60000));
        if (granted(c, "HEART_RATE")) {
            daily(m, HeartRateRecord.BPM_AVG, from, to, count(h, "heart", 1));
            daily(m, HeartRateRecord.BPM_MIN, from, to, count(h, "heartLow", 1));
            daily(m, HeartRateRecord.BPM_MAX, from, to, count(h, "heartHigh", 1));
        }
        if (granted(c, "HYDRATION")) daily(m, HydrationRecord.VOLUME_TOTAL, from, to, new Keep<Volume>() {
            public void keep(String date, Volume v) { h.day(date, "water", v.getInLiters()); }
        });
        if (granted(c, "NUTRITION")) {
            daily(m, NutritionRecord.ENERGY_TOTAL, from, to, new Keep<Energy>() {
                public void keep(String date, Energy v) { h.day(date, "food", v.getInCalories() / 1000); }
            });
            daily(m, NutritionRecord.PROTEIN_TOTAL, from, to, new Keep<Mass>() {
                public void keep(String date, Mass v) { h.day(date, "foodProtein", v.getInGrams()); }
            });
        }

        if (granted(c, "EXERCISE")) {
            Instant since = now.minusSeconds(DAYS * 24L * 3600);
            for (ExerciseSessionRecord s : records(m, ExerciseSessionRecord.class, since, now, 300)) {
                Health.Workout w = new Health.Workout();
                Instant a = s.getStartTime(), b = s.getEndTime();
                w.start = a.toEpochMilli();
                w.minutes = (int) ((b.toEpochMilli() - w.start) / 60000);
                w.name = exerciseName(s.getExerciseType());
                Energy energy = granted(c, "TOTAL_CALORIES_BURNED")
                        ? during(m, TotalCaloriesBurnedRecord.ENERGY_TOTAL, a, b) : null;
                if (energy != null) w.kcal = energy.getInCalories() / 1000;
                Length far = granted(c, "DISTANCE") ? during(m, DistanceRecord.DISTANCE_TOTAL, a, b) : null;
                if (far != null) w.km = far.getInMeters() / 1000;
                Long steps = granted(c, "STEPS") ? during(m, StepsRecord.STEPS_COUNT_TOTAL, a, b) : null;
                if (steps != null) w.steps = steps;
                Long heart = granted(c, "HEART_RATE") ? during(m, HeartRateRecord.BPM_AVG, a, b) : null;
                if (heart != null) w.heart = heart;
                if (granted(c, "POWER")) {
                    android.health.connect.datatypes.units.Power power = during(m, PowerRecord.POWER_AVG, a, b);
                    if (power != null) w.watts = power.getInWatts();
                }
                h.workouts.add(w);
            }
        }

        if (granted(c, "WEIGHT")) for (WeightRecord r : records(m, WeightRecord.class, year, now, 1)) {
            last(h, "weight", r.getWeight().getInGrams() / 1000, 0, r.getTime());
        }
        if (granted(c, "HEIGHT")) {
            // Height is often typed once, years ago.
            for (HeightRecord r : records(m, HeightRecord.class, Instant.EPOCH, now, 1)) {
                last(h, "height", r.getHeight().getInMeters() * 100, 0, r.getTime());
            }
        }
        if (granted(c, "BODY_FAT")) for (BodyFatRecord r : records(m, BodyFatRecord.class, year, now, 1)) {
            last(h, "bodyfat", r.getPercentage().getValue(), 0, r.getTime());
        }
        if (granted(c, "BASAL_METABOLIC_RATE")) {
            for (BasalMetabolicRateRecord r : records(m, BasalMetabolicRateRecord.class, year, now, 1)) {
                // Held as power: watts to kilocalories a day.
                last(h, "bmr", r.getBasalMetabolicRate().getInWatts() * 86400 / 4184, 0, r.getTime());
            }
        }
        if (granted(c, "LEAN_BODY_MASS")) {
            for (LeanBodyMassRecord r : records(m, LeanBodyMassRecord.class, year, now, 1)) {
                last(h, "lean", r.getMass().getInGrams() / 1000, 0, r.getTime());
            }
        }
        if (granted(c, "BONE_MASS")) for (BoneMassRecord r : records(m, BoneMassRecord.class, year, now, 1)) {
            last(h, "bone", r.getMass().getInGrams() / 1000, 0, r.getTime());
        }
        if (granted(c, "BODY_WATER_MASS")) {
            for (BodyWaterMassRecord r : records(m, BodyWaterMassRecord.class, year, now, 1)) {
                last(h, "bodywater", r.getBodyWaterMass().getInGrams() / 1000, 0, r.getTime());
            }
        }
        if (granted(c, "VO2_MAX")) for (Vo2MaxRecord r : records(m, Vo2MaxRecord.class, year, now, 1)) {
            last(h, "vo2max", r.getVo2MillilitersPerMinuteKilogram(), 0, r.getTime());
        }
        if (granted(c, "RESTING_HEART_RATE")) {
            for (RestingHeartRateRecord r : records(m, RestingHeartRateRecord.class, year, now, 1)) {
                last(h, "restingHeart", r.getBeatsPerMinute(), 0, r.getTime());
            }
        }
        if (granted(c, "HEART_RATE_VARIABILITY")) {
            for (HeartRateVariabilityRmssdRecord r : records(m, HeartRateVariabilityRmssdRecord.class, year, now, 1)) {
                last(h, "hrv", r.getHeartRateVariabilityMillis(), 0, r.getTime());
            }
        }
        if (granted(c, "BLOOD_PRESSURE")) {
            for (BloodPressureRecord r : records(m, BloodPressureRecord.class, year, now, 1)) {
                last(h, "pressure", r.getSystolic().getInMillimetersOfMercury(),
                        r.getDiastolic().getInMillimetersOfMercury(), r.getTime());
            }
        }
        if (granted(c, "BLOOD_GLUCOSE")) {
            for (BloodGlucoseRecord r : records(m, BloodGlucoseRecord.class, year, now, 1)) {
                last(h, "glucose", r.getLevel().getInMillimolesPerLiter(), 0, r.getTime());
            }
        }
        if (granted(c, "OXYGEN_SATURATION")) {
            for (OxygenSaturationRecord r : records(m, OxygenSaturationRecord.class, year, now, 1)) {
                last(h, "oxygen", r.getPercentage().getValue(), 0, r.getTime());
            }
        }
        if (granted(c, "BODY_TEMPERATURE")) {
            for (BodyTemperatureRecord r : records(m, BodyTemperatureRecord.class, year, now, 1)) {
                last(h, "temperature", r.getTemperature().getInCelsius(), 0, r.getTime());
            }
        }
        if (granted(c, "RESPIRATORY_RATE")) {
            for (RespiratoryRateRecord r : records(m, RespiratoryRateRecord.class, year, now, 1)) {
                last(h, "breathing", r.getRate(), 0, r.getTime());
            }
        }
        return h;
    }

    /** "running", "strength training": the name of Android's constant for the number. */
    private static String exerciseName(int type) {
        for (Field f : ExerciseSessionType.class.getFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class
                    || !f.getName().startsWith("EXERCISE_SESSION_TYPE_")) continue;
            try {
                if (f.getInt(null) == type) {
                    return f.getName().substring("EXERCISE_SESSION_TYPE_".length()).toLowerCase(Locale.US)
                            .replace('_', ' ');
                }
            } catch (IllegalAccessException e) {
                break;
            }
        }
        return "exercise";
    }
}
