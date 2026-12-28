package app.rinmado.palette;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/**
 * 旧 test.sh の各手順を JUnit に載せ替えたラッパー。既存テストクラスの main() をそのまま呼ぶ。
 * android.icu.text.Transliterator を使うため Robolectric 上で動かす（旧方式は layoutlib）。
 * 作業ディレクトリは Gradle の規約どおりモジュール直下（app/）。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HostTests {
    private static final Path DATA = Path.of("src/test/data");

    @Test public void recommendedLabelsDoNotPaintPlates() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        var icon = new android.content.ComponentName(context, PaletteActivity.class);
        var entry = new DeviceIndex.Entry("test", "地図", "", DeviceIndex.Kind.APP, null, icon);
        var card = new RecommendedWidget.AppCard(entry,
                android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888));
        var fit = new WidgetLayout(1, 1, 72, 40, true);
        for (boolean empty : new boolean[]{false, true}) {
            for (boolean background : new boolean[]{false, true}) {
                var remote = RecommendedWidget.render(context, empty ? java.util.List.of() : java.util.List.of(card),
                        fit, background);
                var parcel = android.os.Parcel.obtain();
                try {
                    remote.writeToParcel(parcel, 0);
                    parcel.setDataPosition(0);
                    remote = android.widget.RemoteViews.CREATOR.createFromParcel(parcel);
                } finally {
                    parcel.recycle();
                }
                var root = remote.apply(context, new android.widget.FrameLayout(context));
                assertEquals(background, root.getBackground() != null);
                android.widget.TextView label = root.findViewById(empty ? R.id.recommended_empty : R.id.recommended_app_label);
                assertEquals(null, label.getBackground());
                var text = label.getText();
                var spans = text instanceof android.text.Spanned styled
                        ? styled.getSpans(0, text.length(), android.text.style.TextAppearanceSpan.class)
                        : new android.text.style.TextAppearanceSpan[0];
                assertEquals(background ? 0 : 1, spans.length);
                if (!background) {
                    assertEquals(android.graphics.Color.WHITE, spans[0].getTextColor().getDefaultColor());
                    assertEquals(true, spans[0].getShadowRadius() > 0);
                }
            }
        }
    }

    @Test public void search() throws Exception { SearchTest.main(new String[0]); }
    @Test public void appReadings() throws Exception { AppReadingsTest.main(new String[0]); }
    @Test public void dictionary() throws Exception { DictionaryTest.main(new String[0]); }
    @Test public void interaction() throws Exception { InteractionTest.main(new String[0]); }
    @Test public void widgetAllowsOnlyThePublicLauncherInOurOwnPackage() {
        var context = org.robolectric.RuntimeEnvironment.getApplication();
        assertEquals(true, RecommendedWidget.launchable(context, new android.content.ComponentName(context, PaletteActivity.class)));
        assertEquals(false, RecommendedWidget.launchable(context, new android.content.ComponentName(context, RecommendedWidget.Launch.class)));
        assertEquals(false, RecommendedWidget.launchable(context, new android.content.ComponentName(context, HomeActivity.class)));
        assertEquals(false, RecommendedWidget.launchable(context, null));
    }

    @Test public void keyInput() { KeyInputTest.main(new String[0]); }
    @Test public void home() { HomeTest.main(new String[0]); }
    @Test public void design() throws Exception { DesignTest.main(new String[0]); }

    /** 90 クエリの上位 5 件が 0.6.2 のスナップショットと一致する。 */
    @Test public void rankingSnapshot() throws Exception {
        String expected = new String(Files.readAllBytes(DATA.resolve("top5-062.txt")), StandardCharsets.UTF_8);
        String actual = capture(() -> RankingSnapshot.main(new String[0]));
        assertEquals(normalize(expected), normalize(actual));
    }

    /** 辞書あり。旧 test.sh と同じく "si" のクエリだけ 仕事 (6) が加わる。 */
    @Test public void rankingSnapshotWithReadings() throws Exception {
        String expected = new String(Files.readAllBytes(DATA.resolve("top5-062.txt")), StandardCharsets.UTF_8)
            .replaceAll("(?m) si \\[11, 9, 15\\]$", " si [11, 9, 6, 15]");
        String actual = capture(() -> RankingSnapshot.main(new String[]{"readings"}));
        assertEquals(normalize(expected), normalize(actual));
    }

    private interface Body { void run() throws Exception; }

    private static String capture(Body body) throws Exception {
        PrintStream original = System.out;
        var buffer = new ByteArrayOutputStream();
        try (var out = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            System.setOut(out);
            body.run();
        } finally {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private static String normalize(String text) {
        return text.replace("\r\n", "\n").strip();
    }
}
