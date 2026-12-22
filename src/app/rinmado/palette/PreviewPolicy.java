package app.rinmado.palette;

import java.util.regex.Pattern;
import java.util.Set;
import java.util.HashSet;

final class PreviewPolicy {
    static java.util.Set<String> newApps(java.util.Set<String> known,java.util.Set<String> installed) {
        var added=new java.util.HashSet<>(installed);
        added.removeAll(known);
        return added;
    }
    record Scope(Set<String> known, Set<String> selected, Set<String> messages, Set<String> privateApps) {
        Scope includeNew(Set<String> installed) {
            var add = newApps(known, installed);
            if (add.isEmpty()) return this;
            var seen = new HashSet<>(known);
            var apps = new HashSet<>(selected);
            var text = new HashSet<>(messages);
            var priv = new HashSet<>(privateApps);
            seen.addAll(add);
            apps.addAll(add);
            // Reinstalling the same package cannot grant it a per-app body exception.
            text.removeAll(add);
            priv.removeAll(add);
            return new Scope(seen, apps, text, priv);
        }
    }
    // A deliberately empty allow-list is an explicit choice.
    static boolean defaultsNeeded(boolean hasSelection,boolean hasBaseline,boolean hasAuto) {
        return !hasSelection && !hasBaseline && !hasAuto;
    }
    static Set<String> hidden(Set<String> installed,Set<String> selected) {
        return newApps(selected,installed);
    }
    static boolean important(int importance, boolean includeQuiet){
        return importance>=3 || includeQuiet && importance==2;
    }
    static final String APP_HIDDEN="このアプリの本文を非表示に設定しています";
    static final String PROTECTED="保護のため本文を非表示";
    static final String NAME_ONLY="アプリ名のみ表示する設定です";
    static final String MESSAGE_ONLY="公開メッセージのみ表示する設定です";
    static final String UNSELECTED="メッセージの表示対象外です";
    static String hiddenReason(int mode,boolean publicNotice,boolean message,boolean selected){
        if(mode==0)return NAME_ONLY;
        if(mode==2){
            if(!publicNotice||!message)return MESSAGE_ONLY;
            if(!selected)return UNSELECTED;
        }
        return PROTECTED;
    }
    static boolean configurable(String reason) {
        return APP_HIDDEN.equals(reason)||NAME_ONLY.equals(reason)||MESSAGE_ONLY.equals(reason)||UNSELECTED.equals(reason);
    }
    static boolean allowBody(int mode,boolean individuallyAllowed,boolean publiclyShared,boolean message) {
        return publiclyShared && (mode==1 || mode==2 && individuallyAllowed && message);
    }
    static boolean privateBody(int mode,boolean selected,boolean locked){
        return mode==1 && selected && !locked;
    }
    static boolean swipe(float x,float y,int width){
        return width>0 && Math.abs(x)>=width*.35f && Math.abs(x)>1.6f*Math.abs(y);
    }
    static boolean mayDismiss(boolean current,boolean clearable,boolean ongoing){
        return current && clearable && !ongoing;
    }
    private static final Pattern SENSITIVE_CONTEXT = Pattern.compile(
        "ワンタイム|認証(?:コード|番号)|確認(?:コード|番号)|ログインコード|暗証番号|本人確認コード|"
        + "セキュリティコード|口座番号|カード番号|会員番号|残高|利用(?:金額|額)|取引(?:金額|額)|"
        + "請求額|支払額|お?支払い(?:金額|額)|入金額|振込(?:金額|額)|引き落とし額|"
        + "\\b(?:otp|2fa|mfa|pin|passcode|cvv|cvc|verification code|security code|login code|sign[ -]in code|"
        + "one[ -]time (?:code|password)|(?:account|card|member) (?:no\\.?|number)|"
        + "balance|amount due|payment amount|transaction amount)\\b|"
        + "\\b(?:otp|pin)(?=\\p{Nd})|"
        + "(?:パスワード|password|token)\\s*(?:[:=]|は|が|is\\b)|[?&](?:token|access_token|reset_token|auth_token|otp|code|password)=",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<!\\p{Nd})\\p{Nd}(?:[ \\-‐‑]?\\p{Nd}){12,}(?!\\p{Nd})");
    private static final Pattern STANDALONE_NUMBER = Pattern.compile(
        "[\\p{Ps}\\p{Pi}]?\\p{Nd}(?:[ \\-‐‑]?\\p{Nd}){3,11}[\\p{Pe}\\p{Pf}.!]?");
    private static final String DIGIT_SPACE = "[\\p{Zs}\\-‐‑–—]*";
    private static final Pattern LABELED_VALUE = Pattern.compile(
        "(?:(?<![\\p{L}\\p{N}])コード|\\byour code\\b)\\s*(?:[:=]|は|が|is\\b)?\\s*\\p{Nd}(?:"
            + DIGIT_SPACE + "\\p{Nd}){3,11}"
        + "|(?:マイナンバー|個人番号)\\s*(?:[:=]|は|が)?\\s*\\p{Nd}(?:"
            + DIGIT_SPACE + "\\p{Nd}){11}(?!\\p{Nd})"
        + "|(?:電話番号|\\b(?:telephone|phone) (?:number|no\\.?))\\s*(?:[:=]|は|が|is\\b)?\\s*"
            + "(?:\\+|\\()?\\p{Nd}(?:[().\\p{Zs}\\-‐‑–—]*\\p{Nd}){7,14}"
        + "|(?:入金|振込|請求金額|引き落とし(?:金額)?)\\s*(?:[:=]|は|が)?\\s*(?:[¥￥]\\s*[\\p{Nd},]+"
            + "|[\\p{Nd},]+(?:万[\\p{Nd},]*)?\\s*円)",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern RECOVERY_LINK = Pattern.compile(
        "https?://[^\\s/]+/(?:[^\\s/?#]+/)*(?:reset|reset-password|password-reset|recover|recovery|verify)/"
            + "(?=[A-Za-z0-9_.~-]*[0-9])(?=[A-Za-z0-9_.~-]*[A-Za-z])[A-Za-z0-9_.~-]{8,}"
            + "(?=$|[\\s/?#\\p{P}])",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE_FORMAT = Pattern.compile("\\p{Cf}");
    private static final Pattern SPACE = Pattern.compile("[\\p{Cc}\\p{Z}]+");

    static String safeText(String headline, String text, boolean enabled, boolean visible) {
        if (!enabled || !visible || headline.length() + text.length() > 600 || text.isBlank()) return "";
        String title = normalized(headline);
        String clean = SPACE.matcher(text).replaceAll(" ").trim();
        String body = normalized(clean);
        if (protectedText(title) || protectedText(body)
                || LABELED_VALUE.matcher(title + " " + body).find()) return "";

        return clean.codePointCount(0, clean.length()) <= 120
            ? clean : clean.substring(0, clean.offsetByCodePoints(0, 120)) + "…";
    }

    private static String normalized(String text) {
        return SPACE.matcher(java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC))
            .replaceAll(" ").trim();
    }

    // Suppress the complete body once sensitive. A partial match cannot establish
    // where credentials or financial details end. This is a heuristic, not a guarantee.
    private static boolean protectedText(String text) {
        return UNSAFE_FORMAT.matcher(text).find() || SENSITIVE_CONTEXT.matcher(text).find()
            || LABELED_VALUE.matcher(text).find() || RECOVERY_LINK.matcher(text).find()
            || LONG_NUMBER.matcher(text).find()
            || (STANDALONE_NUMBER.matcher(text).matches() && !calendarDate(text));
    }

    private static boolean calendarDate(String text) {
        try { java.time.LocalDate.parse(text); return true; }
        catch(java.time.format.DateTimeParseException invalid) { return false; }
    }
}
