package app.rinmado.palette;

import java.util.List;

final class InteractionTest {
    private static int checks;
    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("Interaction check " + checks);
    }

    private static SearchSession pending() {
        var s = new SearchSession();
        s.request(true);
        check(s.defer(1000, true));
        check(!s.defer(1100, true)); // a duplicate must not extend the deadline
        return s;
    }

    private static void present(SearchSession s, String... ids) {
        check(s.publish(s.revision()));
        s.reconcile(ids.length == 0 ? null : ids[0], s.selected() != null && List.of(ids).contains(s.selected()), true);
    }

    public static void main(String[] args) throws InterruptedException {
        check(!AppLayout.hasRoomForHomePanes(475,751));
        check(!AppLayout.hasRoomForHomePanes(751,475));
        check(!AppLayout.hasRoomForHomePanes(599,720));
        check(AppLayout.hasRoomForHomePanes(600,720));
        check(AppLayout.hasRoomForHomePanes(720,780));
        check(AppLayout.hasRoomForHomePanes(780,720));
        check(AppLayout.libraryColumns(AppLayout.LIST,2,900,1)==1);
        check(AppLayout.libraryColumns(AppLayout.AUTO,1,336,1)==4);
        check(AppLayout.libraryColumns(AppLayout.GRID,0,336,1)==3);
        check(AppLayout.libraryColumns(AppLayout.GRID,2,336,1)==5);
        check(AppLayout.libraryColumns(AppLayout.GRID,2,336,1.5f)==3);
        check(AppLayout.libraryColumns(AppLayout.GRID,2,1600,1)==7);
        check(AppLayout.libraryColumns(AppLayout.GRID,0,0,2)==1);

        var s = pending();
        present(s, "clock");
        check(s.consume(1150, true, "clock"));
        check(!s.consume(1150, true, "clock"));
        check(!s.begin("other"));
        check(s.begin("clock"));
        check(!s.begin("clock"));
        s.release();
        check(s.begin("clock"));

        s = pending();
        present(s, "clock");
        check(!s.consume(1151, true, "clock"));
        s = pending();
        present(s, "clock", "calendar");
        check(!s.consume(1010, true, null));
        s = pending();
        present(s, "calc");
        check(!s.consume(1010, true, null));
        s = pending();
        present(s, "clock");
        check(!s.consume(1010, false, "clock"));
        s = pending();
        s.cancel();
        present(s, "clock");
        check(!s.consume(1020, true, "clock"));

        s = pending();
        int old = s.revision();
        s.request(true);
        s.request(true); // ABA, same query as before
        check(!s.publish(old));
        check(!s.current());
        present(s, "clock");
        check(!s.consume(1030, true, "clock"));
        s = pending();
        s.request(false); // changed sources
        check(!s.defer(1010, true));
        present(s, "new");
        check(!s.consume(1020, true, "new"));

        s = pending();
        s.select("b", true);
        s.reconcile("a", false, false);
        check("b".equals(s.selected()));
        present(s, "a", "b");
        check("b".equals(s.selected()) && s.manual());
        check(!s.consume(1030, true, "b"));
        s.request(false);
        check(!s.begin("b"));
        present(s, "c", "b", "a");
        check("b".equals(s.selected()));
        present(s, "c", "a");
        check("c".equals(s.selected()) && !s.manual());
        s.request(true);
        check(!s.defer(3000, false));

        var input = new InputSurface();
        input.requestIme = true;
        input.measure(false, 0, 24, 0);
        check(input.requestIme && !input.imeVisible && input.reservedHeight == 24);
        input.measure(false, 410, 24, 0);
        check(!input.imeVisible && input.reservedHeight==24);
        input.measure(true, 410, 24, 350);
        check(input.imeVisible && input.reservedHeight == 410);
        check(InputSurface.wide(680, 340));
        check(!InputSurface.wide(679, 340));
        check(!InputSurface.wide(840, 339));

        for (int width : new int[]{280, 336, 540, 900}) {
            for (float scale : new float[]{1, 1.3f, 2}) {
                check(AppLayout.resultColumns(AppLayout.AUTO, false, width, scale) == 1);
                check(AppLayout.resultColumns(AppLayout.LIST, true, width, scale) == 1);
                check(AppLayout.resultColumns(AppLayout.GRID, false, width, scale)
                    == AppLayout.resultColumns(AppLayout.AUTO, true, width, scale));
            }
        }
        for (boolean bottom : new boolean[]{false, true}) {
            var plan = AppLayout.resultRows(1, 8, 3, i -> i != 4, bottom);
            int down = bottom ? -1 : 1;
            check(plan.size() == 3 && plan.get(1).start() == 4 && !plan.get(1).grid());
            check(AppLayout.rowFor(plan, 0) == -1);
            check(AppLayout.rowFor(plan, 3) == (bottom ? 2 : 0));
            check(AppLayout.vertical(plan, 0, down, bottom) == 1);
            check(AppLayout.vertical(plan, 0, -down, bottom) == 0);
            check(AppLayout.vertical(plan, 3, -down, bottom) == 0);
            check(AppLayout.vertical(plan, 3, down, bottom) == 4);
            check(AppLayout.adjacent(plan, 0, 1) == 0);
            check(AppLayout.adjacent(plan, 1, 1) == 2);
            check(AppLayout.adjacent(plan, 2, -1) == 1);
            check(AppLayout.adjacent(plan, 3, 1) == 3);
            check(AppLayout.adjacent(plan, 4, -1) == 4);
            check(AppLayout.adjacent(plan, 6, 1) == 7);
            check(AppLayout.vertical(plan, 4, down, bottom) == 5);
            check(AppLayout.vertical(plan, 6, down, bottom) == 6);
            var list = AppLayout.resultRows(1, 12, 1, i -> true, bottom);
            for (int i = 0; i < 12; i++) {
                check(AppLayout.vertical(list, i, down, bottom) == Math.min(11, i + 1));
                check(AppLayout.vertical(list, i, -down, bottom) == Math.max(0, i - 1));
            }
        }
        check(AppLayout.keyHeight(800, 0) == 56);
        check(AppLayout.keyHeight(540, 1) == 42);
        check(AppLayout.keyHeight(700, 2) == 50);
        check(AppLayout.keyHeight(700, 3) == 58);
        check(AppLayout.keyHeight(368, 3) == 40);
        check(AppLayout.keyHeight(0, 0) == 36);

        check(InputSurface.details(840, 800, 310));
        check(InputSurface.details(840, 800, 722));
        check(!InputSurface.details(840, 800, 259));
        check(!InputSurface.details(360, 800, 480));
        check(!InputSurface.details(840, 330, 310));
        var match = new Match(text -> text);
        var a = match.index("a", "clock", "", 0, 1);
        var b = match.index("b", "clock", "", 0, 2);
        check(a.withUsage(1) == a);
        check(match.find(List.of(a, b), "clo", 2).get(0).equals("b"));
        check(match.find(List.of(a.withUsage(3), b), "clo", 2).get(0).equals("a"));
        check(match.find(List.of(a, b), "clo", 2).get(0).equals("b"));
        var often = match.index("often", "world clock", "", 0, 12);
        var exact = match.index("exact", "clo", "", 0, 0);
        var candidates = List.of(a, often, exact);
        check(match.find(candidates, "clo", 2, i -> 0, i -> 0, true, true).equals(List.of("exact", "often")));
        check(match.find(candidates, "clo", 2, i -> 0, i -> 0, false, true).get(1).equals("a"));
        System.out.println(checks + " interaction checks passed.");
    }
}
