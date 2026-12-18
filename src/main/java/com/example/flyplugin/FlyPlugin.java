package com.example.flyplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Main plugin class for FlyPlugin.
 *
 * <p>Owns three things:</p>
 * <ul>
 *   <li>the configuration, so {@code /fly reload} can rebuild everything at runtime;</li>
 *   <li>the set of players flight was granted to, which is the single source of truth
 *       the command and listeners both read;</li>
 *   <li>the optional {@code data.yml} file that keeps that set across restarts.</li>
 * </ul>
 */
public final class FlyPlugin extends JavaPlugin {

    /** Players who currently have flight granted by this plugin. */
    private final Set<UUID> flying = new HashSet<>();

    /**
     * Translates the {@code &}-style codes used in config.yml.
     *
     * <p>Adventure replaced the deprecated {@code ChatColor} in Paper, and
     * {@code legacyAmpersand()} handles exactly the same {@code &a}/{@code &l} syntax.</p>
     */
    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.legacyAmpersand();

    private File dataFile;
    private FileConfiguration data;

    private boolean persistFlight;
    private boolean debug;

    /* ------------------------------------------------------------------ */
    /*  Lifecycle                                                          */
    /* ------------------------------------------------------------------ */

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadData();
        loadConfigValues();

        getServer().getPluginManager().registerEvents(new FlyListener(this), this);

        if (getCommand("fly") == null) {
            getLogger().severe("Command 'fly' is missing from plugin.yml - disabling FlyPlugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        FlyCommand command = new FlyCommand(this);
        getCommand("fly").setExecutor(command);
        getCommand("fly").setTabCompleter(command);

        // Re-apply flight for anyone who was still flagged when the server stopped.
        for (Player online : getServer().getOnlinePlayers()) {
            if (flying.contains(online.getUniqueId())) {
                grantFlightNow(online);
            }
        }

        debug("Enabled. " + flying.size() + " player(s) flagged as flying.");
    }

    @Override
    public void onDisable() {
        // Hand the live ability back to the server, but keep the flag when persistence
        // is on so the next start can restore it.
        for (Player online : getServer().getOnlinePlayers()) {
            if (flying.contains(online.getUniqueId()) && isFlightRevocable(online)) {
                online.setFlying(false);
                online.setAllowFlight(false);
            }
        }
        saveData();
    }

    /* ------------------------------------------------------------------ */
    /*  Configuration                                                      */
    /* ------------------------------------------------------------------ */

    /**
     * Re-reads {@code config.yml} and rebuilds every cached value.
     *
     * <p>Flight state is preserved while it is still the authoritative source. If persistence
     * has just been switched on, the saved data file becomes authoritative instead.</p>
     */
    public void reload() {
        reloadConfig();

        boolean wasPersisting = persistFlight;
        persistFlight = getConfig().getBoolean("settings.persist-flight", true);
        debug = getConfig().getBoolean("settings.debug", false);

        if (persistFlight) {
            dataFile = new File(getDataFolder(), "data.yml");
            if (dataFile.exists()) {
                data = YamlConfiguration.loadConfiguration(dataFile);
                loadPersistedFlight();
            } else if (!wasPersisting) {
                // Persistence just turned on and nothing was ever written: start clean.
                data = new YamlConfiguration();
                flying.clear();
            }
        }

        debug("Configuration reloaded (persist-flight=" + persistFlight + ").");
    }

    private void loadConfigValues() {
        persistFlight = getConfig().getBoolean("settings.persist-flight", true);
        debug = getConfig().getBoolean("settings.debug", false);

        if (persistFlight) {
            loadPersistedFlight();
        } else {
            flying.clear();
        }
    }

    public boolean isPersistFlight() {
        return persistFlight;
    }

    /* ------------------------------------------------------------------ */
    /*  Message helpers                                                    */
    /* ------------------------------------------------------------------ */

    /** Plain-text message from {@code config.yml}, colour codes already translated. */
    public String rawText(String path, String fallback) {
        return getConfig().getString("messages." + path, fallback);
    }

    /** Ready-to-send message straight from {@code config.yml}. */
    public Component rawMessage(String path, String fallback) {
        return colour(rawText(path, fallback));
    }

    /** Ready-to-send message with {@code %player%} substituted. */
    public Component message(String path, String fallback, String playerName) {
        return colour(rawText(path, fallback).replace("%player%", playerName));
    }

    /** Sends the configurable usage block, hiding lines the sender cannot use. */
    public void sendUsage(CommandSender sender) {
        sender.sendMessage(rawMessage("usage.header", "&6&lFly Command"));
        sender.sendMessage(rawMessage("usage.line-self", "&7/fly &8- &ftoggle your own flight"));

        if (sender.hasPermission(FlyCommand.PERM_ON) || sender.hasPermission(FlyCommand.PERM_OFF)) {
            sender.sendMessage(rawMessage("usage.line-set",
                    "&7/fly <on|off> &8- &fturn your own flight on or off"));
        }
        if (sender.hasPermission(FlyCommand.PERM_OTHERS)) {
            sender.sendMessage(rawMessage("usage.line-others",
                    "&7/fly <player> [on|off] &8- &fmanage another player's flight"));
        }
        if (sender.hasPermission(FlyCommand.PERM_ADMIN)) {
            sender.sendMessage(rawMessage("usage.line-reload", "&7/fly reload &8- &freload the configuration"));
        }
    }

    private static Component colour(String input) {
        return LEGACY.deserialize(input == null ? "" : input);
    }

    public void debug(String message) {
        if (debug) {
            getLogger().info("[debug] " + message);
        }
    }

    /* ------------------------------------------------------------------ */
    /*  Flight state                                                       */
    /* ------------------------------------------------------------------ */

    /** @return {@code true} when flight is currently granted to this UUID. */
    public boolean isFlying(UUID uuid) {
        return flying.contains(uuid);
    }

    /**
     * Turns flight on or off for an online player and records the new state.
     *
     * @return {@code true} if the state actually changed
     */
    public boolean setFlying(Player player, boolean enable) {
        UUID uuid = player.getUniqueId();
        boolean wasGranted = flying.contains(uuid);

        if (enable) {
            if (wasGranted && player.getAllowFlight()) {
                return false;
            }
            grantFlightNow(player);
            flying.add(uuid);
        } else {
            if (!wasGranted && !player.getAllowFlight()) {
                return false;
            }
            revokeFlightNow(player);
            flying.remove(uuid);
        }

        saveData();
        return true;
    }

    /** Grants flight without touching the tracking set. */
    private void grantFlightNow(Player player) {
        player.setAllowFlight(true);
        if (!player.isFlying()) {
            player.setFlying(true);
        }
        player.setFallDistance(0.0F);
    }

    /** Removes flight without touching the tracking set. */
    private void revokeFlightNow(Player player) {
        player.setFlying(false);
        player.setAllowFlight(false);
        player.setFallDistance(0.0F);
    }

    /**
     * Creative and spectator always keep flight available, so this plugin never tries to
     * take it away there.
     */
    public boolean isFlightRevocable(Player player) {
        GameMode mode = player.getGameMode();
        return mode != GameMode.CREATIVE && mode != GameMode.SPECTATOR;
    }

    /** Drops the grant for a player who should no longer keep it. */
    public void revokeFlightQuietly(Player player) {
        if (!flying.remove(player.getUniqueId())) {
            return;
        }
        if (isFlightRevocable(player)) {
            revokeFlightNow(player);
        }
        saveData();
    }

    /** Re-applies a stored grant when the player logs in. */
    public void applyPendingOnJoin(Player player) {
        if (flying.contains(player.getUniqueId())) {
            grantFlightNow(player);
        }
    }

    public Set<UUID> getFlyingPlayers() {
        return Collections.unmodifiableSet(flying);
    }

    /* ------------------------------------------------------------------ */
    /*  data.yml persistence                                               */
    /* ------------------------------------------------------------------ */

    private void loadData() {
        if (dataFile == null) {
            dataFile = new File(getDataFolder(), "data.yml");
        }
        data = dataFile.exists() ? YamlConfiguration.loadConfiguration(dataFile) : new YamlConfiguration();
    }

    /** Reads the persisted flying set; only meaningful while persistence is enabled. */
    public void loadPersistedFlight() {
        flying.clear();

        if (!persistFlight || data == null) {
            return;
        }

        for (String value : data.getStringList("flying")) {
            try {
                flying.add(UUID.fromString(value));
            } catch (IllegalArgumentException ex) {
                debug("Skipping malformed UUID in data.yml: " + value);
            }
        }
        debug("Loaded " + flying.size() + " persisted flight flag(s).");
    }

    private void saveData() {
        if (!persistFlight || data == null) {
            return;
        }

        List<String> stored = new ArrayList<>(flying.size());
        for (UUID uuid : flying) {
            stored.add(uuid.toString());
        }
        data.set("flying", stored);

        try {
            if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
                getLogger().warning("Could not create the plugin data folder.");
                return;
            }
            data.save(dataFile);
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not save data.yml", ex);
        }
    }

    /* ------------------------------------------------------------------ */
    /*  Utility                                                            */
    /* ------------------------------------------------------------------ */

    /** Lower-cases an argument safely for comparisons. */
    public static String normalise(String input) {
        return input == null ? "" : input.toLowerCase(Locale.ROOT);
    }
}
