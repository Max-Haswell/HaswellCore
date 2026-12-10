package com.sk89q.worldguard.bukkit.event;

import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;

/** Minimal test fixture for the WorldGuard delegate event API. */
public abstract class DelegateEvent extends Event implements Cancellable {
    private boolean cancelled;
    private boolean silent;

    public void setSilent(boolean silent) {
        this.silent = silent;
    }

    public boolean isSilent() {
        return silent;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }
}
