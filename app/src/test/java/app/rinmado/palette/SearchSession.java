package app.rinmado.palette;

/** Reference state machine for InteractionTest. Actual UI state is tested in HomeViewModelTest. */
final class SearchSession {
    static final long ENTER_WINDOW_MS = HomeViewModelKt.ENTER_WINDOW_MS;
    private int revision, displayed = -1;
    private boolean awaitingInput, executing;
    private long deadline = -1;
    private String selected;
    private boolean manual;

    int revision() { return revision; }
    boolean pending() { return deadline >= 0; }
    boolean current() { return displayed == revision; }
    String selected() { return selected; }
    boolean manual() { return manual; }

    void request(boolean inputChanged) {
        revision++;
        cancel();
        if (inputChanged) {
            selected = null;
            manual = false;
            awaitingInput = true;
        }
    }

    void cancel() {
        deadline = -1;
        awaitingInput = false;
    }

    void select(String id, boolean explicit) {
        cancel();
        selected = id;
        manual = explicit && id != null;
    }

    // Only committed text whose sources are already stable can reserve one Enter.
    boolean defer(long now, boolean eligible) {
        if (!eligible || !awaitingInput || current() || executing || deadline >= 0) return false;
        deadline = now + ENTER_WINDOW_MS;
        return true;
    }

    boolean publish(int version) {
        if (revision != version) return false;
        displayed = version;
        awaitingInput = false;
        return true;
    }

    void reconcile(String first, boolean selectionPresent, boolean complete) {
        if (manual && (!complete || selectionPresent)) return;
        selected = first;
        manual = false;
    }

    boolean consume(long now, boolean eligible, String uniqueApp) {
        boolean accept = deadline >= now && current() && !executing && eligible
            && uniqueApp != null && uniqueApp.equals(selected);
        cancel();
        return accept;
    }

    boolean begin(String id) {
        cancel();
        if (executing || !current() || id == null || !id.equals(selected)) return false;
        executing = true;
        return true;
    }

    void release() { executing = false; }
}
