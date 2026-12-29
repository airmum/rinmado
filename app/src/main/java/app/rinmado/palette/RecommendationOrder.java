package app.rinmado.palette;

import android.content.SharedPreferences;
import app.rinmado.palette.DeviceIndex.Entry;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/** Holds positions for a screen-on session. The current catalog supplies fresh Entry objects. */
final class RecommendationOrder {
    private final AtomicLong cycle = new AtomicLong();
    private record Key(long cycle, long learningRevision, Habits.Scene scene, int mode,
                       boolean remember, Set<String> pins, Set<String> hidden, Set<String> apps) {}
    private final LinkedHashMap<Key, List<String>> sessions = new LinkedHashMap<>();
    private long activeCycle = -1;

    void nextScreen() { cycle.incrementAndGet(); }
    long screenCycle() { return cycle.get(); }

    List<Entry> arrange(List<Entry> entries, Personalization habits, SharedPreferences prefs,
                        HabitSettings.Selection selection, ZonedDateTime now, List<Habits.Use> history, long learningRevision, long currentCycle, int mode) {
        var scene = selection.scene();
        var pins = Set.copyOf(habits.pinned(scene.id()));
        var hidden = Set.copyOf(habits.hidden(scene.id()));
        var apps = new LinkedHashMap<String, Entry>();
        for (var entry : entries) if (entry.kind() == DeviceIndex.Kind.APP && !hidden.contains(entry.id()))
            apps.put(entry.id(), entry);
        if (activeCycle != currentCycle) {
            sessions.clear();
            activeCycle = currentCycle;
        }
        var key = new Key(currentCycle, learningRevision, scene, mode,
                prefs.getBoolean("rememberLaunches", true), pins, hidden, Set.copyOf(apps.keySet()));
        var positions = sessions.get(key);
        if (mode != AppOrder.NAME && positions != null) {
            var stable = new ArrayList<Entry>(positions.size());
            for (var id : positions) {
                var entry = apps.get(id);
                if (entry != null) stable.add(entry);
            }
            return stable;
        }
        var scores = AppOrder.scores(history, now, scene, mode);
        var ordered = AppOrder.arrange(new ArrayList<>(apps.values()), pins, hidden, scores, prefs, mode);
        // Discard stale rule/revision results for this scene; keep other scene positions until screen off.
        sessions.keySet().removeIf(old -> old.scene().equals(scene));
        if (sessions.size() >= 8) sessions.remove(sessions.keySet().iterator().next());
        sessions.put(key, ordered.stream().map(Entry::id).collect(java.util.stream.Collectors.toList()));
        return ordered;
    }
}
