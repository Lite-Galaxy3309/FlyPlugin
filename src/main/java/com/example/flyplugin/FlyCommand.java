package com.example.flyplugin;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Handles {@code /fly} and its sub-forms:
 *
 * <pre>
 *   /fly                     toggle your own flight
 *   /fly on|off              force your own flight on or off
 *   /fly &lt;player&gt;          toggle another player's flight
 *   /fly &lt;player&gt; on|off   force another player's flight on or off
 *   /fly reload              reload config.yml
 * </pre>
 */
public final class FlyCommand implements CommandExecutor, TabCompleter {

    public static final String PERM_SELF = "fly.command.self";
    public static final String PERM_TOGGLE = "fly.command.toggle";
    public static final String PERM_ON = "fly.command.on";
    public static final String PERM_OFF = "fly.command.off";
    public static final String PERM_OTHERS = "fly.command.others";
    public static final String PERM_ADMIN = "fly.admin";

    private static final List<String> MODES = Arrays.asList("on", "off");

    private final FlyPlugin plugin;

    public FlyCommand(FlyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {

        // ---- /fly reload -------------------------------------------------
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission(PERM_ADMIN)) {
                sender.sendMessage(plugin.rawMessage("no-permission",
                        "&cYou do not have permission to do that."));
                return true;
            }
            plugin.reload();
            sender.sendMessage(plugin.rawMessage("reloaded",
                    "&aFlyPlugin configuration reloaded."));
            return true;
        }

        if (args.length > 2) {
            plugin.sendUsage(sender);
            return true;
        }

        String first = args.length >= 1 ? FlyPlugin.normalise(args[0]) : "";
        String second = args.length >= 2 ? FlyPlugin.normalise(args[1]) : "";

        // ---- resolve the target ------------------------------------------
        Player target = null;
        Boolean desired = null;

        if (args.length == 0) {
            // /fly
            if (!(sender instanceof Player)) {
                sender.sendMessage(plugin.rawMessage("players-only",
                        "&cOnly a player can use this command without arguments."));
                plugin.sendUsage(sender);
                return true;
            }
            target = (Player) sender;

        } else if (MODES.contains(first)) {
            // /fly on|off
            if (!(sender instanceof Player)) {
                sender.sendMessage(plugin.rawMessage("players-only",
                        "&cOnly a player can use this command without arguments."));
                plugin.sendUsage(sender);
                return true;
            }
            target = (Player) sender;
            desired = first.equals("on");

        } else {
            // /fly <player> [on|off]
            if (second.isEmpty() && args.length == 2) {
                // second was provided but blank
                plugin.sendUsage(sender);
                return true;
            }
            if (!second.isEmpty() && !MODES.contains(second)) {
                plugin.sendUsage(sender);
                return true;
            }

            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(plugin.message("player-not-found",
                        "&cPlayer &f%player%&c was never seen on this server.", args[0]));
                return true;
            }
            desired = second.isEmpty() ? null : second.equals("on");
        }

        // ---- permission checks -------------------------------------------
        // fly.admin is a blanket node: it satisfies every granular check below.
        boolean admin = sender.hasPermission(PERM_ADMIN);
        boolean self = sender instanceof Player
                && ((Player) sender).getUniqueId().equals(target.getUniqueId());

        if (!admin) {
            if (self) {
                if (!sender.hasPermission(PERM_SELF)
                        || (desired == null ? !sender.hasPermission(PERM_TOGGLE)
                                            : !hasModePermission(sender, desired))) {
                    sender.sendMessage(plugin.rawMessage("no-permission",
                            "&cYou do not have permission to do that."));
                    return true;
                }
            } else {
                if (!sender.hasPermission(PERM_OTHERS)) {
                    sender.sendMessage(plugin.rawMessage("no-permission",
                            "&cYou do not have permission to do that."));
                    return true;
                }
                // An explicit on/off request still needs the matching granular permission.
                if (desired != null && !hasModePermission(sender, desired)) {
                    sender.sendMessage(plugin.rawMessage("no-permission",
                            "&cYou do not have permission to do that."));
                    return true;
                }
            }
        }

        // ---- apply --------------------------------------------------------
        boolean enable = desired != null ? desired : !plugin.isFlying(target.getUniqueId());
        boolean changed = plugin.setFlying(target, enable);
        String targetName = target.getName() == null ? args[0] : target.getName();

        if (self) {
            if (!changed) {
                sendAlready(sender, enable, targetName);
            } else {
                sender.sendMessage(plugin.message(enable ? "enabled" : "disabled",
                        enable ? "&aFlight &2enabled&a for &f%player%&a."
                               : "&cFlight &4disabled&c for &f%player%&c.",
                        targetName));
            }
            plugin.debug(sender.getName() + " set own flight=" + enable + " (changed=" + changed + ")");
            return true;
        }

        String senderKey;
        String senderFallback;
        if (changed) {
            senderKey = enable ? "target-enabled" : "target-disabled";
            senderFallback = enable ? "&aYou enabled flight for &f%player%&a."
                                    : "&cYou disabled flight for &f%player%&c.";
        } else {
            senderKey = enable ? "already-enabled" : "already-disabled";
            senderFallback = enable ? "&eFlight is already &aenabled&e for &f%player%&e."
                                    : "&eFlight is already &4disabled&e for &f%player%&e.";
        }
        sender.sendMessage(plugin.message(senderKey, senderFallback, targetName));

        // Tell the target what happened, but never send a duplicate line to the sender.
        if (!sender.equals(target)) {
            target.sendMessage(plugin.message(enable ? "enabled" : "disabled",
                    enable ? "&aFlight &2enabled&a for &f%player%&a."
                           : "&cFlight &4disabled&c for &f%player%&c.",
                    targetName));
        }

        plugin.debug(sender.getName() + " set flight=" + enable + " for " + targetName
                + " (changed=" + changed + ")");
        return true;
    }

    private void sendAlready(CommandSender sender, boolean enable, String playerName) {
        sender.sendMessage(plugin.message(enable ? "already-enabled" : "already-disabled",
                enable ? "&eFlight is already &aenabled&e for &f%player%&e."
                       : "&eFlight is already &4disabled&e for &f%player%&e.",
                playerName));
    }

    private static boolean hasModePermission(CommandSender sender, boolean enable) {
        return sender.hasPermission(enable ? PERM_ON : PERM_OFF);
    }

    /* ------------------------------------------------------------------ */
    /*  Tab completion                                                     */
    /* ------------------------------------------------------------------ */

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();

        if (args.length == 1) {
            String prefix = FlyPlugin.normalise(args[0]);

            if (sender.hasPermission(PERM_ADMIN) && "reload".startsWith(prefix)) {
                out.add("reload");
            }
            if (sender.hasPermission(PERM_ON) && "on".startsWith(prefix)) {
                out.add("on");
            }
            if (sender.hasPermission(PERM_OFF) && "off".startsWith(prefix)) {
                out.add("off");
            }
            if (sender.hasPermission(PERM_OTHERS)) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (FlyPlugin.normalise(online.getName()).startsWith(prefix)) {
                        out.add(online.getName());
                    }
                }
                if ("reload".startsWith(prefix) && !sender.hasPermission(PERM_ADMIN)
                        && out.contains("reload")) {
                    out.remove("reload");
                }
            }
            return out;
        }

        if (args.length == 2 && sender.hasPermission(PERM_OTHERS)) {
            // Only offer on/off when the first argument was a player name.
            String first = FlyPlugin.normalise(args[0]);
            if (MODES.contains(first) || first.isEmpty()) {
                return Collections.emptyList();
            }
            String prefix = FlyPlugin.normalise(args[1]);
            for (String mode : MODES) {
                if (mode.startsWith(prefix)) {
                    out.add(mode);
                }
            }
            return out;
        }

        return Collections.emptyList();
    }
}
