package com.example.flyplugin;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Keeps the plugin's flight bookkeeping in sync with what actually happens to players.
 *
 * <p>The set of players who were granted flight lives in {@link FlyPlugin}; these handlers only
 * make sure the live Bukkit ability follows that set across joins, quits, deaths and game
 * mode switches.</p>
 */
public final class FlyListener implements Listener {

    private final FlyPlugin plugin;

    public FlyListener(FlyPlugin plugin) {
        this.plugin = plugin;
    }

    /** Restores flight for a player who was granted it before they logged off. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!plugin.isFlying(player.getUniqueId())) {
            return;
        }
        plugin.applyPendingOnJoin(player);
        plugin.debug("Restored flight for " + player.getName() + " on join.");
    }

    /**
     * Bukkit's ability flags do not survive a reconnect, so the live ability is dropped on
     * quit and re-applied on the next join. When persistence is disabled the grant itself
     * is dropped as well.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (!plugin.isFlying(player.getUniqueId())) {
            return;
        }

        if (plugin.isPersistFlight()) {
            player.setFlying(false);
            player.setAllowFlight(false);
        } else {
            plugin.revokeFlightQuietly(player);
        }
    }

    /**
     * Switching to survival or adventure clears the ability flag, so a granted flight has to
     * be re-applied on the next tick. Creative and spectator already keep flight available.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (!plugin.isFlying(player.getUniqueId())) {
            return;
        }

        GameMode next = event.getNewGameMode();
        if (next != GameMode.SURVIVAL && next != GameMode.ADVENTURE) {
            return;
        }

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && plugin.isFlying(player.getUniqueId())
                    && plugin.isFlightRevocable(player)) {
                player.setAllowFlight(true);
            }
        });
    }

    /** Death drops the ability flag too; the grant survives. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (!plugin.isFlying(player.getUniqueId())) {
            return;
        }

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && plugin.isFlying(player.getUniqueId())
                    && plugin.isFlightRevocable(player)) {
                player.setAllowFlight(true);
            }
        });
    }
}
