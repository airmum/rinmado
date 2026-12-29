package app.rinmado.palette;

import android.content.SharedPreferences;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class AppOrder {
    static final int NAME = 4;
    static Map<String, Double> scores(List<Habits.Use> local,
            ZonedDateTime now, Habits.Scene scene, int mode) {
        if (mode == NAME) return Map.of();
        long time = now.toInstant().toEpochMilli();
        return Habits.scores(Habits.history(local, List.of(), time), time, now.getZone(), scene,
            mode == 3 ? Habits.FREQUENT : mode,
            true, true);
    }

    static List<DeviceIndex.Entry> arrange(List<DeviceIndex.Entry> apps, Set<String> pins, Set<String> hidden,
            Map<String, Double> scores, SharedPreferences prefs, int mode) {
        boolean counts = mode != NAME && prefs.getBoolean("rememberLaunches", true);
        var usage = counts ? prefs.getAll() : Map.of();
        var order = Comparator.<DeviceIndex.Entry, Boolean>comparing(app -> !pins.contains(app.id()))
            .thenComparing(Comparator.comparingDouble((DeviceIndex.Entry app) ->
                pins.contains(app.id()) ? 0d : scores.getOrDefault(app.icon().getPackageName(), 0d)).reversed())
            .thenComparing(Comparator.comparingInt((DeviceIndex.Entry app) ->
                counts && !pins.contains(app.id()) ? (usage.get("usage:" + app.id()) instanceof Number value ? value.intValue() : 0) : 0).reversed())
            .thenComparing(app -> Match.normalized(app.title()))
            .thenComparing(DeviceIndex.Entry::id);
        return apps.stream().filter(app -> app.kind() == DeviceIndex.Kind.APP && !hidden.contains(app.id()))
            .sorted(order).collect(java.util.stream.Collectors.toList());
    }
}
