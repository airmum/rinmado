package app.rinmado.palette;

import android.content.Context;
import android.content.ComponentName;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;

final class Personalization {
    static final int AUTOMATIC = 0, PIN = 1, HIDE = 2;
    // Activities and widget receivers share a process and the same preferences.
    private static final Object HISTORY_LOCK = new Object();
    private static final java.util.concurrent.atomic.AtomicLong LEARNING_REVISION = new java.util.concurrent.atomic.AtomicLong();
    static long learningRevision() { return LEARNING_REVISION.get(); }
    // User events from all Activities enqueue in the same order on Main.
    // The writer outlives a HOME or shortcut Activity.
    private static final java.util.concurrent.ExecutorService HISTORY_WRITER = java.util.concurrent.Executors.newSingleThreadExecutor();
    // Local to the UI owner. Never share history through the process-wide app catalog.
    private String historySource;
    private List<Habits.Use> recent = List.of();
    final Context context;
    final String launcherId;
    private final SharedPreferences prefs;

    Personalization(Context context, SharedPreferences prefs) {
        this.context = context;
        launcherId = "app:" + new ComponentName(context, PaletteActivity.class).flattenToShortString();
        this.prefs = prefs;
    }

    List<Habits.Use> localHistory(long now) {
        synchronized(HISTORY_LOCK){
            return localHistoryLocked(Math.max(now,System.currentTimeMillis()));
        }
    }

    private List<Habits.Use> localHistoryLocked(long now) {
        var source = prefs.getString("habitHistory", "[]");
        if (source.equals(historySource) && (recent.isEmpty() ||
                recent.get(0).time() >= now - Habits.RETENTION && recent.get(recent.size() - 1).time() <= now))
            return recent;
        recent = List.copyOf(readHistory(now, true));
        historySource = source;
        return recent;
    }

    // Called by the catalog/widget worker, never by Main. Apply earlier launch records before ranking.
    static void awaitQueuedWrites() throws InterruptedException {
        try { HISTORY_WRITER.submit(() -> {}).get(); }
        catch (java.util.concurrent.ExecutionException failure) { throw new IllegalStateException(failure); }
    }

    List<Habits.Use> historySnapshot(long now) {
        synchronized(HISTORY_LOCK){return readHistory(now, false);}
    }

    private List<Habits.Use> readHistory(long now, boolean prune) {
        var events = new ArrayList<Habits.Use>();
        JSONArray saved = array("habitHistory");
        for (int i = 0; i < saved.length(); i++) {
            JSONArray item = saved.optJSONArray(i);
            if (item == null) continue;
            var event = new Habits.Use(item.optString(0), item.optLong(1), item.optString(2),
                item.optString(3), item.optString(4), item.optBoolean(5, false));
            if (!event.packageName().isEmpty()) events.add(event);
        }
        var retained = Habits.history(events, List.of(), now);
        if (prune && retained.size() != saved.length()) prefs.edit().putString("habitHistory", encode(retained)).apply();
        return retained;
    }

    void recordLater(String appId, String packageName, long now, String scene, String query, Runnable complete) {
        var word = Habits.recordedQuery(query);
        HISTORY_WRITER.execute(() -> {
            try {
                if (prefs.getBoolean("rememberLaunches", true)) record(appId, packageName, now, scene, word);
            } finally { complete.run(); }
        });
    }

    void forgetLater(String packageName, java.util.function.Consumer<Boolean> complete) {
        HISTORY_WRITER.execute(() -> {
            boolean removed;
            try { removed = resetPackage(packageName); }
            catch (RuntimeException failure) { removed = false; }
            complete.accept(removed);
        });
    }

    void forgetAllLater(java.util.function.Consumer<Boolean> complete) {
        HISTORY_WRITER.execute(() -> {
            boolean removed;
            try { removed = reset(); }
            catch (RuntimeException failure) { removed = false; }
            complete.accept(removed);
        });
    }

    List<Habits.Use> record(String appId, String packageName, long now, String scene, String query) {
        return record(appId, packageName, now, scene, Habits.recordedQuery(query));
    }

    private List<Habits.Use> record(String appId, String packageName, long now, String scene, Habits.SearchWord word) {
        synchronized(HISTORY_LOCK){
            long cutoff=Math.max(now,System.currentTimeMillis());
            var events = new ArrayList<>(localHistoryLocked(cutoff));
            events.add(new Habits.Use(packageName, now, scene, word.text().isEmpty() ? "" : appId, word.text(), word.prefixOnly()));
            var retained = Habits.history(events, List.of(), cutoff);
            String key = "usage:" + appId;
            recent = List.copyOf(retained);
            historySource = encode(retained);
            prefs.edit().putString("habitHistory", historySource)
                .putInt(key, Math.min(10000, prefs.getInt(key, 0) + 1)).apply();
            return retained;
        }
    }

    private static String encode(List<Habits.Use> events) {
        var history = new JSONArray();
        for (Habits.Use item : events) {
            var event = new JSONArray().put(item.packageName()).put(item.time()).put(item.scene());
            if (!item.shortQuery().isEmpty()) {
                event.put(item.appId()).put(item.shortQuery());
                if (item.prefixOnly()) event.put(true);
            }
            history.put(event);
        }
        return history.toString();
    }

    boolean reset() {
        synchronized(HISTORY_LOCK){
            historySource = null;
            recent = List.of();
            var edit = prefs.edit().remove("habitHistory");
            for (String key : prefs.getAll().keySet()) {
                if (key.startsWith("usage:")) edit.remove(key);
            }
            boolean saved = edit.commit();
            LEARNING_REVISION.incrementAndGet();
            return saved;
        }
    }

    /** Clear package-level learning, including every launcher component of the package. */
    boolean resetPackage(String packageName) {
        synchronized (HISTORY_LOCK) {
            var retained = localHistoryLocked(System.currentTimeMillis()).stream()
                    .filter(event -> !packageName.equals(event.packageName())).collect(java.util.stream.Collectors.toList());
            var edit = prefs.edit();
            for (String key : prefs.getAll().keySet()) {
                if (key.startsWith("usage:") && KeyInput.belongsTo(key.substring("usage:".length()), packageName))
                    edit.remove(key);
            }
            recent = List.copyOf(retained);
            historySource = encode(retained);
            boolean saved = edit.putString("habitHistory", historySource).commit();
            LEARNING_REVISION.incrementAndGet();
            return saved;
        }
    }

    List<Habits.Scene> scenes() {
        var scenes = new ArrayList<Habits.Scene>();
        JSONArray saved = array("scenes");
        for (int i = 0; i < saved.length(); i++) {
            var item = saved.optJSONArray(i);
            if (item == null || item.optString(0).isEmpty() || item.optString(1).isBlank()) continue;
            scenes.add(new Habits.Scene(item.optString(0), item.optString(1), item.optInt(2), item.optInt(3), item.optInt(4)));
        }
        return scenes;
    }

    void saveScene(Habits.Scene change) {
        var scenes = scenes();
        for (int i = 0; i < scenes.size(); i++) {
            if (!scenes.get(i).id().equals(change.id())) continue;
            scenes.set(i, change);
            writeScenes(scenes);
            return;
        }
        scenes.add(change);
        writeScenes(scenes);
    }

    void deleteScene(String id) {
        var scenes = scenes();
        scenes.removeIf(scene -> scene.id().equals(id));
        if (prefs.getString("activeScene", "auto").equals(id)) prefs.edit().remove("activeScene").apply();
        prefs.edit().remove("pin:" + id).remove("hide:" + id).remove("selfAuto:" + id)
            .remove("scene.bt:" + id).remove("scene.wifi:" + id).apply();
        writeScenes(scenes);
    }

    void writeScenes(List<Habits.Scene> scenes) {
        var saved = new JSONArray();
        for (Habits.Scene s : scenes) {
            saved.put(new JSONArray().put(s.id()).put(s.name()).put(s.days()).put(s.start()).put(s.end()));
        }
        prefs.edit().putString("scenes", saved.toString()).apply();
    }

    Set<String> pinned(String scene) {
        return prefs.getStringSet("pin:" + scene, Set.of());
    }

    Set<String> hidden(String scene) {
        var excluded = prefs.getStringSet("hide:" + scene, Set.of());
        // An absent rule means automatic for other apps, but excluded for this launcher.
        if (excluded.contains(launcherId) || pinned(scene).contains(launcherId)
                || prefs.getBoolean("selfAuto:" + scene, false)) return excluded;
        var withDefault = new java.util.HashSet<>(excluded);
        withDefault.add(launcherId);
        return withDefault;
    }

    int ruleMode(String scene, String entry) {
        if (pinned(scene).contains(entry)) return PIN;
        return hidden(scene).contains(entry) ? HIDE : AUTOMATIC;
    }

    void rule(String scene, String entry, int mode) {
        var pins = new java.util.HashSet<>(pinned(scene));
        var hidden = new java.util.HashSet<>(prefs.getStringSet("hide:" + scene, Set.of()));
        pins.remove(entry);
        hidden.remove(entry);
        if (mode == PIN) pins.add(entry);
        if (mode == HIDE) hidden.add(entry);
        var edit = prefs.edit().putStringSet("pin:" + scene, pins).putStringSet("hide:" + scene, hidden);
        if (entry.equals(launcherId)) edit.putBoolean("selfAuto:" + scene, mode == AUTOMATIC);
        edit.apply();
    }

    private JSONArray array(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (JSONException invalid) {
            return new JSONArray();
        }
    }
}
