package dev.quickaction;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public final class MenuBuilder {

    public record Parts(DialogBase base, DialogType type) {}

    /** Sub-menu dialog, set after bootstrap. */
    public static Dialog texturesDialog;
    /** Main dialog, used by the Back button. */
    public static Dialog mainDialog;
    /** Rules dialog. */
    public static Dialog rulesDialog;
    /** Menu key help dialog. */
    public static Dialog keyDialog;
    /** Extra info pages from config 'pages:' (id -> dialog). */
    public static final java.util.Map<String, Dialog> pages = new java.util.HashMap<>();

    /** Definitions stored during bootstrap, turned into Dialogs in onEnable. */
    static Parts texturesParts, keyParts;
    /** Builder kept from bootstrap; rules dialogs are built in onEnable (they use item bodies). */
    static MenuBuilder current;
    static final List<Parts> ruleSectionParts = new ArrayList<>();
    /** One dialog per rules topic, same order as the config. */
    public static final List<Dialog> ruleSections = new ArrayList<>();
    static final java.util.Map<String, Parts> pageParts = new java.util.LinkedHashMap<>();

    /** Reads the sub-menu definitions from config (safe during bootstrap and on reload). */
    static void loadParts(MenuBuilder mb, ConfigurationSection cfg) {
        texturesParts = mb.textures();
        current = mb;
        pageParts.clear();
        ConfigurationSection pg = cfg.getConfigurationSection("pages");
        if (pg != null) for (String id : pg.getKeys(false)) pageParts.put(id, mb.page("pages." + id));
        keyParts = mb.menuKey();
    }

    /** Must run after the dialog registry exists (onEnable or later). */
    static void buildDialogs() {
        if (texturesParts != null) texturesDialog = Dialog.create(f -> f.empty().base(texturesParts.base()).type(texturesParts.type()));
        if (current != null) {
            Parts idx = current.rules();   // also fills ruleSectionParts
            rulesDialog = Dialog.create(f -> f.empty().base(idx.base()).type(idx.type()));
            ruleSections.clear();
            for (Parts sp : new ArrayList<>(ruleSectionParts))
                ruleSections.add(Dialog.create(f -> f.empty().base(sp.base()).type(sp.type())));
        }
        if (keyParts != null) keyDialog = Dialog.create(f -> f.empty().base(keyParts.base()).type(keyParts.type()));
        pages.clear();
        pageParts.forEach((id, pt) -> pages.put(id, Dialog.create(f -> f.empty().base(pt.base()).type(pt.type()))));
    }

    /** Click callbacks that never run out (default is 1 use / 12 hours). */
    static final net.kyori.adventure.text.event.ClickCallback.Options CB =
            net.kyori.adventure.text.event.ClickCallback.Options.builder()
                    .uses(net.kyori.adventure.text.event.ClickCallback.UNLIMITED_USES)
                    .lifetime(java.time.Duration.ofDays(3650)).build();

    private final FileConfiguration cfg;

    public MenuBuilder(FileConfiguration cfg) { this.cfg = cfg; }

    private TextColor color(String name, String fallback) {
        String v = cfg.getString("colors." + name, fallback);
        TextColor c = TextColor.fromHexString(v);
        return c != null ? c : TextColor.fromHexString(fallback);
    }

    private Component icon(String spec) {
        if (spec == null || spec.isBlank()) return Component.empty();
        try {
            int i = spec.indexOf(':');
            if (i < 0) return Component.empty();
            String kind = spec.substring(0, i).toLowerCase();
            String val = spec.substring(i + 1).trim();
            return switch (kind) {
                case "head" -> Heads.fromTextures(val, null);
                case "player" -> Component.object(ObjectContents.playerHead().name(val).build());
                case "item" -> Component.object(ObjectContents.sprite(
                        Key.key("minecraft:items"), Key.key("minecraft:item/" + val)));
                case "block" -> Component.object(ObjectContents.sprite(
                        Key.key("minecraft:blocks"), Key.key("minecraft:block/" + val)));
                case "gui" -> Component.object(ObjectContents.sprite(
                        Key.key("minecraft:gui"), Key.key(val.contains(":") ? val : "minecraft:" + val)));
                default -> Component.empty();
            };
        } catch (Exception e) {
            return Component.empty();
        }
    }

    private Component label(String icon, String text, TextColor c) {
        Component ic = icon(icon);
        Component t = Component.text(text, c).decoration(TextDecoration.ITALIC, false);
        return ic == Component.empty() ? t : Component.text().append(ic).append(Component.space()).append(t).build();
    }

    /** MAIN MENU (registered as a quick action dialog). */
    public Parts main() {
        ConfigurationSection m = cfg.getConfigurationSection("main-menu");
        int width = m.getInt("button-width", 150);
        List<ActionButton> buttons = new ArrayList<>();
        ConfigurationSection bs = m.getConfigurationSection("buttons");
        if (bs != null) {
            for (String id : bs.getKeys(false)) {
                ConfigurationSection b = bs.getConfigurationSection(id);
                if (b == null) continue;
                TextColor c = color(b.getString("color", "button"), "#93e3fb");
                Component lbl = label(b.getString("icon"), b.getString("label", id), c);
                String type = b.getString("type", "command").toLowerCase();
                String value = b.getString("value", "");
                DialogAction action = switch (type) {
                    case "link" -> DialogAction.staticAction(ClickEvent.openUrl(URI.create(value).toString()));
                    case "menukey" -> DialogAction.customClick((view, audience) -> {
                        if (keyDialog != null) audience.showDialog(keyDialog);
                    }, CB);
                    case "staff" -> DialogAction.customClick((view, audience) -> {
                        if (audience instanceof org.bukkit.entity.Player pl && QuickActionPlugin.get() != null)
                            org.bukkit.Bukkit.getScheduler().runTask(QuickActionPlugin.get(), () -> StaffMenu.open(QuickActionPlugin.get(), pl));
                    }, CB);
                    case "page" -> DialogAction.customClick((view, audience) -> {
                        Dialog d = pages.get(value);
                        if (d != null) audience.showDialog(d);
                    }, CB);
                    case "rules" -> DialogAction.customClick((view, audience) -> {
                        if (rulesDialog != null) audience.showDialog(rulesDialog);
                    }, CB);
                    case "textures" -> DialogAction.customClick((view, audience) -> {
                        if (texturesDialog != null) audience.showDialog(texturesDialog);
                    }, CB);
                    default -> DialogAction.staticAction(ClickEvent.runCommand(
                            value.startsWith("/") ? value.substring(1) : value));
                };
                buttons.add(ActionButton.builder(lbl).width(width).action(action).build());
            }
        }
        ActionButton close = ActionButton.builder(
                Component.text("Close", color("close", "#ffbebe"))).width(width).build();
        Component pause = cfg.getBoolean("pause-button.enabled", true)
                ? title(cfg.getString("pause-button.text", "Relique")) : null;
        return new Parts(base(m.getString("title", "Quick Action"), m.getString("subtitle", ""), pause),
                DialogType.multiAction(buttons, close, m.getInt("columns", 2)));
    }

    /** TEXTURE PACK MENU (built from config, one button per link). */
    public Parts textures() {
        ConfigurationSection t = cfg.getConfigurationSection("texturepacks");
        int width = t.getInt("button-width", 200);
        List<ActionButton> buttons = new ArrayList<>();
        ConfigurationSection ps = t.getConfigurationSection("packs");
        if (ps != null) {
            for (String id : ps.getKeys(false)) {
                ConfigurationSection p = ps.getConfigurationSection(id);
                if (p == null || p.getString("url") == null) continue;
                buttons.add(ActionButton.builder(label(p.getString("icon"),
                                p.getString("label", id), color("link", "#ffafaf")))
                        .width(width)
                        .action(DialogAction.staticAction(ClickEvent.openUrl(p.getString("url"))))
                        .build());
            }
        }
        ActionButton back = ActionButton.builder(Component.text("« Back", color("back", "#e5e5e5")))
                .width(width)
                .action(DialogAction.customClick((view, audience) -> {
                    if (mainDialog != null) audience.showDialog(mainDialog);
                }, CB))
                .build();
        return new Parts(base(t.getString("title", "Texture Packs"), t.getString("subtitle", "")),
                DialogType.multiAction(buttons, back, t.getInt("columns", 1)));
    }

    private DialogBase base(String title, String subtitle) { return base(title, subtitle, null); }

    private DialogBase base(String title, String subtitle, Component external) {
        DialogBase.Builder b = DialogBase.builder(title(title)).canCloseWithEscape(true);
        if (external != null) b.externalTitle(external);
        if (!subtitle.isBlank())
            b.body(List.of(DialogBody.plainMessage(Component.text(subtitle, color("subtitle", "#cccccc")))));
        return b.build();
    }

    private static final String SC_IN  = "abcdefghijklmnopqrstuvwxyz";
    private static final String SC_OUT = "\u1D00\u0299\u1D04\u1D05\u1D07\uA730\u0262\u029C\u026A\u1D0A\u1D0B\u029F\u1D0D\u0274\u1D0F\u1D18\u01EB\u0280\uA731\u1D1B\u1D1C\u1D20\u1D21x\u028F\u1D22";

    static String smallCaps(String in) {
        StringBuilder sb = new StringBuilder();
        for (char ch : in.toCharArray()) {
            int i = SC_IN.indexOf(Character.toLowerCase(ch));
            sb.append(i >= 0 ? SC_OUT.charAt(i) : ch);
        }
        return sb.toString();
    }

    /** Gradient + bold + small caps title (all toggled in config "title-style"). */
    Component title(String text) {
        String t = cfg.getBoolean("title-style.small-caps", true) ? smallCaps(text) : text;
        List<String> cols = cfg.getStringList("title-style.gradient");
        if (cols.size() < 2) cols = List.of("#2b6cff", "#aeeafc", "#2b6cff");
        String mm = (cfg.getBoolean("title-style.bold", true) ? "<bold>" : "")
                + "<gradient:" + String.join(":", cols) + ">"
                + MiniMessage.miniMessage().escapeTags(t) + "</gradient>";
        return MiniMessage.miniMessage().deserialize(mm);
    }

    private static final TextColor DIVIDER = TextColor.color(0x55607a);

    private static Component divider() {
        return Component.text("\u2500".repeat(34), DIVIDER);
    }

    private TextColor topicColor(ConfigurationSection t) {
        TextColor c = TextColor.fromHexString(t.getString("color", "#78ddfa"));
        return c != null ? c : TextColor.fromHexString("#78ddfa");
    }

    /** Big item icon for item:/block: icons (null for gui:/head: icons, which stay in the title line). */
    private static org.bukkit.inventory.ItemStack iconItem(String spec) {
        if (spec == null) return null;
        int i = spec.indexOf(':');
        if (i < 0) return null;
        String kind = spec.substring(0, i).toLowerCase();
        if (!kind.equals("item") && !kind.equals("block")) return null;
        org.bukkit.Material m = org.bukkit.Material.matchMaterial(spec.substring(i + 1).trim());
        return (m != null && m.isItem()) ? new org.bukkit.inventory.ItemStack(m) : null;
    }

    /** Topic lines: bullets / numbered / diff, "##" = coloured sub-heading. */
    private Component topicLines(ConfigurationSection t, TextColor c, TextColor textColor) {
        String style = t.getString("style", "bullets");
        boolean numbered = style.equalsIgnoreCase("numbered");
        boolean diff = style.equalsIgnoreCase("diff");
        net.kyori.adventure.text.TextComponent.Builder box = Component.text();
        int n = 0;
        boolean first = true;
        for (String line : t.getStringList("lines")) {
            if (!first) box.appendNewline();
            first = false;
            if (line.startsWith("##")) {
                n = 0;
                box.append(Component.text(line.substring(2).trim(), c).decorate(TextDecoration.BOLD));
            } else if (diff) {
                boolean plus = !line.startsWith("-");
                TextColor dc = plus ? color("plus", "#7dff9a") : color("minus", "#ff7b7b");
                String txt = (line.startsWith("+") || line.startsWith("-")) ? line.substring(1).trim() : line;
                box.append(Component.text((plus ? "+ " : "- ") + txt, dc));
            } else {
                String mark = numbered ? (++n) + ". " : "\u2022 ";
                box.append(Component.text(mark, c)).append(Component.text(line, textColor));
            }
        }
        return box.build();
    }

    private static void showRule(net.kyori.adventure.audience.Audience a, int i) {
        if (i >= 0 && i < ruleSections.size()) a.showDialog(ruleSections.get(i));
    }

    /**
     * RULES: an index of sections (one button per topic) plus one page per section
     * with a big icon, "Section X of N", the rules, and Previous / Next / All Sections buttons.
     * Fills ruleSectionParts. Must be called after the dialog registry exists.
     */
    public Parts rules() {
        ConfigurationSection r = cfg.getConfigurationSection("rules");
        int width = r.getInt("width", 320);
        int btnW = r.getInt("button-width", 300);
        TextColor textColor = color("text", "#e5e5e5");
        TextColor subColor = color("subtitle", "#cccccc");
        String heading = r.getString("title", "Rules");
        List<ConfigurationSection> topics = new ArrayList<>();
        ConfigurationSection ts = r.getConfigurationSection("topics");
        if (ts != null) for (String id : ts.getKeys(false)) {
            ConfigurationSection t = ts.getConfigurationSection(id);
            if (t != null) topics.add(t);
        }
        int total = topics.size();
        ruleSectionParts.clear();

        ActionButton toMain = ActionButton.builder(Component.text("\u00AB Back", color("back", "#e5e5e5")))
                .width(btnW)
                .action(DialogAction.customClick((view, audience) -> {
                    if (mainDialog != null) audience.showDialog(mainDialog);
                }, CB)).build();
        ActionButton toIndex = ActionButton.builder(Component.text("\u2190 All Sections", color("back", "#e5e5e5")))
                .width(btnW)
                .action(DialogAction.customClick((view, audience) -> {
                    if (rulesDialog != null) audience.showDialog(rulesDialog);
                }, CB)).build();

        // ---- index ----
        List<ActionButton> idxButtons = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            ConfigurationSection t = topics.get(i);
            final int at = i;
            idxButtons.add(ActionButton.builder(label(t.getString("icon"),
                            t.getString("title", "Section " + (i + 1)), topicColor(t)))
                    .width(btnW)
                    .action(DialogAction.customClick((view, audience) -> showRule(audience, at), CB))
                    .build());
        }
        List<DialogBody> idxBody = new ArrayList<>();
        String sub = r.getString("subtitle", "");
        Component intro = Component.text()
                .append(sub.isBlank() ? Component.empty() : Component.text(sub, subColor))
                .append(sub.isBlank() ? Component.empty() : Component.newline())
                .append(Component.text(total + (total == 1 ? " section" : " sections"), DIVIDER))
                .build();
        idxBody.add(DialogBody.plainMessage(intro, width));
        idxBody.add(DialogBody.plainMessage(divider(), width));
        DialogBase idxBase = DialogBase.builder(title(heading)).canCloseWithEscape(true).body(idxBody).build();
        Parts index = new Parts(idxBase, idxButtons.isEmpty() ? DialogType.notice(toMain)
                : DialogType.multiAction(idxButtons, toMain, 1));

        // ---- one page per section ----
        for (int i = 0; i < total; i++) {
            ConfigurationSection t = topics.get(i);
            TextColor c = topicColor(t);
            String tTitle = t.getString("title", "Section " + (i + 1));
            List<DialogBody> body = new ArrayList<>();
            org.bukkit.inventory.ItemStack big = iconItem(t.getString("icon"));
            if (big != null)
                body.add(DialogBody.item(big).showDecorations(false).showTooltip(false).width(32).height(32).build());
            Component head = Component.text()
                    .append(Component.text(tTitle, c).decorate(TextDecoration.BOLD))
                    .appendNewline()
                    .append(Component.text("Section " + (i + 1) + " of " + total + " - " + heading, subColor))
                    .build();
            body.add(DialogBody.plainMessage(head, width));
            body.add(DialogBody.plainMessage(divider(), width));
            body.add(DialogBody.plainMessage(topicLines(t, c, textColor), width));

            List<ActionButton> nav = new ArrayList<>();
            boolean hasPrev = i > 0, hasNext = i < total - 1;
            int navW = (hasPrev && hasNext) ? Math.max(100, btnW / 2 - 5) : btnW;
            if (hasPrev) {
                ConfigurationSection pt = topics.get(i - 1);
                final int to = i - 1;
                nav.add(ActionButton.builder(Component.text().append(Component.text("Prev: ", textColor))
                                .append(label(pt.getString("icon"), pt.getString("title", "Previous"), topicColor(pt))).build())
                        .width(navW)
                        .action(DialogAction.customClick((view, audience) -> showRule(audience, to), CB)).build());
            }
            if (hasNext) {
                ConfigurationSection nt = topics.get(i + 1);
                final int to = i + 1;
                nav.add(ActionButton.builder(Component.text().append(Component.text("Next: ", textColor))
                                .append(label(nt.getString("icon"), nt.getString("title", "Next"), topicColor(nt))).build())
                        .width(navW)
                        .action(DialogAction.customClick((view, audience) -> showRule(audience, to), CB)).build());
            }
            DialogBase base = DialogBase.builder(title(heading)).canCloseWithEscape(true).body(body).build();
            ruleSectionParts.add(new Parts(base, nav.isEmpty() ? DialogType.notice(toIndex)
                    : DialogType.multiAction(nav, toIndex, (hasPrev && hasNext) ? 2 : 1)));
        }
        return index;
    }

    /** Generic text page: config section at path (title, subtitle, width, topics). */
    public Parts page(String path) {
        ConfigurationSection r = cfg.getConfigurationSection(path);
        int width = r.getInt("width", 320);
        TextColor textColor = color("text", "#e5e5e5");
        List<DialogBody> body = new ArrayList<>();
        String sub = r.getString("subtitle", "");
        if (!sub.isBlank())
            body.add(DialogBody.plainMessage(Component.text(sub, color("subtitle", "#cccccc")), width));
        ConfigurationSection ts = r.getConfigurationSection("topics");
        if (ts != null) {
            for (String id : ts.getKeys(false)) {
                ConfigurationSection t = ts.getConfigurationSection(id);
                if (t == null) continue;
                TextColor c = TextColor.fromHexString(t.getString("color", "#78ddfa"));
                if (c == null) c = TextColor.fromHexString("#78ddfa");
                boolean numbered = t.getString("style", "bullets").equalsIgnoreCase("numbered");
                boolean diff = t.getString("style", "bullets").equalsIgnoreCase("diff");
                Component head = label(t.getString("icon"), t.getString("title", id), c)
                        .decorate(TextDecoration.BOLD);
                Component.text();
                net.kyori.adventure.text.TextComponent.Builder box = Component.text()
                        .append(Component.text("| ", c).decorate(TextDecoration.BOLD)).append(head);
                int n = 0;
                for (String line : t.getStringList("lines")) {
                    box.appendNewline();
                    if (line.startsWith("##")) {
                        n = 0;
                        box.append(Component.text(line.substring(2).trim(), c).decorate(TextDecoration.BOLD));
                    } else if (diff) {
                        boolean plus = !line.startsWith("-");
                        TextColor dc = plus ? color("plus", "#7dff9a") : color("minus", "#ff7b7b");
                        String txt = (line.startsWith("+") || line.startsWith("-")) ? line.substring(1).trim() : line;
                        box.append(Component.text((plus ? "+ " : "- ") + txt, dc));
                    } else {
                        String mark = numbered ? (++n) + ". " : "\u2022 ";
                        box.append(Component.text(mark, c))
                           .append(Component.text(line, textColor));
                    }
                }
                body.add(DialogBody.plainMessage(box.build(), width));
            }
        }
        DialogBase base = DialogBase.builder(title(r.getString("title", "Rules")))
                .canCloseWithEscape(true).body(body).build();
        ActionButton back = ActionButton.builder(Component.text("\u00AB Back", color("back", "#e5e5e5")))
                .width(200)
                .action(DialogAction.customClick((view, audience) -> {
                    if (mainDialog != null) audience.showDialog(mainDialog);
                }, CB))
                .build();
        return new Parts(base, DialogType.notice(back));
    }

    /** MENU KEY HELP: lines support MiniMessage (e.g. <gold>G</gold>). */
    public Parts menuKey() {
        ConfigurationSection k = cfg.getConfigurationSection("menu-key");
        int width = k.getInt("width", 320);
        MiniMessage mm = MiniMessage.miniMessage();
        net.kyori.adventure.text.TextComponent.Builder box = Component.text();
        boolean first = true;
        for (String line : k.getStringList("lines")) {
            if (!first) box.appendNewline();
            first = false;
            box.append(mm.deserialize(line));
        }
        DialogBase base = DialogBase.builder(title(k.getString("title", "Menu Key")))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(box.build(), width))).build();
        ActionButton back = ActionButton.builder(Component.text("\u00AB Back", color("back", "#e5e5e5")))
                .width(200)
                .action(DialogAction.customClick((view, audience) -> {
                    if (mainDialog != null) audience.showDialog(mainDialog);
                }, CB))
                .build();
        return new Parts(base, DialogType.notice(back));
    }
}
