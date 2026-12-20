package dev.quickaction;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /quickaction                      open the menu
 * /quickaction staff                open the staff list
 * /quickaction reload               reload config (not the main menu; that needs a restart)
 * /quickaction staff add <group>             use an existing LuckPerms group as a staff rank (e.g. admin)
 * /quickaction staff remove <group>          stop showing that group
 * /quickaction staff add <player> <rank>     give a player that rank (LuckPerms group / permission)
 * /quickaction staff remove <player> <rank>
 * /quickaction staff setup          create the rank groups + permissions in LuckPerms
 * Management needs the permission quickaction.staff.manage (ops have it by default).
 */
final class StaffCommands {
    private static final String MANAGE = "quickaction.staff.manage";

    private StaffCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> build(QuickActionPlugin pl) {
        var rankArg = Commands.argument("rank", StringArgumentType.word()).suggests((ctx, b) -> {
            new StaffService(pl).ranks.forEach(r -> b.suggest(r.key()));
            return b.buildFuture();
        });
        return Commands.literal("quickaction")
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player p && MenuBuilder.mainDialog != null)
                        p.showDialog(MenuBuilder.mainDialog);
                    return 1;
                })
                .then(Commands.literal("reload").requires(s -> s.getSender().hasPermission(MANAGE))
                        .executes(ctx -> {
                            CommandSender sender = ctx.getSource().getSender();
                            try {
                                pl.reloadAll();
                                say(sender, "QuickAction reloaded (rules, pages, textures, menu key, join). "
                                        + "Main menu buttons need a server restart.", "#7dff9a");
                            } catch (Throwable t) {
                                say(sender, "Reload failed, old menus kept: " + t.getMessage(), "#ff7b7b");
                                pl.getLogger().warning("Reload failed: " + t);
                            }
                            return 1;
                        }))
                .then(Commands.literal("staff")
                        .executes(ctx -> {
                            if (ctx.getSource().getSender() instanceof Player p) StaffMenu.open(pl, p);
                            return 1;
                        })
                        .then(Commands.literal("add").requires(s -> s.getSender().hasPermission(MANAGE))
                                .then(Commands.argument("player", StringArgumentType.word()).suggests(groupSuggest(pl))
                                        .executes(ctx -> addRank(pl, ctx))
                                        .then(rankArg.executes(ctx -> change(pl, ctx, true)))))
                        .then(Commands.literal("remove").requires(s -> s.getSender().hasPermission(MANAGE))
                                .then(Commands.argument("player", StringArgumentType.word()).suggests(groupSuggest(pl))
                                        .executes(ctx -> removeRank(pl, ctx))
                                        .then(rankArg.executes(ctx -> change(pl, ctx, false)))))
                        .then(Commands.literal("setup").requires(s -> s.getSender().hasPermission(MANAGE))
                                .executes(ctx -> setup(pl, ctx.getSource().getSender()))));
    }

    private static com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> groupSuggest(QuickActionPlugin pl) {
        return (ctx, b) -> {
            try {
                if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) LpHook.groups().forEach(b::suggest);
            } catch (Throwable ignored) { }
            return b.buildFuture();
        };
    }

    private static final String[] COLORS = {"#ff7b7b", "#78ddfa", "#ffafaf", "#aeeafc", "#93e3fb", "#ffbebe"};

    /** /qm staff add <group>: make an existing LuckPerms group a staff rank (saved to config.yml). */
    private static int addRank(QuickActionPlugin pl, CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (needLp(sender)) return 0;
        String g = StringArgumentType.getString(ctx, "player").toLowerCase();
        StaffService s = new StaffService(pl);
        if (s.rank(g) != null) { say(sender, g + " is already a staff rank.", "#ffafaf"); return 0; }
        try {
            if (!LpHook.groupExists(g)) {
                say(sender, "No LuckPerms group named " + g + ". Create it with /lp creategroup " + g, "#ffafaf");
                return 0;
            }
            String base = "staff.ranks." + g;
            pl.getConfig().set(base + ".label", Character.toUpperCase(g.charAt(0)) + g.substring(1));
            pl.getConfig().set(base + ".color", COLORS[s.ranks.size() % COLORS.length]);
            pl.getConfig().set(base + ".group", g);
            pl.getConfig().set(base + ".permission", "quickaction.staff." + g);
            pl.getConfig().set(base + ".weight", LpHook.weight(g));
            pl.saveConfig();
            say(sender, "Added " + g + " as a staff rank. Everyone in that LuckPerms group now shows in the Staff menu.", "#93e3fb");
            return 1;
        } catch (Throwable t) {
            say(sender, "LuckPerms error: " + t.getMessage(), "#ffafaf");
            return 0;
        }
    }

    /** /qm staff remove <group>: stop showing a group in the staff menu (the LuckPerms group is untouched). */
    private static int removeRank(QuickActionPlugin pl, CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        String g = StringArgumentType.getString(ctx, "player");
        StaffService.Rank r = new StaffService(pl).rank(g);
        if (r == null) { say(sender, g + " is not a staff rank.", "#ffafaf"); return 0; }
        pl.getConfig().set("staff.ranks." + r.key(), null);
        pl.saveConfig();
        say(sender, "Removed " + r.label() + " from the staff menu (the LuckPerms group is unchanged).", "#93e3fb");
        return 1;
    }

    private static void say(CommandSender to, String msg, String hex) {
        to.sendMessage(Component.text(msg, TextColor.fromHexString(hex)));
    }

    private static boolean needLp(CommandSender to) {
        if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) return false;
        say(to, "LuckPerms is not installed.", "#ffafaf");
        return true;
    }

    private static int change(QuickActionPlugin pl, CommandContext<CommandSourceStack> ctx, boolean add) {
        CommandSender sender = ctx.getSource().getSender();
        if (needLp(sender)) return 0;
        StaffService s = new StaffService(pl);
        String name = StringArgumentType.getString(ctx, "player");
        StaffService.Rank r = s.rank(StringArgumentType.getString(ctx, "rank"));
        if (r == null) { say(sender, "Unknown rank. Ranks are set under staff.ranks in config.yml.", "#ffafaf"); return 0; }
        String cmd = s.byPermission
                ? "lp user " + name + " permission " + (add ? "set " : "unset ") + r.permission() + (add ? " true" : "")
                : "lp user " + name + " parent " + (add ? "add " : "remove ") + r.group();
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        say(sender, (add ? "Added " : "Removed ") + name + (add ? " to " : " from ") + r.label() + ".", "#93e3fb");
        return 1;
    }

    private static int setup(QuickActionPlugin pl, CommandSender sender) {
        if (needLp(sender)) return 0;
        StaffService s = new StaffService(pl);
        var console = Bukkit.getConsoleSender();
        for (StaffService.Rank r : s.ranks) {
            Bukkit.dispatchCommand(console, "lp creategroup " + r.group());
            Bukkit.dispatchCommand(console, "lp group " + r.group() + " setweight " + r.weight());
            Bukkit.dispatchCommand(console, "lp group " + r.group() + " permission set " + r.permission() + " true");
        }
        say(sender, "Created/updated " + s.ranks.size() + " staff group(s) in LuckPerms.", "#93e3fb");
        return 1;
    }
}
