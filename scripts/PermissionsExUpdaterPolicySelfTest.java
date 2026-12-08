import io.github.haswellcore.util.PermissionsExUpdaterPolicy;

/** Regression test for the core-side, opt-out-by-default PermissionsEx updater policy. */
public final class PermissionsExUpdaterPolicySelfTest {
    private PermissionsExUpdaterPolicySelfTest() {
    }

    public static void main(String[] args) {
        expect(true, "PermissionsEx name match", PermissionsExUpdaterPolicy.isPermissionsEx("PermissionsEx"));
        expect(true, "case-insensitive plugin name", PermissionsExUpdaterPolicy.isPermissionsEx("permissionsex"));
        expect(false, "unrelated plugin is not matched", PermissionsExUpdaterPolicy.isPermissionsEx("PermissionsExBridge"));
        expect(false, "null plugin name is not matched", PermissionsExUpdaterPolicy.isPermissionsEx(null));

        expect(true, "existing enabled updater is overridden", PermissionsExUpdaterPolicy.shouldDisableUpdater(true, Boolean.TRUE));
        expect(true, "missing updater setting uses the safe default", PermissionsExUpdaterPolicy.shouldDisableUpdater(true, null));
        expect(false, "existing disabled updater is left unchanged", PermissionsExUpdaterPolicy.shouldDisableUpdater(true, Boolean.FALSE));
        expect(false, "core opt-out preserves plugin configuration", PermissionsExUpdaterPolicy.shouldDisableUpdater(false, Boolean.TRUE));

        System.out.println("PERMISSIONSEX UPDATER POLICY OK");
    }

    private static void expect(boolean expected, String description, boolean actual) {
        if (expected != actual) {
            throw new AssertionError(description + ": expected " + expected + " but got " + actual);
        }
    }
}
