package app.rinmado.palette;

final class KeyInputTest {
    static int n;
    static void check(boolean ok) { if (!ok) throw new AssertionError("ABC check " + (n + 1)); n++; }
    static void edit(String original, int a, int b, String value, String expected) {
        var change = KeyInput.change(original, a, b, value);
        check((original.substring(0, change.start()) + change.text() + original.substring(change.end())).equals(expected));
    }
    public static void main(String[] args) {
        check(KeyInput.inside(566,1220,0,1024,720,460));
        check(!KeyInput.inside(566,1220,800,1024,720,460));
        check(!KeyInput.inside(566,1000,0,1024,720,460));
        check(!KeyInput.inside(566,1484,0,1024,720,460));
        check(!KeyInput.inside(720,1220,0,1024,720,460));
        check(KeyInput.inside(0,1024,0,1024,720,460));
        // H visible at the future K position. A stationary finger stays on H,
        // and intentional motion must still leave the original key.
        for(int offset:new int[]{-190,-72,0,72,144,250}) {
            var origin=KeyInput.TouchOrigin.at(430+offset,1268,430,1256);
            check(origin.localX(430+offset)==430);
            check(origin.localY(1268)==1256);
            check(origin.localX(430+offset+86)==516);
            check(origin.localY(1268-45)==1211);
        }
        var state = new KeyInput();
        check(!state.fn());
        state.symbols();
        check(state.layer() == KeyInput.Layer.SYMBOLS);
        state.toggleFn();
        check(state.fn());
        state.symbols();
        check(state.fn());
        state.reset();
        check(state.layer() == KeyInput.Layer.LETTERS);
        state.toggleFn();
        state.toggleFn();
        check(!state.fn());
        for (int i = 0; i < 10; i++) check(KeyInput.digit(KeyInput.ABC[0].substring(i,i+1)).equals(Integer.toString((i+1)%10)));
        for (int i = 0; i < 3; i++) check(KeyInput.ABC[i].length() == KeyInput.SYMBOLS[i].length());
        check(KeyInput.digit("A").isEmpty());
        check(KeyInput.shortcut("C") && KeyInput.shortcut("V") && KeyInput.shortcut("L"));
        check(!KeyInput.shortcut("P"));
        for(String row:KeyInput.ABC)for(char c:row.toCharArray()) {
            String s=String.valueOf(c);
            check(KeyInput.letter(s) && KeyInput.shortcut(s)==("CLV".contains(s)));
        }
        check(KeyInput.defaultFn("C").equals("camera"));
        check(KeyInput.defaultFn("L").equals("light"));
        check(KeyInput.defaultFn("V").equals("sound"));
        for(String invalid:new String[]{"","a","1","ENTER","あ","AB",null})check(!KeyInput.letter(invalid));
        check(KeyInput.belongsTo("app:a.b/.Main","a.b"));
        check(!KeyInput.belongsTo("app:a.bc/.Main","a.b"));
        edit("かれ", 2, 2, "n", "かれn");
        edit("ここ", 1, 1, " ", "こ こ");
        edit("abcd", 3, 1, "z", "azd");
        edit("a🪟b", 3, 3, "", "ab");
        edit("a🪟b", 1, 3, "", "ab");
        check(KeyInput.change("", 0, 0, "") == null);
        for (var cluster : new String[]{"が", "👩‍💻", "🇯🇵", "👍🏽"}) {
            int cursor = 1 + cluster.length();
            edit("A" + cluster + "B", cursor, cursor, "", "AB");
        }
        check(KeyInput.change("abcd", -1, 0, "x") == null);
        check(KeyInput.change("abc", 0, 4, "x") == null);
        for(int i=0; i<16; i++) {
            boolean on = KeyInput.actionable((i&1)!=0, (i&2)!=0, (i&4)!=0, (i&8)!=0);
            check(on == (i == 9 || i == 13 || i == 15));
        }
        var gap = new InputSurface.BottomSpace();
        check(gap.extra(360,800,48,0)==0);
        check(gap.extra(884,920,48,0)==0);
        check(gap.extra(360,800,56,0)==88);
        check(gap.extra(360,800,56,1)==0);
        check(gap.extra(360,800,56,2)==48);
        check(gap.extra(360,800,56,3)==88);
        check(gap.extra(360,800,56,4)==112);
        check(gap.extra(360,800,48,0)==0);
        check(gap.extra(360,800,0,0)==0);
        check(gap.extra(800,360,56,4)==0);
        check(gap.extra(884,920,56,4)==0);
        check(new InputSurface.BottomSpace().extra(360,800,56,0)==0);
        System.out.println(n + " dedicated keyboard checks passed.");
    }
}
