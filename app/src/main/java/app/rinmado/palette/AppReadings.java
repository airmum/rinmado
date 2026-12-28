package app.rinmado.palette;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Conservative readings for common launcher-label components. No device data or network access. */
final class AppReadings {
    private static final Map<String,String> WORDS = new HashMap<>();
    private static int maxLength;
    static {
        // Independent word boundaries allow both "mitsu..." and "sumi..." within 三井住友.
        String terms = """
            三井:みつい 住友:すみとも 三菱:みつびし 三越:みつこし 伊勢丹:いせたん 高島屋:たかしまや
            楽天:らくてん 野村:のむら 大和証券:だいわしょうけん 東証:とうしょう
            銀行:ぎんこう 信託:しんたく 信用:しんよう 金庫:きんこ 証券:しょうけん 投資:とうし
            株式:かぶしき 株価:かぶか 株:かぶ 為替:かわせ 市場:いちば 海上:かいじょう
            損保:そんぽ 損害:そんがい 保険:ほけん 生命:せいめい 共済:きょうさい
            口座:こうざ 残高:ざんだか 通帳:つうちょう 明細:めいさい 認証:にんしょう 確認:かくにん
            家計簿:かけいぼ 家計:かけい 決済:けっさい 支払:しはら 払込:はらいこみ 振込:ふりこみ
            送金:そうきん 請求:せいきゅう 取引:とりひき 貯金:ちょきん 申告:しんこく
            交通:こうつう 鉄道:てつどう 電鉄:でんてつ 地下鉄:ちかてつ 電車:でんしゃ
            乗換:のりかえ 乗り換え:のりかえ 案内:あんない 時刻表:じこくひょう 運行:うんこう
            駅:えき 路線:ろせん 経路:けいろ 道路:どうろ 高速:こうそく 駐車場:ちゅうしゃじょう
            新幹線:しんかんせん 東海道:とうかいどう 航空:こうくう 空港:くうこう 旅行:りょこう 予約:よやく
            東急:とうきゅう 小田急:おだきゅう 京王:けいおう 東武:とうぶ 西武:せいぶ 京急:けいきゅう
            京成:けいせい 阪急:はんきゅう 阪神:はんしん 近鉄:きんてつ 京阪:けいはん
            日本:にほん 全国:ぜんこく 東日本:ひがしにほん 西日本:にしにほん 北海道:ほっかいどう
            東京:とうきょう 大阪:おおさか 京都:きょうと 横浜:よこはま 名古屋:なごや 千葉:ちば
            神奈川:かながわ 札幌:さっぽろ 福岡:ふくおか 広島:ひろしま 埼玉:さいたま 神戸:こうべ
            関東:かんとう 関西:かんさい 九州:きゅうしゅう 東北:とうほく 中部:ちゅうぶ
            電力:でんりょく 電気:でんき 水道:すいどう 郵便:ゆうびん 郵便局:ゆうびんきょく
            宅配:たくはい 配達:はいたつ 荷物:にもつ 追跡:ついせき 佐川:さがわ 急便:きゅうびん
            運輸:うんゆ 天気:てんき 予報:よほう 気象:きしょう 地震:じしん 防災:ぼうさい
            雨雲:あまぐも 雨:あめ 災害:さいがい 速報:そくほう 安全:あんぜん
            写真:しゃしん 動画:どうが 画像:がぞう 時計:とけい 電卓:でんたく 計算機:けいさんき
            地図:ちず 新聞:しんぶん 読売:よみうり 朝日:あさひ 日経:にっけい 経済:けいざい
            音楽:おんがく 読書:どくしょ 書籍:しょせき 電子:でんし 図書館:としょかん 漫画:まんが
            放送:ほうそう 番組:ばんぐみ 映画:えいが 共有:きょうゆう 通話:つうわ 電話:でんわ
            連絡先:れんらくさき 通知:つうち 予定:よてい 手帳:てちょう 日記:にっき 手書き:てがき
            設定:せってい 検索:けんさく 翻訳:ほんやく 辞書:じしょ 辞典:じてん 録音:ろくおん
            録画:ろくが 管理:かんり 保存:ほぞん 画面:がめん 端末:たんまつ 仕事:しごと
            会議:かいぎ 勤怠:きんたい 家族:かぞく 位置:いち 健康:けんこう 病院:びょういん
            診察:しんさつ 薬局:やっきょく 薬:くすり 歩数:ほすう 体重:たいじゅう 睡眠:すいみん
            無印良品:むじるしりょうひん 良品:りょうひん 食事:しょくじ 料理:りょうり 出前:でまえ
            買い物:かいもの 買物:かいもの 注文:ちゅうもん 会員:かいいん 公式:こうしき 店舗:てんぽ
            """;
        for (String pair : terms.split("\\s+")) {
            if (pair.isEmpty()) continue;
            int i = pair.indexOf(':');
            WORDS.put(pair.substring(0, i), pair.substring(i+1));
            maxLength = Math.max(maxLength, i);
        }
    }

    static List<String> forms(String title, String packageName) {
        return forms(title, packageName, null);
    }

    static List<String> forms(String title, String packageName, ReadingDictionary dictionary) {
        var result = new LinkedHashSet<String>();
        String expanded = switch (packageName) {
            case "jp.co.smbc.direct" -> "三井住友銀行";
            case "com.smbc_card.vpass" -> "三井住友カード";
            default -> "";
        };
        if (!expanded.isEmpty() && !title.contains(expanded)) {
            result.add(expanded);
            addReadings(expanded, result);
        }
        if (!expanded.isEmpty() || title.contains("三井住友銀行") || title.contains("三井住友カード"))
            result.add("smbc");
        addReadings(title, result);
        if (dictionary != null) {
            String normalized = Match.normalized(title);
            dictionary.append(normalized, result);
            // Brand abbreviations and a synonym cannot be inferred from pronunciation.
            if (normalized.contains("日本経済新聞")) result.add("にっけい");
            if (normalized.contains("三菱ufj銀行")) result.add("mufg");
            if (normalized.contains("百貨店")) result.add("でぱーと");
        }
        return List.copyOf(result);
    }

    // Sort and jump use exactly the same normalized reading. Never use search synonyms here.
    static String libraryKey(String label,ReadingDictionary dictionary){
        String name=Match.normalized(label);
        String reading=addReadings(name,new LinkedHashSet<>());
        if(dictionary!=null && reading.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN))
            reading=dictionary.append(reading,new LinkedHashSet<>());
        reading=Match.normalized(reading);
        if(reading.isEmpty())return "￿";
        char first=reading.charAt(0);
        if (first == 'ゔ') first = 'う';
        if(first>='a' && first<='z')return Character.toUpperCase(first)+reading;
        if(first>='ぁ' && first<='ゖ'){
            String heads="ぁかさたなはまゃらゎ", names="あかさたなはまやらわ";
            for(int i=heads.length()-1;i>=0;i--)if(first>=heads.charAt(i))return names.charAt(i)+reading;
        }
        return "￿"+name;
    }
    static String section(String key){
        return key.startsWith("￿")?"その他":key.substring(0,1);
    }
    private static String addReadings(String name, LinkedHashSet<String> result) {
        // Keep unknown characters in place. Never guess a reading or join across an unknown word.
        StringBuilder full = new StringBuilder();
        for (int pos = 0; pos < name.length();) {
            int c = name.codePointAt(pos);
            String kana = null;
            int end = pos + Character.charCount(c);
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                for (int j = Math.min(pos + maxLength, name.length()); j > pos; j--) {
                    kana = WORDS.get(name.substring(pos, j));
                    if (kana != null) { end = j; break; }
                }
            }
            if (kana != null) {
                result.add(kana);
                full.append(kana);
            } else full.appendCodePoint(c);
            pos = end;
        }
        if (!name.contentEquals(full)) result.add(full.toString());
        return full.toString();
    }
}
