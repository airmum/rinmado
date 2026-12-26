package app.rinmado.palette;

/** Input preference and measured occlusion are independent. All sizes here are in px. */
final class InputSurface {
    // The system taskbar can keep its expanded touch area after changing to
    // a phone layout. Only compensate automatically for a growing button inset
    // on a previously measured cover screen. Never infer a bar from the IME.
    static final class BottomSpace {
        private boolean expanded, returned;
        private int compactButtons;
        int extra(int width, int height, int buttons, int mode) {
            if (width <= 0 || height <= 0) return 0;
            if (width >= 680 && height >= 430) {
                expanded = true;
                return 0;
            }
            if (height < 540 || width >= height || width >= 680) return 0;
            if (expanded) {
                returned = true;
                expanded = false;
            }
            if (!returned && buttons > 0) compactButtons = buttons;
            boolean larger = returned && compactButtons > 0 && buttons > compactButtons;
            return switch (mode) {
                case 0 -> larger ? 88 : 0;
                case 2 -> 48;
                case 3 -> 88;
                case 4 -> 112;
                default -> 0;
            };
        }
    }
    // Convert only a bottom gesture inset into keyboard surface. Leave button
    // navigation, IME, multi-window and explicit extra space unchanged.
    static int gestureInset(boolean local, int bar, int bottom, int buttons, int ime,
                            int cutout, int extra, boolean multiWindow) {
        if(!local || multiWindow || buttons>0 || ime>0 || extra>0 || bar!=bottom)return 0;
        return Math.max(0,bar-cutout);
    }
    boolean requestIme;
    boolean imeVisible;
    int reservedHeight;

    void measure(boolean visible, int ime, int bottomBar, int localKeyboard) {
        imeVisible = visible;
        reservedHeight = Math.max(bottomBar, Math.max(visible ? ime : 0, localKeyboard));
    }

    static boolean restoreABC(boolean wasVisible,boolean visible,boolean preferABC,boolean editingSearch){
        return wasVisible && !visible && preferABC && editingSearch;
    }

    static boolean details(int widthDp, int windowHeightDp, int usableHeightDp) {
        return wide(widthDp, windowHeightDp) && usableHeightDp >= 260;
    }

    static boolean wide(int widthDp, int usableHeightDp) {
        return widthDp >= 680 && usableHeightDp >= 340;
    }
}
