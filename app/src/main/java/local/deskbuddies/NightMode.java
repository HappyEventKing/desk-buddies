package local.deskbuddies;

/** Daily local-time schedule and temporary overrides; independent of Android. */
public final class NightMode {
    public static final long PREVIEW_MILLIS = 30000;
    public final boolean enabled, blackScreen;
    public final int dimMinute, brightenMinute;
    private boolean manualNight;
    private Boolean override, previousScheduled;
    private long previewUntil;

    public NightMode(boolean enabled, int dimMinute, int brightenMinute,
                     boolean blackScreen, boolean manualNight) {
        if (dimMinute < 0 || dimMinute >= 1440 || brightenMinute < 0 || brightenMinute >= 1440
                || dimMinute == brightenMinute)
            throw new IllegalArgumentException("Night times must be distinct minutes of the day");
        this.enabled = enabled; this.dimMinute = dimMinute; this.brightenMinute = brightenMinute;
        this.blackScreen = blackScreen; this.manualNight = manualNight;
    }

    public boolean scheduledNight(int minute) {
        return dimMinute < brightenMinute ? minute >= dimMinute && minute < brightenMinute
            : minute >= dimMinute || minute < brightenMinute;
    }

    public boolean isNight(int minute, long elapsed) {
        boolean scheduled = scheduledNight(minute);
        if (previousScheduled != null && previousScheduled != scheduled) override = null;
        previousScheduled = scheduled;
        boolean desired = enabled ? (override == null ? scheduled : override) : manualNight;
        return desired && elapsed >= previewUntil;
    }

    /** Manual changes during a schedule last until the next dim/brighten boundary. */
    public void toggle(int minute, long elapsed) {
        boolean desired = !isNight(minute, elapsed);
        if (enabled) override = desired; else manualNight = desired;
        previewUntil = 0;
    }

    public boolean manualNight() { return manualNight; }
    public void preview(long elapsed) { previewUntil = elapsed + PREVIEW_MILLIS; }
}
