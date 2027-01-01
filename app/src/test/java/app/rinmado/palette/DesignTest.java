package app.rinmado.palette;
import java.nio.file.*;
/** Platform-only source invariants. UI correctness is checked separately on Android. */
public final class DesignTest {
    private static String readUtf8(Path path) throws java.io.IOException {
        return new String(Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8);
    }
    static int count;
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);count++;}
    public static void main(String[] args)throws Exception{
        var dir=Path.of("src/main/java/app/rinmado/palette");
        var screen=readUtf8(dir.resolve("PaletteActivity.kt")) + readUtf8(dir.resolve("HomeViewModel.kt"))
            + readUtf8(dir.resolve("NoticeViewModel.kt")) + readUtf8(dir.resolve("SettingsSuggestions.kt"))
            + readUtf8(dir.resolve("SettingsSearchSources.kt"));
        var manifest=readUtf8(Path.of("src/main/AndroidManifest.xml"));
        for(var screenName:new String[]{"HomeActivity","PaletteActivity$SearchShortcut","PaletteWidgets$Search","RecommendedWidget","NoticeListener"})
            check(manifest.contains("."+screenName+"\""),screenName);
        for (var removed : new String[]{"INTERNET","PACKAGE_USAGE_STATS","ClockWidget","PaletteWidgets$Favorites"})
            check(!manifest.contains(removed),removed);
        for(var key:new String[]{"shortcutABC","setContent","ComponentActivity","composition != null",
            "KeyInput.change","NoticeListener.snapshot","NoticeListener.dismiss","FLAG_SECURE","ACTION_SCREEN_OFF",
            "setRecentsScreenshotEnabled(false)","!SystemShade.open(this)","FLAG_GRANT_READ_URI_PERMISSION",
            "ACTION_PACKAGE_REMOVED","KeyInput.belongsTo","filterTouchesWhenObscured","WINDOW_IS_OBSCURED"})
            check(screen.contains(key),key);
        var policy=readUtf8(dir.resolve("PreviewPolicy.java"));
        check(!policy.contains("Pattern") && !policy.contains("safeText"),"no automatic masking");
        for(var legacy:new String[]{"PaletteActivity","Sky","MusicStrip","ClockWidget","PaletteKeys","NoticeSheet","NoticeUI","Study","Example","Index"})
            check(!Files.exists(dir.resolve(legacy+".java")),legacy);
        var engine=readUtf8(dir.resolve("SearchEngine.java"));
        check(!engine.contains("PaletteActivity")&&!engine.contains("android.view."),"view independent search");
        var notice=readUtf8(dir.resolve("NoticeListener.java"));
        for(var guard:new String[]{"VISIBILITY_SECRET","isDeviceLocked","isKeyguardLocked","getCreatorUid","PreviewPolicy.mayDismiss","level==2","getActiveNotifications"})
            check(notice.contains(guard),guard);
        System.out.println(count+" launcher source contracts passed.");
    }
}
