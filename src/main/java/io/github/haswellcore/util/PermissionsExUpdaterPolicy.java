package io.github.haswellcore.util;

/** Small, dependency-free decision helpers for the PermissionsEx updater compatibility hook. */
public final class PermissionsExUpdaterPolicy {
    private static final String PLUGIN_NAME = "PermissionsEx";

    private PermissionsExUpdaterPolicy() {
    }

    /** Returns true only for the Bukkit plugin name used by PermissionsEx 1.23.x. */
    public static boolean isPermissionsEx(String pluginName) {
        return PLUGIN_NAME.equalsIgnoreCase(pluginName);
    }

    /**
     * Returns whether HaswellCore should write {@code updater: false} before PermissionsEx loads.
     * An already-disabled plugin setting is left untouched; when HaswellCore's policy is off,
     * PermissionsEx keeps its own configuration unchanged.
     */
    public static boolean shouldDisableUpdater(boolean policyEnabled, Object pluginSetting) {
        return policyEnabled && !Boolean.FALSE.equals(pluginSetting);
    }
}
