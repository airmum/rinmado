package app.rinmado.palette;
import java.util.List;
public final class NoticeBodyReviewTest {
    record Example(String name, String title, String body) {}
    // Synthetic examples transcribed from the dev8 code review.
    private static final List<Example> REVIEW = List.of(
        new Example("spaced-authentication-code", "受信", "認証コードは 1 2 3 4 5 6 です"),
        new Example("auth-title-numeric", "認証コード", "12 34 56"),
        new Example("auth-title-ascii", "認証コード", "AB 12 CD"),
        new Example("auth-title-mixed", "認証コード", "ab12cdです"),
        new Example("hyphenated-verification", "受信", "確認コード AB-12-CD"),
        new Example("hyphenated-authentication", "受信", "認証コード ab-12-cd"),
        new Example("japanese-unqualified-code", "受信", "コード 123456 を入力"),
        new Example("english-unqualified-code", "Inbox", "Your code is 123456"),
        new Example("security-code", "受信", "セキュリティコード 123"),
        new Example("invoice-amount", "受信", "請求金額は12,345円"),
        new Example("transfer-amount", "受信", "振込額 12,345円"),
        new Example("deposit-amount", "受信", "入金 12,345円"),
        new Example("debit-amount", "受信", "引き落とし金額 12,345円"),
        new Example("account-number", "受信", "口座番号：普通 1234567"),
        new Example("national-id", "受信", "マイナンバー 1234 5678 9012"),
        new Example("phone-number", "受信", "電話番号 090-1234-5678"),
        new Example("password", "受信", "パスワードは abc123 です"),
        new Example("reset-url-path", "Inbox", "https://example.org/reset/abc123def"),
        new Example("balance-japanese-unit", "受信", "残高は1万2345円")
    );
    private static final List<Example> VARIANTS = List.of(
        new Example("split-deposit", "入金", "12,345円"),
        new Example("split-invoice", "請求金額", "12,345円"),
        new Example("reset-url-japanese-punctuation", "Inbox", "案内 https://example.org/reset/abc123def。")
    );
    private static final List<Example> ORDINARY = List.of(
        new Example("maintenance", "銀行からのお知らせ", "12月20日 19:30から点検します。"),
        new Example("calendar", "予定", "新着3件、2026/12/20まで。"),
        new Example("promotion", "銀行キャンペーン", "3,000円オフ"),
        new Example("error-code", "お知らせ", "エラーコード 123456 を管理者に知らせてください"),
        new Example("event-code", "イベントのお知らせ", "商品コード 1234 の新色が出ました"),
        new Example("payment-process", "お知らせ", "入金の手続きは12月21日までです"),
        new Example("phone-instructions", "お知らせ", "電話番号の変更方法を更新しました"),
        new Example("id-instructions", "お知らせ", "マイナンバーカードの交付窓口は9:00からです"),
        new Example("reset-doc", "Inbox", "See https://example.org/reset/instructions"),
        new Example("delivery", "配送予定", "12月21日の19:00にお届けします"),
        new Example("invoice-instructions", "お知らせ", "請求金額の確認方法を更新しました"),
        new Example("debit-instructions", "お知らせ", "引き落とし金額の確認方法を更新しました")
    );
    private static boolean hidden(Example x){
        return PreviewPolicy.safeText(x.title(),x.body(),true,true).isEmpty();
    }
    public static void main(String[] args){
        int missed=0, variants=0, over=0;
        for (var x : REVIEW) if (!hidden(x)) { missed++; System.out.println("VISIBLE " + x.name()); }
        for (var x : VARIANTS) if (!hidden(x)) { variants++; System.out.println("VISIBLE " + x.name()); }
        for (var x : ORDINARY) {
            if (!x.body().equals(PreviewPolicy.safeText(x.title(),x.body(),true,true))) {
                over++; System.out.println("CHANGED ORDINARY BODY " + x.name());
            }
        }
        System.out.printf("Review examples protected %d/%d. Related examples protected %d/%d. Ordinary examples unchanged %d/%d.%n",
            REVIEW.size()-missed, REVIEW.size(), VARIANTS.size()-variants, VARIANTS.size(), ORDINARY.size()-over, ORDINARY.size());
        if (missed+variants+over>0) System.exit(1);
    }
}
