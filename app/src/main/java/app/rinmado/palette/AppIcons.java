package app.rinmado.palette;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** View binding and cache access are main-thread only. Workers never own a screen. */
final class AppIcons {
    private record Key(ComponentName component, int density, int night, int epoch, int size, IconSpec style) {}
    private record Binding(Key key, boolean loaded) {}
    private static final AtomicInteger epoch = new AtomicInteger();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final java.util.concurrent.Executor worker = Executors.newSingleThreadExecutor();
    // A 192x192 ARGB icon costs about 144 KiB. Preserve the existing maximum
    // of 60 entries while accounting for actual allocations of larger bitmap layers.
    static final int CACHE_BYTES = 8 * 1024 * 1024;
    private static final int MIN_ENTRY_BYTES = CACHE_BYTES / 60;
    private record CachedIcon(Drawable.ConstantState state, int bytes) {}
    private static final LruCache<Key, CachedIcon> cache = new LruCache<>(CACHE_BYTES) {
        @Override protected int sizeOf(Key key, CachedIcon icon) { return icon.bytes; }
    };

    static int cacheCost(Drawable icon) {
        Set<Drawable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Bitmap> bitmaps = Collections.newSetFromMap(new IdentityHashMap<>());
        long bytes = bitmapBytes(icon, seen, bitmaps);
        // Non-bitmap constant states have opaque sizes. The floor bounds their count.
        return (int) Math.min(Integer.MAX_VALUE, Math.max(MIN_ENTRY_BYTES, bytes));
    }

    private static long bitmapBytes(Drawable icon, Set<Drawable> seen, Set<Bitmap> bitmaps) {
        if (icon == null || !seen.add(icon)) return 0;
        if (icon instanceof BitmapDrawable bitmapDrawable) {
            var bitmap = bitmapDrawable.getBitmap();
            return bitmap == null || bitmap.isRecycled() || !bitmaps.add(bitmap) ? 0 : bitmap.getAllocationByteCount();
        }
        if (icon instanceof AdaptiveIconDrawable adaptive) {
            return bitmapBytes(adaptive.getBackground(), seen, bitmaps)
                    + bitmapBytes(adaptive.getForeground(), seen, bitmaps)
                    + bitmapBytes(adaptive.getMonochrome(), seen, bitmaps);
        }
        if (icon instanceof LayerDrawable layers) {
            long bytes = 0;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) bytes += bitmapBytes(layers.getDrawable(i), seen, bitmaps);
            return bytes;
        }
        if (icon instanceof DrawableWrapper wrapper) return bitmapBytes(wrapper.getDrawable(), seen, bitmaps);
        return 0;
    }
    private static final HashMap<Key, ArrayList<WeakReference<ImageView>>> waiting = new HashMap<>();

    static void invalidate() {
        epoch.incrementAndGet();
        main.post(() -> {
            cache.evictAll();
            IconStyle.Companion.getGeneration().setIntValue(epoch.get());
        });
    }

    static void bind(ImageView view, ComponentName component) {
        bind(view, component, null, 0);
    }

    static void bind(ImageView view, ComponentName component, IconSpec style, int pixels) {
        view.setVisibility(component == null ? View.GONE : View.VISIBLE);
        if (component == null) {
            view.setTag(null);
            view.setImageDrawable(null);
            return;
        }
        var config = view.getResources().getConfiguration();
        int size = style == null ? 0 : Math.min(512, Math.max(1, pixels));
        var key = new Key(component, config.densityDpi, config.uiMode, epoch.get(), size, style);
        if (view.getTag() instanceof Binding bound && key.equals(bound.key) && view.getDrawable() != null
                && (bound.loaded || waiting.containsKey(key))) return;
        view.setTag(new Binding(key, false));
        var cached = cache.get(key);
        if (cached != null) {
            view.setImageDrawable(cached.state.newDrawable(view.getResources()));
            view.setTag(new Binding(key, true));
            return;
        }
        view.setImageResource(android.R.drawable.sym_def_app_icon);
        var pending = waiting.computeIfAbsent(key, k -> new ArrayList<>());
        pending.add(new WeakReference<>(view));
        if (pending.size() != 1) return;
        var app = view.getContext().getApplicationContext();
        worker.execute(() -> {
            if (key.epoch == epoch.get()) {
                try {
                    Drawable source = style == null ? app.getPackageManager().getActivityIcon(component)
                            : style.source(app, component, size);
                    Drawable icon = style == null ? source
                            : new BitmapDrawable(app.getResources(), style.render(source, size));
                    main.post(() -> finish(key, icon));
                    return;
                } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
                    // Package disappeared or cannot supply an icon. Keep the fallback.
                }
            }
            main.post(() -> finish(key, null));
        });
    }

    private static void finish(Key key, Drawable icon) {
        var targets = waiting.remove(key);
        if (icon == null || key.epoch != epoch.get()) return;
        var state = icon.getConstantState();
        if (state != null) {
            int bytes = cacheCost(icon);
            // An unusually large image is still rendered on screen but is not kept in the cache.
            if (bytes <= CACHE_BYTES) cache.put(key, new CachedIcon(state, bytes));
        }
        if (targets == null) return;
        for (var ref : targets) {
            var view = ref.get();
            if (view != null && view.getTag() instanceof Binding bound && key.equals(bound.key)) {
                view.setImageDrawable(state == null ? icon : state.newDrawable(view.getResources()));
                view.setTag(new Binding(key, true));
            }
        }
    }
}
