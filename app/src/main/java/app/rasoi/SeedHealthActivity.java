package app.rasoi;

import android.app.Activity;
import android.content.Context;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.InsertRecordsResponse;
import android.health.connect.datatypes.*;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.units.*;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.util.Log;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Screenshot run only, never released: writes made-up readings into the emulator's Health Connect. */
public final class SeedHealthActivity extends Activity {
    private static Metadata md() {
        return new Metadata.Builder().build();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        List<Record> all = new ArrayList<Record>();
        Instant now = Instant.now().minusSeconds(60);
        Instant today = now.truncatedTo(ChronoUnit.DAYS);
        for (int d = 1; d <= 10; d++) {
            Instant day = today.minus(d, ChronoUnit.DAYS);
            all.add(new StepsRecord.Builder(md(), day.plusSeconds(3 * 3600), day.plusSeconds(10 * 3600), 7000 + d * 100).build());
            all.add(new SleepSessionRecord.Builder(md(), day.minusSeconds(2 * 3600), day.plusSeconds(5 * 3600)).build());
            all.add(new HeartRateRecord.Builder(md(), day.plusSeconds(4 * 3600), day.plusSeconds(4 * 3600 + 60),
                    Collections.singletonList(new HeartRateRecord.HeartRateSample(68 + d, day.plusSeconds(4 * 3600)))).build());
            all.add(new NutritionRecord.Builder(md(), day.plusSeconds(6 * 3600), day.plusSeconds(6 * 3600 + 600))
                    .setEnergy(Energy.fromCalories(650000)).setProtein(Mass.fromGrams(28)).build());
            if (d % 2 == 0) {
                Instant a = day.plusSeconds(12 * 3600), b = a.plusSeconds(45 * 60);
                all.add(new ExerciseSessionRecord.Builder(md(), a, b,
                        ExerciseSessionType.EXERCISE_SESSION_TYPE_WEIGHTLIFTING).build());
                all.add(new TotalCaloriesBurnedRecord.Builder(md(), a, b, Energy.fromCalories(280000)).build());
            }
        }
        all.add(new WeightRecord.Builder(md(), now, Mass.fromGrams(72400)).build());
        all.add(new HeightRecord.Builder(md(), now, Length.fromMeters(1.74)).build());
        all.add(new BodyFatRecord.Builder(md(), now, Percentage.fromValue(21.5)).build());
        all.add(new BasalMetabolicRateRecord.Builder(md(), now, Power.fromWatts(1650 * 4184.0 / 86400)).build());
        all.add(new BloodPressureRecord.Builder(md(), now,
                BloodPressureRecord.BloodPressureMeasurementLocation.BLOOD_PRESSURE_MEASUREMENT_LOCATION_LEFT_WRIST,
                Pressure.fromMillimetersOfMercury(118), Pressure.fromMillimetersOfMercury(76),
                BloodPressureRecord.BodyPosition.BODY_POSITION_SITTING_DOWN).build());
        HealthConnectManager m = (HealthConnectManager) getSystemService(Context.HEALTHCONNECT_SERVICE);
        m.insertRecords(all, getMainExecutor(), new OutcomeReceiver<InsertRecordsResponse, HealthConnectException>() {
            public void onResult(InsertRecordsResponse r) {
                Log.i("RasoiSeed", "inserted " + r.getRecords().size());
                finish();
            }

            public void onError(HealthConnectException e) {
                Log.e("RasoiSeed", "failed", e);
                finish();
            }
        });
    }
}
