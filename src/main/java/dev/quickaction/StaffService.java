package dev.quickaction;

import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Works out who is staff, from LuckPerms groups (automatic) or from a permission node. */
final class StaffService {

    record Rank(String key, String label, TextColor color, String group, String permission, int weight) {}
    record Member(UUID uuid, String name, Rank rank, boolean online) {}

    final FileConfiguration cfg;
    final List<Rank> ranks = new ArrayList<>();
    final boolean byPermission;

    StaffService(QuickActionPlugin plugin) {
        cfg = plugin.getConfig();
        byPermission = cfg.getString("staff.mode", "groups").equalsIgnoreCase("permission");
        ConfigurationSection rs = cfg.getConfigurationSection("staff.ranks");
        if (rs == null) return;
        for (String k : rs.getKeys(false)) {
            ConfigurationSection r = rs.getConfigurationSection(k);
            if (r == null) continue;
            TextColor c = TextColor.fromHexString(r.getString("color", "#78ddfa"));
            if (c == null) c = TextColor.fromHexString("#78ddfa");
            ranks.add(new Rank(k, r.getString("label", k), c, r.getString("group", k),
                    r.getString("permission", "quickaction.staff." + k), r.getInt("weight", 0)));
        }
        ranks.sort(Comparator.comparingInt(Rank::weight).reversed());
    }

    Rank rank(String key) {
        for (Rank r : ranks) if (r.key().equalsIgnoreCase(key)) return r;
        return null;
    }

    /** Permission node checked for online players. LuckPerms exposes groups as "group.<name>". */
    String node(Rank r) { return byPermission ? r.permission() : "group." + r.group(); }

    Rank rankOf(Player p) {
        for (Rank r : ranks) if (p.hasPermission(node(r))) return r;
        return null;
    }

    /** Offline staff found through the LuckPerms API (empty without LuckPerms). */
    @SuppressWarnings("unchecked")
    CompletableFuture<Map<UUID, Rank>> lpMembers() {
        Map<UUID, Rank> out = new LinkedHashMap<>();
        if (!cfg.getBoolean("staff.show-offline", true)
                || !Bukkit.getPluginManager().isPluginEnabled("LuckPerms"))
            return CompletableFuture.completedFuture(out);
        List<CompletableFuture<Set<UUID>>> fs = new ArrayList<>();
        for (Rank r : ranks) {
            CompletableFuture<Set<UUID>> f;
            try {
                f = LpHook.members(byPermission, r.group(), r.permission());
            } catch (Throwable t) {
                f = CompletableFuture.completedFuture(Set.of());
            }
            fs.add(f.exceptionally(t -> Set.of()));
        }
        return CompletableFuture.allOf(fs.toArray(new CompletableFuture[0])).handle((v, t) -> {
            for (int i = 0; i < ranks.size(); i++)
                for (UUID u : fs.get(i).join()) out.putIfAbsent(u, ranks.get(i));
            return out;
        });
    }

    /** Main thread: online staff first, then offline staff (most recently seen first). */
    List<Member> collect(Map<UUID, Rank> lp) {
        List<Member> on = new ArrayList<>(), off = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Rank r = rankOf(p);
            if (r != null) { on.add(new Member(p.getUniqueId(), p.getName(), r, true)); seen.add(p.getUniqueId()); }
        }
        for (var e : lp.entrySet()) {
            if (seen.contains(e.getKey())) continue;
            String n = Bukkit.getOfflinePlayer(e.getKey()).getName();
            if (n != null) off.add(new Member(e.getKey(), n, e.getValue(), false));
        }
        on.sort(Comparator.comparingInt((Member m) -> ranks.indexOf(m.rank())).thenComparing(Member::name, String.CASE_INSENSITIVE_ORDER));
        off.sort(Comparator.comparingLong((Member m) -> -Bukkit.getOfflinePlayer(m.uuid()).getLastPlayed()));
        int max = cfg.getInt("staff.max-offline", 15);
        if (off.size() > max) off = new ArrayList<>(off.subList(0, max));
        List<Member> all = new ArrayList<>(on);
        all.addAll(off);
        return all;
    }
}
