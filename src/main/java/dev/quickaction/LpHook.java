package dev.quickaction;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.matcher.NodeMatcher;
import net.luckperms.api.node.types.InheritanceNode;

import net.luckperms.api.model.group.Group;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** LuckPerms API access. Only loaded when LuckPerms is installed. */
final class LpHook {
    private LpHook() {}

    /** Every user (online or offline) that has the group, or the permission node in permission mode. */
    static CompletableFuture<Set<UUID>> members(boolean byPermission, String group, String permission) {
        LuckPerms lp = LuckPermsProvider.get();
        if (byPermission) {
            NodeMatcher<Node> m = NodeMatcher.key(permission);
            return lp.getUserManager().searchAll(m).thenApply(r -> new HashSet<>(r.keySet()));
        }
        NodeMatcher<InheritanceNode> m = NodeMatcher.key(InheritanceNode.builder(group).build());
        return lp.getUserManager().searchAll(m).thenApply(r -> new HashSet<>(r.keySet()));
    }

    static boolean groupExists(String name) {
        return LuckPermsProvider.get().getGroupManager().getGroup(name) != null;
    }

    static int weight(String name) {
        Group g = LuckPermsProvider.get().getGroupManager().getGroup(name);
        return g == null ? 0 : g.getWeight().orElse(0);
    }

    static List<String> groups() {
        return LuckPermsProvider.get().getGroupManager().getLoadedGroups().stream().map(Group::getName).toList();
    }
}
