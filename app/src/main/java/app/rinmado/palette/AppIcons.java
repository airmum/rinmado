package app.rinmado.palette;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** View binding and cache access are main-thread only. Workers never own a screen. */
final class AppIcons {
    private record Key(ComponentName component, int density, int night, int epoch) {}
    private static final AtomicInteger epoch = new AtomicInteger();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final java.util.concurrent.Executor worker = Executors.newSingleThreadExecutor();
    private static final LruCache<Key, Drawable.ConstantState> cache = new LruCache<>(60);
    private static final HashMap<Key, ArrayList<WeakReference<ImageView>>> waiting = new HashMap<>();

    static void invalidate() {
        epoch.incrementAndGet();
        main.post(cache::evictAll);
    }

    static void bind(ImageView view, ComponentName component) {
        view.setVisibility(component == null ? View.GONE : View.VISIBLE);
        if (component == null) {
            view.setTag(null);
            view.setImageDrawable(null);
            return;
        }
        var config = view.getResources().getConfiguration();
        var key = new Key(component, config.densityDpi, config.uiMode, epoch.get());
        if(key.equals(view.getTag()) && view.getDrawable()!=null && (cache.get(key)!=null || waiting.containsKey(key)))return;
        view.setTag(key);
        var state = cache.get(key);
        if (state != null) {
            view.setImageDrawable(state.newDrawable(view.getResources()));
            return;
        }
        view.setImageResource(android.R.drawable.sym_def_app_icon);
        var pending = waiting.computeIfAbsent(key, k -> new ArrayList<>());
        pending.add(new WeakReference<>(view));
        if (pending.size() != 1) return;
        var pm = view.getContext().getApplicationContext().getPackageManager();
        worker.execute(() -> {
            if (key.epoch == epoch.get()) {
                try {
                    Drawable icon = pm.getActivityIcon(component);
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
        if (state != null) cache.put(key, state);
        for (var ref : targets) {
            var view = ref.get();
            if (view != null && key.equals(view.getTag()))
                view.setImageDrawable(state == null ? icon : state.newDrawable(view.getResources()));
        }
    }
}
