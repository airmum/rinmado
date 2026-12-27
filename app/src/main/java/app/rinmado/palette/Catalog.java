package app.rinmado.palette;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import app.rinmado.palette.DeviceIndex.Entry;
import java.util.ArrayList;
import java.util.List;

// Owned by a single worker. No view or activity state crosses the ranking boundary.
public final class Catalog {
    final Context app;
    final SharedPreferences prefs;
    final Personalization habits;
    private final SearchEngine engine;
    private List<Match.Indexed<Entry>> base = List.of();
    private List<Match.Indexed<Entry>> search = List.of();
    private List<Habits.Use> history = List.of();
    private int version;
    private boolean needsSources;
    private boolean incomplete;

    Catalog(Context context, SharedPreferences preferences) {
        app = context.getApplicationContext();
        prefs = preferences;
        habits = new Personalization(app, prefs);
        engine = new SearchEngine(prefs, habits);
    }

    public record Data(List<Entry> all, List<Entry> quick, Entry event, String scene, boolean unavailable) {}

    void invalidate() {
        base = search = List.of();
        needsSources = false;
        incomplete = false;
    }

    Data load() throws InterruptedException {
        return load(false);
    }

    Data load(boolean clockTick) throws InterruptedException {
        invalidate();
        var core = engine.apps(AppCatalog.read(app, prefs));
        history = prefs.getBoolean("rememberLaunches", true)
                ? habits.historySnapshot(System.currentTimeMillis()) : List.of();
        version++;
        var quick = engine.find(core, "", false, prefs.getInt("habitMode", Habits.CONTEXT), history, version);
        var all = engine.find(core, "", true, AppOrder.NAME, history, version);
        var events = new ArrayList<Entry>();
        if (prefs.getBoolean("events", false)) {
            if (DeviceIndex.granted(app, Manifest.permission.READ_CALENDAR)) {
                incomplete = !readSource(events, new DeviceIndex(app, prefs)::events);
            } else incomplete = true;
        }
        engine.append(core, events);
        base = core;
        // Keep initial/resume preloading. Idle ticks should not walk contacts and folders every minute.
        needsSources = true;
        if (!clockTick) prepareSearch();
        return new Data(all.entries(), quick.entries(), events.isEmpty() ? null : events.get(0),
                quick.scene().id(), incomplete);
    }

    interface Source { void read(List<Entry> entries); }

    static boolean readSource(List<Entry> target, Source source) throws InterruptedException {
        var batch = new ArrayList<Entry>();
        try {
            source.read(batch);
        } catch (RuntimeException unavailable) {
            return false;
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        target.addAll(batch);
        return true;
    }

    private void prepareSearch() throws InterruptedException {
        var provider = new DeviceIndex(app, prefs);
        var extras = new ArrayList<Entry>();
        boolean missing = false;
        if (prefs.getBoolean("contacts", false)) {
            missing = !DeviceIndex.granted(app, Manifest.permission.READ_CONTACTS)
                    || !readSource(extras, provider::contacts);
        }
        String folder = prefs.getString("folder", null);
        if (folder != null) missing |= !readSource(extras, rows -> provider.files(rows, Uri.parse(folder)));
        var combined = new ArrayList<>(base);
        engine.append(combined, extras);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        search = combined;
        incomplete |= missing;
        needsSources = false;
    }

    boolean incomplete() { return incomplete; }

    List<Entry> find(String text) throws InterruptedException {
        if (needsSources) prepareSearch();
        return engine.find(search, text, false, prefs.getInt("habitMode", Habits.CONTEXT), history, version).entries();
    }
}
