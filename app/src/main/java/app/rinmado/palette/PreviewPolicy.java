package app.rinmado.palette;

/** The global body switch can restrict but never raise the per-app level. */
final class PreviewPolicy {
    static final String APP_HIDDEN = "このアプリの本文は非表示に設定しています";

    static int migrate(boolean selected, boolean hidden) {
        return !selected ? 0 : hidden ? 1 : 2;
    }

    static String hiddenReason(int level) {
        return level == 2 ? "本文なし" : APP_HIDDEN;
    }

    static boolean swipe(float x,float y,int width){
        return width>0 && Math.abs(x)>=width*.35f && Math.abs(x)>1.6f*Math.abs(y);
    }
    static boolean mayDismiss(boolean current,boolean clearable,boolean ongoing){
        return current && clearable && !ongoing;
    }
}
