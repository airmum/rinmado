package app.rinmado.palette;

record WidgetLayout(int columns, int rows, int rowHeight, int iconSize, boolean labels) {
    static final int MAX_APPS = 36;
    private static final int MAX_PER_AXIS = 12;

    enum Shape {
        AUTO, HORIZONTAL, VERTICAL;

        static Shape fromPreference(int value) {
            return switch (value) {
                case 1 -> HORIZONTAL;
                case 2 -> VERTICAL;
                default -> AUTO;
            };
        }
    }

    int capacity() {
        return Math.min(MAX_APPS, columns * rows);
    }

    static WidgetLayout fit(float width, float height, boolean compact, boolean showLabels, Shape shape) {
        // The widget surface has 6dp of padding on each side.
        int innerWidth = Math.max(1, (int) width - 12);
        int availableHeight = Math.max(1, (int) height);
        boolean labels = showLabels && availableHeight >= 62;
        int rowHeight = Math.min(availableHeight, labels ? 62 : compact ? 48 : 52);
        int columns = shape == Shape.VERTICAL ? 1
            : Math.max(1, Math.min(MAX_PER_AXIS, innerWidth / (compact ? 48 : 58)));
        int rowsToShowAll = (MAX_APPS + columns - 1) / columns;
        int rows = shape == Shape.HORIZONTAL ? 1
            : Math.min(Math.min(MAX_PER_AXIS, availableHeight / rowHeight), rowsToShowAll);
        int iconSize = Math.min(compact ? 32 : 40, Math.min(innerWidth, rowHeight));
        return new WidgetLayout(columns, rows, rowHeight, iconSize, labels);
    }
}
