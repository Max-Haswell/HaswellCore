package com.sk89q.worldguard.bukkit.cause;

/** Minimal test fixture for the reflective WorldGuard 6.1 bridge contract. */
public final class Cause {
    public static Cause create(Object... causes) {
        return new Cause();
    }
}
