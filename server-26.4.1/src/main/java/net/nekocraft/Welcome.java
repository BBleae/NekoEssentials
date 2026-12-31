package net.nekocraft;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Only first-time players are held at spawn. The cutover snapshot is never regenerated on restart. */
public final class Welcome {
    private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();
    private static final Set<String> ALLOWED = Set.of("acceptRule","denyRule","acceptrules","denyrules","rules","help");
    static boolean hasRoot(ServerPlayer p) {
        var adv = p.level().getServer().getAdvancements().get(Identifier.parse("nekocraft:nekocraft/root"));
        return adv != null && p.getAdvancements().getOrStartProgress(adv).isDone();
    }
    static void join(ServerPlayer p, Legacy legacy) {
        if (!legacy.returning(p) && !legacy.accepted(p) && !hasRoot(p)) {
            PENDING.add(p.getUUID());
            rules(p);
        } else {
            clear(p);
            p.sendSystemMessage(Component.literal("NekoCraft · 欢迎回家！  /homes 查看家点，/warps 查看公共传送点。")
                .withStyle(ChatFormatting.AQUA));
        }
    }
    static void clear(ServerPlayer p) { PENDING.remove(p.getUUID()); }
    public static boolean waiting(ServerPlayer p) { return PENDING.contains(p.getUUID()); }
    public static boolean allow(ServerPlayer p, String cmd) {
        if (!waiting(p) || ALLOWED.contains(cmd.strip())) return true;
        rules(p);
        return false;
    }
    public static int rules(ServerPlayer p) {
        var msg = Component.literal("NekoCraft · 服务器守则\n").withStyle(ChatFormatting.AQUA)
            .append(Component.literal("这里没有领地保护。请尊重他人的建筑，不要擅自拿取他人物品，违规可能被封禁。\n")
                .withStyle(ChatFormatting.YELLOW))
            .append(Component.literal("[我同意]").withStyle(s -> s.withColor(ChatFormatting.GREEN)
                .withClickEvent(new ClickEvent.RunCommand("/acceptRule"))))
            .append(Component.literal("  或输入 /acceptRule   ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal("[拒绝并退出]").withStyle(s -> s.withColor(ChatFormatting.RED)
                .withClickEvent(new ClickEvent.RunCommand("/denyRule"))));
        p.sendSystemMessage(msg);
        return 1;
    }
}
