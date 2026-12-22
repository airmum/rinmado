package app.rinmado.palette;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

final class AppLayout {
    static final int AUTO = 0, GRID = 1, LIST = 2;
    record Row(int start, int count, boolean grid) {}

    // Geometry only. Neither ranking nor the chosen keyboard is a layout input.
    static int resultColumns(int mode, boolean library, int widthDp, float fontScale) {
        return columns(mode, library, widthDp, fontScale);
    }

    static List<Row> resultRows(int start, int end, int columns, IntPredicate isApp, boolean bottomFirst) {
        var plan = rows(start, end, columns, isApp);
        if (bottomFirst) java.util.Collections.reverse(plan);
        return plan;
    }

    static int rowFor(List<Row> rows, int result) {
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (result >= row.start && result < row.start + row.count) return i;
        }
        return -1;
    }

    // The top hit has its own fixed target outside the scrolling list.
    static int vertical(List<Row> rows, int at, int delta, boolean bottomFirst) {
        if (at < 0 || rows.isEmpty()) return 0;
        if (at == 0) return delta == (bottomFirst ? -1 : 1) ? 1 : 0;
        int i = rowFor(rows, at);
        if (i < 0) return 0;
        int next = i + delta;
        if (next < 0 || next >= rows.size()) return rows.get(i).start == 1
            && delta == (bottomFirst ? 1 : -1) ? 0 : at;
        var target = rows.get(next);
        return target.start + Math.min(at - rows.get(i).start, target.count - 1);
    }

    static int adjacent(List<Row> rows, int at, int delta) {
        int i = rowFor(rows, at);
        if (i < 0) return at;
        var row = rows.get(i);
        int next = at + delta;
        return next >= row.start && next < row.start + row.count ? next : at;
    }

    static int keyHeight(int heightDp, int preference) {
        int safe = Math.max(36, Math.min(60, (heightDp - 208) / 4));
        int desired = switch (preference) {
            case 1 -> 42;
            case 2 -> 50;
            case 3 -> 58;
            default -> Math.max(40, Math.min(56, Math.round(heightDp * .071f)));
        };
        return Math.min(safe, desired);
    }

    static boolean hasRoomForHomePanes(int widthDp, int heightDp) {
        // Use the short side so a rotated cover display stays single-pane.
        return Math.min(widthDp, heightDp) >= 600;
    }

    static boolean compact(boolean keyboard, int heightDp) {
        return keyboard && heightDp < 440;
    }

    static int libraryColumns(int mode,int density,int widthDp,float fontScale){
        if(mode==LIST)return 1;
        int cell=density==0?88:density==2?60:72;
        return Math.max(1,Math.min(7,(int)(widthDp/(cell*Math.max(1f,fontScale)))));
    }

    static int columns(int mode, boolean autoGrid, int widthDp, float fontScale) {
        if (mode == LIST || mode == AUTO && !autoGrid) return 1;
        return libraryColumns(mode,1,widthDp,fontScale);
    }

    static List<Row> rows(int start, int end, int columns, IntPredicate isApp) {
        List<Row> rows = new ArrayList<>();
        for (int at = start; at < end;) {
            boolean grid = columns > 1 && isApp.test(at);
            int count = 1;
            while (grid && count < columns && at + count < end && isApp.test(at + count)) count++;
            rows.add(new Row(at, count, grid));
            at += count;
        }
        return rows;
    }
}
