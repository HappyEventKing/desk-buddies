package local.deskbuddies;

public final class NightModeTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        NightMode overnight = new NightMode(true, 19 * 60, 8 * 60 + 30, true, false);
        check(!overnight.isNight(18 * 60 + 59, 1000), "before dim");
        check(overnight.isNight(19 * 60, 1000), "dim boundary");
        check(overnight.isNight(0, 1000), "after midnight");
        check(overnight.isNight(8 * 60 + 29, 1000), "before brighten");
        check(!overnight.isNight(8 * 60 + 30, 1000), "brighten boundary");
        NightMode daytime = new NightMode(true, 9 * 60, 17 * 60, false, false);
        check(!daytime.isNight(8 * 60, 1000), "day schedule before");
        check(daytime.isNight(9 * 60, 1000), "day schedule start");
        check(!daytime.isNight(17 * 60, 1000), "day schedule end");
        overnight.isNight(20 * 60, 1000);
        overnight.preview(1000);
        check(!overnight.isNight(20 * 60, 1000), "temporary wake");
        check(!overnight.isNight(20 * 60, 30999), "wake before timeout");
        check(overnight.isNight(20 * 60, 31000), "returns to night after timeout");
        overnight.toggle(20 * 60, 32000);
        check(!overnight.isNight(20 * 60, 32000), "manual restore");
        check(!overnight.isNight(8 * 60 + 30, 33000), "manual override cleared at brighten");
        check(overnight.isNight(19 * 60, 34000), "next night starts");
        NightMode manual = new NightMode(false, 1140, 510, true, false);
        manual.toggle(600, 1000); check(manual.isNight(600, 1000), "manual dim");
        manual.toggle(600, 2000); check(!manual.isNight(600, 2000), "manual restore");
        try { new NightMode(true, 10, 10, false, false); throw new AssertionError("same time accepted"); }
        catch (IllegalArgumentException expected) { }
        System.out.println("NightMode: schedule and manual controls passed");
    }
}
