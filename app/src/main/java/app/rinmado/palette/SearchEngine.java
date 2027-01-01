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
        append(target, entries, List.of());
    }

    void append(List<Match.Indexed<Entry>> target, List<Entry> entries, List<Match.Indexed<Entry>> prior) {
        // Reuse only normalization. A new lookup URI, MIME type or usage must take effect
        // even if the display name and pronunciation have not changed.
        for (int i = 0; i < entries.size(); i++) {
            if (Thread.currentThread().isInterrupted()) return;
            var e = entries.get(i);
            int usage = prefs.getInt("usage:" + e.id(), 0);
            var old = i < prior.size() ? prior.get(i) : null;
            if (old != null && old.item().id().equals(e.id()) && old.item().title().equals(e.title())
                    && old.item().alias().equals(e.alias())) {
                target.add(old.rebind(e, usage));
            } else {
                target.add(MATCH.index(e, e.title(), e.alias(), 2, usage));
            }
        }
    }

    record Results(List<Entry> entries, HabitSettings.Selection selection, Set<String> hidden, Set<String> pins) {
        Habits.Scene scene() { return selection.scene(); }
    }

    Results find(List<Match.Indexed<Entry>> snapshot, String query, boolean library, int mode,
            List<Habits.Use> local, int historyVersion) throws InterruptedException {
        Trace.beginSection("Rinmado.find");
        try {
            var now = ZonedDateTime.now();
            long time = now.toInstant().toEpochMilli();
            var selection = HabitSettings.resolve(habits, prefs, now);
            var scene = selection.scene();
            var hidden = habits.hidden(scene.id());
            var pins = habits.pinned(scene.id());
            boolean browsing = query.isBlank();
            boolean useCounts = prefs.getBoolean("rememberLaunches", true);
            var key = new Rank(historyVersion, scene, mode, now.getZone(), time / 1000);
            if (!key.equals(last)) {
                Trace.beginSection("Rinmado.rank");
                try {
                    var next = AppOrder.scores(local, now, scene, mode);
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    scores = next;
                    last = key;
                } finally { Trace.endSection(); }
            }
            var weights = scores;
            List<Entry> found;
            if (browsing) {
                var apps = snapshot.stream().map(Match.Indexed::item).collect(java.util.stream.Collectors.toList());
                found = AppOrder.arrange(apps, library ? Set.of() : pins,
                    library ? Set.of() : hidden, weights, prefs, mode);
                if(library && mode==AppOrder.NAME){
                    found.sort(java.util.Comparator.comparing(AppCatalog::key).thenComparing(Entry::id));
                }
            } else {
                Map<String, Integer> choices = useCounts ? Habits.searchChoices(local, query, time) : Map.of();
                found = new ArrayList<>(MATCH.find(snapshot, query, 40,
                    e -> choices.getOrDefault(e.id(), 0),
                    e -> !useCounts || e.kind() != Kind.APP || e.icon() == null ? 0 : weights.getOrDefault(e.icon().getPackageName(), 0d),
                    useCounts, true));
            }
            String answer = Calculation.answer(query);
            if (answer != null) {
                // A calculation-like literal can also be the exact name or alias of an app.
                // Keep those existing matches ahead of the calculation. "=" remains an
                // explicit arithmetic request, and every other result keeps its original order.
                int at = 0;
                String literal = Match.normalized(query);
                if (!literal.startsWith("=")) {
                    for (int i = 0; i < found.size(); i++) {
                        var entry = found.get(i);
                        if (entry.kind() == Kind.APP && (literal.equals(Match.normalized(entry.title()))
                                || literal.equals(Match.normalized(entry.alias())))) at = i + 1;
                    }
                }
                found.add(at, new Entry("calc", answer, "", Kind.CALC, null, null));
            }
            return new Results(found, selection, hidden, pins);
        } finally { Trace.endSection(); }
    }
}
