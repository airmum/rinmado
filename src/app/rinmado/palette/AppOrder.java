package app.rinmado.palette;

import android.content.SharedPreferences;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class AppOrder {
    static final int DURATION = 3, NAME = 4;
    static final String[] LABELS = {"時間・場面に合わせる", "最近使った順", "よく開く順", "長く使った順", "名前順"};

    static boolean durationAvailable(SharedPreferences prefs, Personalization habits) {
        return prefs.getBoolean("deviceHabits", false) && habits.deviceAccess();
    }

    static Map<String, Double> scores(SharedPreferences prefs, Personalization habits, List<Habits.Use> local,
            List<Habits.Use> device, ZonedDateTime now, Habits.Scene scene, int mode) {
        if (mode == NAME) return Map.of();
        long time = now.toInstant().toEpochMilli();
        if (mode == DURATION && durationAvailable(prefs, habits)) {
            var durations = habits.foregroundTimes(now);
            if (!durations.isEmpty()) return durations;
        }
        return Habits.scores(Habits.history(local, device, time), time, now.getZone(), scene,
            mode == DURATION ? Habits.FREQUENT : mode,
            prefs.getBoolean("habitTime", true), prefs.getBoolean("habitSequence", true));
    }

    static List<DeviceIndex.Entry> arrange(List<DeviceIndex.Entry> apps, Set<String> pins, Set<String> hidden,
            Map<String, Double> scores, SharedPreferences prefs, int mode) {
        boolean counts = mode != NAME && prefs.getBoolean("rememberLaunches", true);
        var order = Comparator.<DeviceIndex.Entry, Boolean>comparing(app -> !pins.contains(app.id()))
            .thenComparing(Comparator.comparingDouble((DeviceIndex.Entry app) ->
                pins.contains(app.id()) ? 0d : scores.getOrDefault(app.icon().getPackageName(), 0d)).reversed())
            .thenComparing(Comparator.comparingInt((DeviceIndex.Entry app) ->
                counts && !pins.contains(app.id()) ? prefs.getInt("usage:" + app.id(), 0) : 0).reversed())
            .thenComparing(app -> Match.normalized(app.title()))
            .thenComparing(DeviceIndex.Entry::id);
        return apps.stream().filter(app -> app.kind() == DeviceIndex.Kind.APP && !hidden.contains(app.id()))
            .sorted(order).collect(java.util.stream.Collectors.toList());
    }
}
