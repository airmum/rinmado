package app.rinmado.palette;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.os.Trace;
import java.util.ArrayList;
import java.util.List;
import app.rinmado.palette.DeviceIndex.Entry;
import app.rinmado.palette.DeviceIndex.Kind;

/** Process-local. Never cache permission-gated sources, usage counts or Activity references. */
final class AppCatalog {
    record Snapshot(List<Entry> apps, List<Match.Indexed<Entry>> keys) {}
    private static Snapshot cached;
    private static volatile java.util.Map<String,String> nameKeys=java.util.Map.of();
    static String key(Entry e){String v=nameKeys.get(e.id());return v!=null?v:AppReadings.libraryKey(e.title(),null);}
    private static ReadingDictionary dictionary;
    private static boolean attempted;

    // Stored uncompressed by AAPT so the OS can fault in just the required pages.
    private static ReadingDictionary dictionary(Context context) {
        if (attempted) return dictionary;
        attempted = true;
        try (var file = context.getAssets().openFd("readings.rmd");
             var input = new java.io.FileInputStream(file.getFileDescriptor())) {
            var mapped = input.getChannel().map(java.nio.channels.FileChannel.MapMode.READ_ONLY,
                file.getStartOffset(), file.getLength());
            dictionary = new ReadingDictionary(mapped);
        } catch (java.io.IOException | RuntimeException unavailable) {
            android.util.Log.w("Rinmado", "Reading dictionary unavailable. Using built-in readings.");
        }
        return dictionary;
    }
    private static int sequence;
    private static long expires;
    private static String locale;
    private static final java.util.concurrent.atomic.AtomicInteger changes = new java.util.concurrent.atomic.AtomicInteger();
    private static int built;

    // Can run on the main thread, even while a worker is enumerating.
    static void invalidate() {
        changes.incrementAndGet();
        AppIcons.invalidate();
    }

    static synchronized Snapshot read(Context context, SharedPreferences prefs) {
        var app = context.getApplicationContext();
        String language = app.getResources().getConfiguration().getLocales().toLanguageTags();
        int generation = changes.get();
        var pm = app.getPackageManager();
        long now = SystemClock.elapsedRealtime();
        var delta = pm.getChangedPackages(sequence);
        if (delta != null) sequence = delta.getSequenceNumber();
        if (cached != null && delta == null && built == generation && now < expires && language.equals(locale)
                && cached.apps.stream().allMatch(e -> e.kind() != Kind.APP ||
                    e.alias().equals(prefs.getString("alias:" + e.id(), "")))) {
            Trace.beginSection("Rinmado.catalog.hit");
            Trace.endSection();
            return cached;
        }
        Trace.beginSection("Rinmado.catalog.build");
        try {
            var apps = List.copyOf(new DeviceIndex(app, prefs).enumerate());
            var keys = new ArrayList<Match.Indexed<Entry>>(apps.size());
            var table=new java.util.HashMap<String,String>();
            for (var e : apps) {
                if(e.kind()==Kind.APP)table.put(e.id(),AppReadings.libraryKey(e.title(),dictionary(app)));
                keys.add(e.kind() == Kind.APP
                    ? SearchEngine.MATCH.indexApp(e, e.title(), e.alias(), e.icon().getPackageName(), 0, dictionary(app))
                    : SearchEngine.MATCH.index(e, e.title(), e.alias(), 1, 0));
            }
            if (cached != null) AppIcons.invalidate();
            nameKeys=java.util.Map.copyOf(table);
            cached = new Snapshot(apps, List.copyOf(keys));
            expires = now + 300_000;
            built = generation;
            locale = language;
            return cached;
        } finally { Trace.endSection(); }
    }
}
