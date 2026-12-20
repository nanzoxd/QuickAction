package dev.quickaction;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.data.dialog.DialogRegistryEntry;
import io.papermc.paper.registry.event.RegistryEvents;
import io.papermc.paper.registry.keys.DialogKeys;
import io.papermc.paper.registry.tag.TagKey;
import io.papermc.paper.registry.TypedKey;
import net.kyori.adventure.key.Key;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.List;

@SuppressWarnings("UnstableApiUsage")
public class QuickActionBootstrap implements PluginBootstrap {

    public static final Key MAIN_KEY = Key.key("quickaction:main");

    @Override
    public void bootstrap(BootstrapContext context) {
        File dir = context.getDataDirectory().toFile();
        File file = new File(dir, "config.yml");
        try {
            if (!file.exists()) {
                dir.mkdirs();
                try (var in = getClass().getResourceAsStream("/config.yml")) {
                    Files.copy(in, file.toPath());
                }
            }
        } catch (Exception e) {
            context.getLogger().error("Could not save config.yml", e);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        MenuBuilder mb = new MenuBuilder(cfg);

        // Texture sub-menu (opened by callback, not registered in registry)
        var tex = mb.textures();
        MenuBuilder.texturesDialog = Dialog.create(f -> f.empty().base(tex.base()).type(tex.type()));

        var rl = mb.rules();
        MenuBuilder.rulesDialog = Dialog.create(f -> f.empty().base(rl.base()).type(rl.type()));

        var pg = cfg.getConfigurationSection("pages");
        if (pg != null) for (String id : pg.getKeys(false)) {
            var pp = mb.page("pages." + id);
            MenuBuilder.pages.put(id, Dialog.create(f -> f.empty().base(pp.base()).type(pp.type())));
        }

        var kd = mb.menuKey();
        MenuBuilder.keyDialog = Dialog.create(f -> f.empty().base(kd.base()).type(kd.type()));

        // Main menu -> registered dialog
        var main = mb.main();
        context.getLifecycleManager().registerEventHandler(RegistryEvents.DIALOG.compose().newHandler(e ->
                e.registry().register(DialogKeys.create(MAIN_KEY),
                        b -> b.base(main.base()).type(main.type()))));

        // Put it on the Quick Actions key
        boolean pauseOn = cfg.getBoolean("pause-button.enabled", true);
        TagKey<Dialog> pause = TagKey.create(RegistryKey.DIALOG, Key.key("minecraft:pause_screen_additions"));
        TagKey<Dialog> quick = TagKey.create(RegistryKey.DIALOG, Key.key("minecraft:quick_actions"));
        context.getLifecycleManager().registerEventHandler(
                LifecycleEvents.TAGS.postFlatten(RegistryKey.DIALOG), e ->
                        {
                            var tk = List.of(TypedKey.create(RegistryKey.DIALOG, MAIN_KEY));
                            e.registrar().addToTag(quick, tk);
                            if (pauseOn) e.registrar().addToTag(pause, tk);
                        });
    }
}
