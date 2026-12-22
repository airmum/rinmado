package app.rinmado.palette;
import java.nio.file.*;
/** Platform-only source invariants. UI correctness is checked separately on Android. */
public final class DesignTest {
    static int count;
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);count++;}
    public static void main(String[] args)throws Exception{
        var dir=Path.of("src/app/rinmado/palette");
        var screen=Files.readString(dir.resolve("PaletteActivity.java"));
        var manifest=Files.readString(Path.of("AndroidManifest.xml"));
        for(var screenName:new String[]{"HomeActivity","PaletteActivity$SearchShortcut","PaletteWidgets$Search","RecommendedWidget","ClockWidget","NoticeListener"})
            check(manifest.contains("."+screenName+"\""),screenName);
        for(var key:new String[]{"shortcutABC","homeABC.v1","startABC","setShowSoftInputOnFocus","getComposingSpanStart","canScrollVertically(-1)","getRawX()","isInMultiWindowMode()","KeyInput.change","NoticeListener.snapshot","NoticeListener.dismiss","FLAG_SECURE","ACTION_SCREEN_OFF","setRecentsScreenshotEnabled(false)","view.isAttachedToWindow()","!SystemShade.open(this)","FLAG_GRANT_READ_URI_PERMISSION","ACTION_PACKAGE_REMOVED","KeyInput.belongsTo","query.isBlank()||busy||composing()"})
            check(screen.contains(key),key);
        for(var legacy:new String[]{"PaletteKeys","NoticeSheet","NoticeUI","Study","Example","Index"})
            check(!Files.exists(dir.resolve(legacy+".java")),legacy);
        var engine=Files.readString(dir.resolve("SearchEngine.java"));
        check(!engine.contains("PaletteActivity")&&!engine.contains("android.view."),"view independent search");
        var notice=Files.readString(dir.resolve("NoticeListener.java"));
        for(var guard:new String[]{"VISIBILITY_SECRET","isDeviceLocked","isKeyguardLocked","getCreatorUid","PreviewPolicy.mayDismiss","PreviewPolicy.safeText"})
            check(notice.contains(guard),guard);
        System.out.println(count+" launcher source contracts passed.");
    }
}
