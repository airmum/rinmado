package app.rinmado.palette;

import android.content.SharedPreferences;
import android.icu.text.Transliterator;
import android.os.Trace;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import app.rinmado.palette.DeviceIndex.Entry;
import app.rinmado.palette.DeviceIndex.Kind;

/** No view dependencies. find() runs on one search executor per surface. */
final class SearchEngine {
    private static final ThreadLocal<Transliterator> ROMANIZER =
        ThreadLocal.withInitial(() -> Transliterator.getInstance("Hiragana-Latin"));
    static final Match MATCH = new Match(text -> ROMANIZER.get().transliterate(text));
    private final SharedPreferences prefs;
    private final Personalization habits;
    private record Rank(int version, Habits.Scene scene, int mode, java.time.ZoneId zone, long second) {}
    private Rank last;
    private Map<String, Double> scores;

    SearchEngine(SharedPreferences prefs, Personalization habits) {
        this.prefs = prefs;
        this.habits = habits;
    }

    ArrayList<Match.Indexed<Entry>> apps(AppCatalog.Snapshot snapshot) {
        var items = new ArrayList<Match.Indexed<Entry>>(snapshot.keys().size());
        for (var key : snapshot.keys())
            items.add(key.withUsage(prefs.getInt("usage:" + key.item().id(), 0)));
        return items;
    }

    void append(List<Match.Indexed<Entry>> target, List<Entry> entries) {
        for (var e : entries) {
            if (Thread.currentThread().isInterrupted()) return;
            target.add(MATCH.index(e, e.title(), e.alias(), 2, prefs.getInt("usage:" + e.id(), 0)));
        }
    }

    record Results(List<Entry> entries, Habits.Scene scene, Set<String> hidden, Set<String> pins) {}

    Results find(List<Match.Indexed<Entry>> snapshot, String query, boolean library, int mode,
            List<Habits.Use> local, List<Habits.Use> device, int historyVersion) throws InterruptedException {
        Trace.beginSection("Rinmado.find");
        try {
            var now = ZonedDateTime.now();
            long time = now.toInstant().toEpochMilli();
            var scene = HabitSettings.activeScene(habits, prefs, now);
            var hidden = habits.hidden(scene.id());
            var pins = habits.pinned(scene.id());
            boolean browsing = query.isBlank();
            boolean ranked = browsing || prefs.getBoolean("habitTies", true);
            boolean useCounts = ranked && mode != AppOrder.NAME && prefs.getBoolean("rememberLaunches", true);
            var key = new Rank(historyVersion, scene, mode, now.getZone(), time / 1000);
            if (ranked && !key.equals(last)) {
                Trace.beginSection("Rinmado.rank");
                try {
                    var next = AppOrder.scores(prefs, habits, local, device, now, scene, mode);
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    scores = next;
                    last = key;
                } finally { Trace.endSection(); }
            }
            var weights = ranked ? scores : Map.<String, Double>of();
            List<Entry> found;
            if (browsing) {
                var apps = snapshot.stream().map(Match.Indexed::item).collect(java.util.stream.Collectors.toList());
                found = AppOrder.arrange(apps, library ? Set.of() : pins,
                    library ? Set.of() : hidden, weights, prefs, mode);
                if(library && mode==AppOrder.NAME){
                    found.sort(java.util.Comparator.comparing(AppCatalog::key).thenComparing(Entry::id));
                }
            } else {
                var choices = ranked ? Habits.searchChoices(local, query, time) : Map.<String, Integer>of();
                found = new ArrayList<>(MATCH.find(snapshot, query, 40,
                    e -> choices.getOrDefault(e.id(), 0),
                    e -> e.icon() == null ? 0 : weights.getOrDefault(e.icon().getPackageName(), 0d), useCounts));
            }
            String answer = Calculation.answer(query);
            if (answer != null) found.add(0, new Entry("calc", answer, "", Kind.CALC, null, null));
            return new Results(found, scene, hidden, pins);
        } finally { Trace.endSection(); }
    }
}
