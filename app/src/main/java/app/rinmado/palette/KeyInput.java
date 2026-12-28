package app.rinmado.palette;

/** Editing rules shared by the local keyboard and its tests. Offsets are UTF-16 like EditText. */
final class KeyInput {
    static final String[] ABC = {"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
    static final String[] SYMBOLS = {"1234567890", "-/:()@#?!", ".,+*=_%"};
    enum Layer { LETTERS, SYMBOLS, FN }
    private Layer layer = Layer.LETTERS;
    Layer layer() { return layer; }
    boolean fn() { return layer == Layer.FN; }
    void reset() { layer = Layer.LETTERS; }
    void toggleFn() { layer = fn() ? Layer.LETTERS : Layer.FN; }
    void symbols() {
        if (!fn()) layer = layer == Layer.SYMBOLS ? Layer.LETTERS : Layer.SYMBOLS;
    }
    static boolean inside(float x,float y,int left,int top,int width,int height) {
        return x>=left && x<left+width && y>=top && y<top+height;
    }
    // Keep the local key under the finger at DOWN. Android can move the HOME
    // surface between events, so only subsequent *finger* motion should count.
    record TouchOrigin(float left, float top) {
        static TouchOrigin at(float screenX,float screenY,float localX,float localY) {
            return new TouchOrigin(screenX-localX,screenY-localY);
        }
        float localX(float screenX){return screenX-left;}
        float localY(float screenY){return screenY-top;}
    }
    static boolean letter(String s){return s!=null && s.length()==1 && s.charAt(0)>='A' && s.charAt(0)<='Z';}
    static String defaultFn(String key) {
        return switch(key){case "C" -> "camera";case "L" -> "light";case "V" -> "sound";default -> "";};
    }
    static boolean shortcut(String key) { return !defaultFn(key).isEmpty(); }
    static boolean belongsTo(String value,String pkg){return value.startsWith("app:"+pkg+"/");}
    static String digit(String key) {
        int pos = key.length() == 1 ? ABC[0].indexOf(key) : -1;
        return pos < 0 ? "" : SYMBOLS[0].substring(pos, pos + 1);
    }
    record Change(int start, int end, String text) {}
    static Change change(CharSequence value, int a, int b, String text) {
        int length = value.length();
        if (a < 0 || b < 0 || a > length || b > length) return null;
        int start = Math.min(a, b), end = Math.max(a, b);
        if (text.isEmpty() && start == end) {
            if (start == 0) return null;
            var boundaries = android.icu.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
            boundaries.setText(value.toString());
            if (!boundaries.isBoundary(end)) end = boundaries.following(end);
            start = boundaries.preceding(end);
        }
        return new Change(start, end, text);
    }
    static boolean actionable(boolean current, boolean blank, boolean manual, boolean hasTarget) {
        return current && (!blank || manual) && hasTarget;
    }
}
