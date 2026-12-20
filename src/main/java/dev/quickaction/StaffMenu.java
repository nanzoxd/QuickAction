package dev.quickaction;

import dev.quickaction.StaffService.Member;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Method;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The Staff dialog: online staff on top, then offline staff, each with head, playtime and last seen. */
final class StaffMenu {
    private static final TextColor GREEN = TextColor.fromHexString("#7dff9a");
    private static final TextColor GRAY = TextColor.fromHexString("#cccccc");
    private static final TextColor LIGHT = TextColor.fromHexString("#e5e5e5");
    private static final TextColor DIM = TextColor.fromHexString("#8a8a8a");
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());

    private StaffMenu() {}

    static void open(QuickActionPlugin pl, Player viewer) {
        StaffService s = new StaffService(pl);
        s.lpMembers().whenComplete((map, ex) -> Bukkit.getScheduler().runTask(pl, () -> {
            if (!viewer.isOnline()) return;
            viewer.showDialog(build(pl, s, s.collect(map == null ? Map.of() : map)));
        }));
    }

    private static Component t(String s, TextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    static Dialog build(QuickActionPlugin pl, StaffService s, List<Member> members) {
        MenuBuilder mb = new MenuBuilder(pl.getConfig());
        int width = pl.getConfig().getInt("staff.width", 320);
        long online = members.stream().filter(Member::online).count();
        List<DialogBody> body = new ArrayList<>();

        body.add(DialogBody.plainMessage(Component.join(JoinConfiguration.newlines(),
                t(online + " online", GREEN).append(t("  ·  ", DIM)).append(t((members.size() - online) + " offline", GRAY))), width));

        if (members.isEmpty()) {
            body.add(DialogBody.plainMessage(t("No staff found.", GRAY), width));
        } else {
            List<Component> on = new ArrayList<>(), off = new ArrayList<>();
            for (Member m : members) (m.online() ? on : off).add(row(s, m));
            if (!on.isEmpty()) body.add(section("ONLINE", GREEN, on, width));
            if (!off.isEmpty()) body.add(section("OFFLINE", GRAY, off, width));
        }

        DialogBase base = DialogBase.builder(mb.title(pl.getConfig().getString("staff.title", "Staff")))
                .canCloseWithEscape(true).body(body).build();
        ActionButton refresh = ActionButton.builder(t("Refresh", TextColor.fromHexString("#aeeafc"))).width(200)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) Bukkit.getScheduler().runTask(pl, () -> open(pl, p));
                }, MenuBuilder.CB)).build();
        ActionButton back = ActionButton.builder(t("\u00AB Back", TextColor.fromHexString("#e5e5e5"))).width(200)
                .action(DialogAction.customClick((v, a) -> {
                    if (MenuBuilder.mainDialog != null) a.showDialog(MenuBuilder.mainDialog);
                }, MenuBuilder.CB)).build();
        return Dialog.create(f -> f.empty().base(base).type(DialogType.multiAction(List.of(refresh), back, 1)));
    }

    private static DialogBody section(String title, TextColor c, List<Component> rows, int width) {
        List<Component> lines = new ArrayList<>();
        lines.add(t(title, c).decorate(TextDecoration.BOLD));
        lines.addAll(rows);
        return DialogBody.plainMessage(Component.join(JoinConfiguration.newlines(), lines), width);
    }

    private static Component row(StaffService s, Member m) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(m.uuid());
        Component l1 = Component.textOfChildren(Heads.head(m.uuid(), m.name()), Component.text(" "),
                t("[" + m.rank().label() + "] ", m.rank().color()).decorate(TextDecoration.BOLD),
                t(m.name(), LIGHT));
        Component status = m.online()
                ? t("\u25CF Online now", GREEN)
                : t("\u25CB Last seen " + ago(op.getLastPlayed()), GRAY);
        Component l2 = Component.textOfChildren(Component.text("    "), status,
                t(" · ", DIM), t("Playtime " + playtime(s, op), GRAY));
        if (m.online()) return Component.join(JoinConfiguration.newlines(), l1, l2);
        Component l3 = Component.textOfChildren(Component.text("    "),
                t(op.getLastPlayed() > 0 ? DATE.format(Instant.ofEpochMilli(op.getLastPlayed())) : "N/A", DIM));
        return Component.join(JoinConfiguration.newlines(), l1, l2, l3);
    }

    static String ago(long ms) {
        if (ms <= 0) return "never";
        long sec = Math.max(0, (System.currentTimeMillis() - ms) / 1000);
        if (sec < 60) return "just now";
        if (sec < 3600) return (sec / 60) + "m ago";
        if (sec < 86400) return (sec / 3600) + "h ago";
        return (sec / 86400) + "d ago";
    }

    /** Relique stats playtime (PlaceholderAPI) if configured and available, else the Minecraft stats file. */
    private static String playtime(StaffService s, OfflinePlayer op) {
        String ph = s.cfg.getString("staff.playtime-placeholder", "");
        if (!ph.isBlank() && Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                Method m = Class.forName("me.clip.placeholderapi.PlaceholderAPI")
                        .getMethod("setPlaceholders", OfflinePlayer.class, String.class);
                String r = (String) m.invoke(null, op, ph);
                if (r != null && !r.equals(ph) && !r.contains("%") && !r.equalsIgnoreCase("N/A")) return r;
            } catch (Throwable ignored) { }
        }
        long sec = statSeconds(op.getUniqueId());
        return sec < 0 ? "N/A" : (sec / 3600) + "h " + String.format("%02d", (sec % 3600) / 60) + "m";
    }

    /** Reads play time from world/stats/<uuid>.json (works for offline players, any version). */
    private static long statSeconds(UUID id) {
        try {
            File f = new File(Bukkit.getWorlds().get(0).getWorldFolder(), "stats/" + id + ".json");
            if (!f.exists()) return -1;
            try (FileReader r = new FileReader(f)) {
                var custom = com.google.gson.JsonParser.parseReader(r).getAsJsonObject()
                        .getAsJsonObject("stats").getAsJsonObject("minecraft:custom");
                var v = custom.has("minecraft:play_time") ? custom.get("minecraft:play_time")
                        : custom.get("minecraft:play_one_minute");
                return v == null ? -1 : v.getAsLong() / 20;
            }
        } catch (Throwable t) {
            return -1;
        }
    }
}
