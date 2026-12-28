package app.rinmado.palette;

import android.icu.text.Transliterator;
import java.util.List;
import java.util.Set;

class AppReadingsTest {
    private static int checks;
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args) throws InterruptedException {
        for(String[] pair:new String[][]{{"Ｃalendar","C"},{"カレンダー","か"},{"三井住友","ま"},{"ガイド","か"},{"ぱん","は"},{"電","その他"},{"123","その他"},{"やま","や"},{"ワード","わ"},{"ヴァイオリン","あ"},{"ゔぃ","あ"}})
            check(AppReadings.section(AppReadings.libraryKey(pair[0],null)).equals(pair[1]),pair[0]);
        check(AppReadings.libraryKey("三井住友",null).compareTo(AppReadings.libraryKey("やま",null))<0,"kana order");
        var engine = new Match(Transliterator.getInstance("Hiragana-Latin")::transliterate);
        var names = List.of(
            engine.indexApp("bank", "三井住友銀行", "メイン口座", "jp.co.smbc.direct", 0).withUsage(3),
            engine.indexApp("card", "三井住友カード", "", "test.card", 3),
            engine.indexApp("insurance", "検証・三井住友海上", "", "test.insurance", 1),
            engine.indexApp("abbreviated", "Vpass", "", "com.smbc_card.vpass", 0),
            engine.indexApp("short", "SMBC", "", "jp.co.smbc.direct", 0),
            engine.indexApp("other", "三菱東京", "", "test.other", 0),
            engine.indexApp("not-card", "Vpass", "", "unrelated", 0),
            engine.index("file", "三井住友銀行", "", 2, 4),
            engine.index("contact", "三井住友", "べつめい", 2, 4));
        for (String q : List.of("mi","mit","mits","mitsu","mitsui","mitui","みつい","みつi","ミツイ","ﾐﾂｲ",
                "ＭＩＴＳＵ","MITSUI","su","sumi","すみとも","SUMITOMO","sumitomo","mitsuisumitomo",
                "mituisumitomo","みついすみとも")) {
            var hits = engine.find(names,q,40);
            check(hits.containsAll(List.of("bank","card","insurance","abbreviated","short")),q+" "+hits);
            check(!hits.contains("file") && !hits.contains("contact") && !hits.contains("not-card"),q+" scope "+hits);
            check(hits.size()==Set.copyOf(hits).size(),q+" duplicates");
        }
        for (String q : List.of("smbc","ＳＭＢＣ","sm","smb")) {
            var hits = engine.find(names,q,40);
            check(hits.containsAll(List.of("bank","card","short","abbreviated")) && !hits.contains("insurance"),q+" "+hits);
        }
        check(engine.find(names,"mein",40).equals(List.of("bank")), "manual reading");
        check(engine.find(names,"べつめい",40).equals(List.of("contact")),"contact alias");
        check(engine.find(names,"三井住友",40).containsAll(List.of("bank","card","insurance","abbreviated","short","file","contact")),"literal");
        check(!engine.find(names,"m",40).contains("card"),"one-letter noise");
        check(engine.find(names,"mitsuisumitomoginkou",40).contains("bank"),"compound");
        check(!engine.find(names,"mitsui",40).contains("other"),"mitsubishi");
        check(engine.find(names,"mitubisi",40).equals(List.of("other")),"compound variants");
        var apps = List.of(engine.indexApp("ticket","乗換案内","","test.travel",0),
            engine.indexApp("stock","楽天証券","","test.stock",1),
            engine.indexApp("power","東京電力","","test.power",0),
            engine.indexApp("shop","三井ショッピング","","test.shop",0),
            engine.indexApp("real","Mitsu","","test.real",0),
            engine.indexApp("manual","テスト","mitsu","test.manual",0));
        for (String pair : List.of("norikae:ticket","annai:ticket","rakuten:stock","shouken:stock",
                "syouken:stock","toukyou:power","denryoku:power","mitsui:shop")) {
            String[] p=pair.split(":");
            check(engine.find(apps,p[0],40).equals(List.of(p[1])),pair);
        }
        check(engine.find(apps,"mitsu",40).equals(List.of("real","manual","shop")), "literal then user alias");
        check(engine.find(apps,"",40).size()==apps.size(),"no duplicates browsing");
        check(engine.find(names,"mi",2).size()==2,"cap");
        System.out.println(checks+" application reading checks passed.");
    }
}
