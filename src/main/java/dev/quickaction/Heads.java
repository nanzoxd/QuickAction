package dev.quickaction;

import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.object.ObjectContents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Optional;
import java.util.UUID;

/**
 * Inline player-head icons (same approach as ReliqueSmpStats' Ui.inlineHead).
 * Online players: their live signed skin (works with SkinsRestorer / cracked).
 * Offline players: SkinsRestorer's stored skin if present, else name only (client looks it up).
 * Adventure renamed the "profile property" factory between versions, so it is found by shape.
 */
final class Heads {
    private static Method propFactory, builderProp;

    static {
        try {
            Class<?> pc = Class.forName("net.kyori.adventure.text.object.PlayerHeadObjectContents$ProfileProperty");
            Class<?> phc = Class.forName("net.kyori.adventure.text.object.PlayerHeadObjectContents");
            Class<?> bc = Class.forName("net.kyori.adventure.text.object.PlayerHeadObjectContents$Builder");
            for (Class<?> c : new Class<?>[]{pc, phc})
                for (Method m : c.getMethods())
                    if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == pc
                            && m.getParameterCount() >= 2 && m.getParameterTypes()[0] == String.class
                            && (propFactory == null || m.getParameterCount() == 3)) propFactory = m;
            for (Method m : bc.getMethods())
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == pc) { builderProp = m; break; }
        } catch (Throwable t) {
            propFactory = null; builderProp = null;
        }
    }

    private Heads() {}

    /** Head from a base64 "textures" value (minecraft-heads.com "Value"). */
    static Component fromTextures(String value, String signature) {
        try {
            var b = ObjectContents.playerHead();
            addProp(b, value, signature);
            return Component.object(b.build());
        } catch (Throwable t) {
            return Component.empty();
        }
    }

    private static boolean addProp(Object builder, String value, String sig) throws Exception {
        if (propFactory == null || builderProp == null || value == null) return false;
        Object prop = propFactory.getParameterCount() >= 3
                ? propFactory.invoke(null, "textures", value, sig)
                : propFactory.invoke(null, "textures", value);
        builderProp.invoke(builder, prop);
        return true;
    }

    /** Head icon for a player (online or offline). */
    static Component head(UUID uuid, String name) {
        try {
            String value = null, sig = null;
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) {
                for (ProfileProperty pp : online.getPlayerProfile().getProperties())
                    if ("textures".equals(pp.getName())) { value = pp.getValue(); sig = pp.getSignature(); break; }
            }
            if (value == null) {
                String[] sr = srTextures(uuid);
                if (sr != null) { value = sr[0]; sig = sr[1]; }
            }
            var b = ObjectContents.playerHead().name(name);
            if (value != null && addProp(b, value, sig)) b.id(uuid);
            return Component.object(b.build());
        } catch (Throwable t) {
            return Component.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private static String[] srTextures(UUID uuid) {
        if (!Bukkit.getPluginManager().isPluginEnabled("SkinsRestorer")) return null;
        try {
            Class<?> provider = Class.forName("net.skinsrestorer.api.SkinsRestorerProvider");
            Class<?> api = Class.forName("net.skinsrestorer.api.SkinsRestorer");
            Class<?> storage = Class.forName("net.skinsrestorer.api.storage.PlayerStorage");
            Class<?> prop = Class.forName("net.skinsrestorer.api.property.SkinProperty");
            Object a = provider.getMethod("get").invoke(null);
            Object st = api.getMethod("getPlayerStorage").invoke(a);
            Optional<Object> skin = (Optional<Object>) storage.getMethod("getSkinOfPlayer", UUID.class).invoke(st, uuid);
            if (skin == null || skin.isEmpty()) return null;
            String v = (String) prop.getMethod("getValue").invoke(skin.get());
            String s = (String) prop.getMethod("getSignature").invoke(skin.get());
            return v == null || v.isEmpty() ? null : new String[]{v, s};
        } catch (Throwable t) {
            return null;
        }
    }
}
