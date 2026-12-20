package dev.quickaction;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public class QuickActionPlugin extends JavaPlugin implements Listener {

    private static QuickActionPlugin instance;
    private File seenFile;
    private YamlConfiguration seen;

    static QuickActionPlugin get() { return instance; }

    @Override
    public void onEnable() {
        instance = this;
        MenuBuilder.buildDialogs();
        MenuBuilder.mainDialog = RegistryAccess.registryAccess().getRegistry(RegistryKey.DIALOG)
                .get(QuickActionBootstrap.MAIN_KEY);
        seenFile = new File(getDataFolder(), "seen.yml");
        seen = YamlConfiguration.loadConfiguration(seenFile);
        getServer().getPluginManager().registerEvents(this, this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(StaffCommands.build(this).build(), "Quick menu and staff commands", List.of("qm", "qa", "quickmenu")));
        getLogger().info("QuickAction ready. Press your Quick Actions key in-game.");
    }

    /** Re-reads config.yml. Rebuilds rules/pages/textures/menu-key dialogs and join settings.
     *  The main menu is registered at startup and still needs a restart. */
    void reloadAll() {
        File f = new File(getDataFolder(), "config.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
        MenuBuilder.loadParts(new MenuBuilder(cfg), cfg);
        MenuBuilder.buildDialogs();
        reloadConfig();
    }

    private Dialog resolve(String id) {
        return switch (id.toLowerCase()) {
            case "main" -> MenuBuilder.mainDialog;
            case "rules" -> MenuBuilder.rulesDialog;
            case "menukey" -> MenuBuilder.keyDialog;
            case "textures" -> MenuBuilder.texturesDialog;
            default -> MenuBuilder.pages.get(id);
        };
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        FileConfiguration c = getConfig();
        if (!c.getBoolean("join.enabled", true)) return;
        Player p = e.getPlayer();
        boolean once = c.getString("join.mode", "once").equalsIgnoreCase("once");
        String key = "seen.v" + c.getInt("join.version", 1) + "." + p.getUniqueId();
        if (once && seen.getBoolean(key)) return;
        Dialog d = resolve(c.getString("join.page", "season2"));
        if (d == null) return;
        getServer().getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            p.showDialog(d);
            if (once) {
                seen.set(key, true);
                try { seen.save(seenFile); } catch (IOException ex) { getLogger().warning("seen.yml: " + ex); }
            }
        }, c.getLong("join.delay-ticks", 40L));
    }
}
