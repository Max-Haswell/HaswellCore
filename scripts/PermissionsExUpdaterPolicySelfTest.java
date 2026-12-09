import io.github.haswellcore.util.PermissionsExUpdaterPolicy;

/** Regression test for the opt-in core-side PermissionsEx update-check override. */
public final class PermissionsExUpdaterPolicySelfTest {
    private PermissionsExUpdaterPolicySelfTest() {
    }

    public static void main(String[] args) {
        expect(true, "PermissionsEx name match", PermissionsExUpdaterPolicy.isPermissionsEx("PermissionsEx"));
        expect(true, "case-insensitive plugin name", PermissionsExUpdaterPolicy.isPermissionsEx("permissionsex"));
        expect(false, "unrelated plugin is not matched", PermissionsExUpdaterPolicy.isPermissionsEx("PermissionsExBridge"));
        expect(false, "null plugin name is not matched", PermissionsExUpdaterPolicy.isPermissionsEx(null));

        expect(true, "explicit core opt-out disables an enabled updater", PermissionsExUpdaterPolicy.shouldDisableUpdater(true, Boolean.TRUE));
        expect(true, "explicit core opt-out disables a missing updater setting", PermissionsExUpdaterPolicy.shouldDisableUpdater(true, null));
        expect(false, "already disabled plugin setting is left unchanged", PermissionsExUpdaterPolicy.shouldDisableUpdater(true, Boolean.FALSE));
        expect(false, "default core setting leaves plugin configuration unchanged", PermissionsExUpdaterPolicy.shouldDisableUpdater(false, Boolean.TRUE));
        expect(false, "default core setting leaves a missing plugin setting unchanged", PermissionsExUpdaterPolicy.shouldDisableUpdater(false, null));

        System.out.println("PERMISSIONSEX UPDATER POLICY OK");
    }

    private static void expect(boolean expected, String description, boolean actual) {
        if (expected != actual) {
            throw new AssertionError(description + ": expected " + expected + " but got " + actual);
        }
    }
}
