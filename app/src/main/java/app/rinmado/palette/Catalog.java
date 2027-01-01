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
    private final RecommendationOrder recommended = new RecommendationOrder();
    void nextScreen() { recommended.nextScreen(); }
    private List<Match.Indexed<Entry>> base = List.of();
    private List<Match.Indexed<Entry>> search = List.of();
    private List<Habits.Use> history = List.of();
    private int version;
    private List<Match.Indexed<Entry>> previous = List.of();
    private record Access(boolean contacts, boolean granted, String folder, boolean treeGrant,
                          boolean settings, boolean dormant, boolean dormantAvailable,
                          boolean shortcuts, boolean shortcutsAvailable) {}
    private Access indexed;
    private volatile boolean needsSources;
    boolean preparingSources() { return needsSources; }

    private Access access() {
        boolean contacts = prefs.getBoolean("contacts", false);
        String folder = prefs.getString("folder", null);
        boolean grant = false;
        if (folder != null) {
            try {
                for (var permission : app.getContentResolver().getPersistedUriPermissions()) {
                    if (permission.isReadPermission() && folder.equals(permission.getUri().toString())) {
                        grant = true;
                        break;
                    }
                }
            } catch (SecurityException denied) { grant = false; }
        }
        boolean dormant = prefs.getBoolean(SearchExpansion.DORMANT, false);
        boolean shortcuts = prefs.getBoolean(SearchExpansion.SHORTCUTS, false);
        return new Access(contacts, contacts && DeviceIndex.granted(app, Manifest.permission.READ_CONTACTS), folder, grant,
                prefs.getBoolean(SearchExpansion.SETTINGS, false), dormant, dormant && SearchExpansion.unlocked(app),
                shortcuts, shortcuts && SearchExpansion.shortcutAccess(app));
    }
    private boolean calendar;
    boolean canReadEvents() {
        return prefs.getBoolean("events", false) && DeviceIndex.granted(app, Manifest.permission.READ_CALENDAR);
    }
    private boolean incomplete;
    private boolean baseIncomplete;

    boolean allowed(DeviceIndex.Kind kind) {
        return switch (kind) {
            case SETTING -> prefs.getBoolean(SearchExpansion.SETTINGS, false);
            case DORMANT_APP -> prefs.getBoolean(SearchExpansion.DORMANT, false) && SearchExpansion.unlocked(app);
            case SHORTCUT -> prefs.getBoolean(SearchExpansion.SHORTCUTS, false) && SearchExpansion.shortcutAccess(app);
            default -> true;
        };
    }

    Catalog(Context context, SharedPreferences preferences) {
        app = context.getApplicationContext();
        prefs = preferences;
        habits = new Personalization(app, prefs);
        engine = new SearchEngine(prefs, habits);
    }

    public record Data(List<Entry> all, List<Entry> quick, Entry event, String scene, boolean unavailable, String sceneReason) {
        public Data(List<Entry> all, List<Entry> quick, Entry event, String scene, boolean unavailable) {
            this(all, quick, event, scene, unavailable, "通常");
        }
    }

    void invalidate() {
        base = search = previous = List.of();
        indexed = null;
        needsSources = false;
        incomplete = false;
        baseIncomplete = false;
    }

    Data load() throws InterruptedException {
        return load(false);
    }

    Data load(boolean clockTick) throws InterruptedException {
        return load(clockTick, null);
    }

    Data load(boolean clockTick, java.util.function.Consumer<Data> coreReady) throws InterruptedException {
        // The previous provider keys are never used for ranking until the rows have been read again.
        base = search = List.of();
        incomplete = false;
        var core = engine.apps(AppCatalog.read(app, prefs));
        long screenCycle = recommended.screenCycle();
        Personalization.awaitQueuedWrites();
        long learningRevision = Personalization.learningRevision();
        history = prefs.getBoolean("rememberLaunches", true)
                ? habits.historySnapshot(System.currentTimeMillis()) : List.of();
        version++;
        var now = java.time.ZonedDateTime.now();
        var selection = HabitSettings.resolve(habits, prefs, now);
        var apps = core.stream().map(Match.Indexed::item).collect(java.util.stream.Collectors.toList());
        var quick = recommended.arrange(apps, habits, prefs, selection, now, history, learningRevision, screenCycle,
                prefs.getInt("habitMode", Habits.CONTEXT));
        var all = engine.find(core, "", true, AppOrder.NAME, history, version);
        var events = new ArrayList<Entry>();
        calendar = canReadEvents();
        if (prefs.getBoolean("events", false)) {
            if (calendar) {
                incomplete = !readSource(events, new DeviceIndex(app, prefs)::events);
            } else incomplete = true;
        }
        baseIncomplete = incomplete;
        engine.append(core, events);
        base = core;
        // Keep initial/resume preloading. Idle ticks should not walk contacts and folders every minute.
        needsSources = true;
        if (!clockTick && coreReady != null && (prefs.getBoolean("contacts", false) || prefs.contains("folder")
                || prefs.getBoolean(SearchExpansion.SETTINGS, false) || prefs.getBoolean(SearchExpansion.DORMANT, false)
                || prefs.getBoolean(SearchExpansion.SHORTCUTS, false))) {
            // The home catalog is complete independently of the optional search sources.
            coreReady.accept(new Data(all.entries(), quick, events.isEmpty() || !canReadEvents() ? null : events.get(0),
                    selection.scene().id(), incomplete, selection.reason()));
        }
        if (!clockTick) prepareSearch();
        return new Data(all.entries(), quick, events.isEmpty() || !canReadEvents() ? null : events.get(0),
                selection.scene().id(), incomplete, selection.reason());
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
        var current = access();
        if (current.contacts()) {
            missing = !current.granted()
                    || !readSource(extras, provider::contacts);
        }
        String folder = current.folder();
        if (folder != null) missing |= !current.treeGrant() || !readSource(extras, rows -> provider.files(rows, Uri.parse(folder)));
        if (current.settings()) missing |= !readSource(extras, rows -> SearchExpansion.settings(app, rows));
        var indexedApps = current.dormantAvailable() || current.shortcutsAvailable()
                ? base.stream().map(Match.Indexed::item).collect(java.util.stream.Collectors.toList()) : List.<Entry>of();
        if (current.dormant()) missing |= !current.dormantAvailable()
                || !readSource(extras, rows -> SearchExpansion.dormantApps(app, prefs, indexedApps, rows));
        if (current.shortcuts()) missing |= !current.shortcutsAvailable()
                || !readSource(extras, rows -> SearchExpansion.shortcuts(app, indexedApps, rows));
        var combined = new ArrayList<>(base);
        engine.append(combined, extras, previous);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (!current.equals(access())) {
            previous = List.of();
            search = base;
            incomplete = true;
            needsSources = true;
            return;
        }
        indexed = current;
        previous = new ArrayList<>(combined.subList(base.size(), combined.size()));
        search = combined;
        incomplete = baseIncomplete || missing;
        needsSources = false;
    }

    boolean incomplete() { return incomplete; }

    List<Entry> find(String text) throws InterruptedException {
        if (calendar && !canReadEvents()) load(true);
        if (indexed != null && !indexed.equals(access())) needsSources = true;
        if (needsSources) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            prepareSearch();
        }
        var hits = engine.find(search, text, false, prefs.getInt("habitMode", Habits.CONTEXT), history, version).entries();
        if (calendar && !canReadEvents()) {
            incomplete = true;
            hits = hits.stream().filter(e -> e.kind() != DeviceIndex.Kind.EVENT).collect(java.util.stream.Collectors.toList());
        }
        if (indexed != null && (indexed.settings() || indexed.dormant() || indexed.shortcuts())) {
            var denied = hits.stream().map(Entry::kind).distinct().filter(kind -> !allowed(kind))
                    .collect(java.util.stream.Collectors.toList());
            if (!denied.isEmpty()) {
                incomplete = true;
                return hits.stream().filter(e -> !denied.contains(e.kind())).collect(java.util.stream.Collectors.toList());
            }
        }
        return hits;
    }
}
