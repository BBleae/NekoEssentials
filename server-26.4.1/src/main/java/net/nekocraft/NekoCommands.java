package net.nekocraft;

import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.util.Prediction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import static net.minecraft.commands.Commands.*;
import static net.nekocraft.NekoEssentials.*;

final class NekoCommands {
    private final Legacy legacy;
    private static final PermissionLevel OP = PermissionLevel.GAMEMASTERS;
    NekoCommands(Legacy legacy) { this.legacy = legacy; }

    // Fabric injects PermissionContextOwner into CommandSourceStack at runtime.
    @SuppressWarnings("unchecked")
    private static Predicate<CommandSourceStack> node(String node, PermissionLevel fallback) {
        Predicate<?> predicate = PermissionPredicates.custom(context -> {
            var source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
            if (source != null) return Permissions.check(source,node,fallback);
            var entity = context.get(PermissionContext.ENTITY);
            return entity != null && Permissions.check(entity,node,fallback);
        },false);
        return (Predicate<CommandSourceStack>)predicate;
    }

    void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(literal("rules").executes(ctx -> Welcome.rules(ctx.getSource().getPlayerOrException())));
        for (String name : new String[]{"acceptRule","acceptrules"})
            d.register(literal(name).executes(ctx -> accept(ctx.getSource().getPlayerOrException())));
        for (String name : new String[]{"denyRule","denyrules"})
            d.register(literal(name).executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                if (legacy.accepted(p) || Welcome.hasRoot(p)) return message(p,"你已经同意了服务器守则。");
                p.connection.disconnect(Component.literal("你已拒绝服务器守则，退出 NekoCraft。"));
                return 1;
            }));
        d.register(literal("tpadeny")
            .executes(ctx -> forward(ctx.getSource(),"tpdeny"))
            .then(argument("player",EntityArgument.player()).executes(ctx ->
                forward(ctx.getSource(),"tpdeny " + EntityArgument.getPlayer(ctx,"player").getGameProfile().name()))));
        for (String name : new String[]{"enderchest","ec"})
            d.register(literal(name).requires(node("nekoessentials.enderchest",OP)).executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                if (!playable(p) || !Permissions.check(p,"nekoessentials.enderchest",OP)) return 0;
                p.openMenu(new SimpleMenuProvider((id,inv,viewer) -> ChestMenu.threeRows(id,inv,p.getEnderChestInventory()),
                    Component.translatable("container.enderchest")));
                return 1;
            }));
        d.register(literal("ping").requires(node("nekoessentials.ping",PermissionLevel.ALL)).executes(ctx -> {
            var p = ctx.getSource().getPlayerOrException();
            return message(p, "当前延迟 " + p.connection.latency() + " ms");
        }));
        d.register(literal("hand").requires(node("nekoessentials.hand",PermissionLevel.ALL)).executes(ctx -> {
            var p = ctx.getSource().getPlayerOrException();
            var stack = p.getMainHandItem();
            if (stack.isEmpty()) return message(p,"把要展示的物品拿在主手。");
            ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
                Component.empty().append(p.getDisplayName()).append(" 展示了 " + stack.getCount() + " 个 ")
                    .append(stack.getDisplayName()),false);
            return 1;
        }));
        d.register(literal("head").requires(node("nekoessentials.head",PermissionLevel.ALL))
            .executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                return head(p, ResolvableProfile.createResolved(p.getGameProfile()));
            })
            .then(argument("player",GameProfileArgument.gameProfile()).executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                var profiles = GameProfileArgument.getGameProfiles(ctx, "player");
                if (profiles.size() != 1) return message(p,"请选择一位玩家。");
                return head(p, ResolvableProfile.createUnresolved(profiles.iterator().next().id()));
            })));
        for (String command : new String[]{"hat","takeoff"})
            d.register(literal(command).requires(node("nekoessentials." + command,PermissionLevel.ALL))
                .executes(ctx -> hat(ctx.getSource().getPlayerOrException(),command.equals("hat"))));
        for (String command : new String[]{"openinv","openender"})
            d.register(literal(command).requires(node("nekoessentials." + command,OP))
                .then(argument("player",EntityArgument.player()).executes(ctx ->
                    inspect(ctx.getSource().getPlayerOrException(), EntityArgument.getPlayer(ctx,"player"), command))));
        d.register(literal("toggle").requires(node("nekoessentials.toggle",OP))
            .executes(ctx -> toggle(ctx.getSource().getPlayerOrException())));
    }

    private static int forward(CommandSourceStack source, String cmd) {
        source.getServer().getCommands().performPrefixedCommand(source, cmd);
        return 1;
    }
    private static int message(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal(text));
        return 1;
    }
    private static boolean playable(ServerPlayer p) { return p.isAlive() && !p.isSpectator(); }
    private static void give(ServerPlayer p, ItemStack stack) {
        p.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
        p.inventoryMenu.broadcastChanges();
    }
    private int accept(ServerPlayer p) {
        if (!playable(p)) return 0;
        if (legacy.accepted(p) || Welcome.hasRoot(p)) {
            Welcome.clear(p);
            award(p,"root");
            return message(p, "你已经同意了服务器守则。");
        }
        try {
            Files.createFile(legacy.state(p,"accepted"));
        } catch (IOException e) {
            LOG.warn("Could not write rules receipt");
            return message(p,"无法保存守则记录，请联系管理员。");
        }
        award(p,"root");
        Welcome.clear(p);
        give(p,new ItemStack(Items.COOKED_BEEF,64));
        return message(p,"感谢你同意并遵守 NekoCraft 守则，欢迎回家！");
    }

    private static int head(ServerPlayer p, ResolvableProfile profile) {
        if (!playable(p)) return 0;
        var skull = new ItemStack(Items.PLAYER_HEAD);
        skull.set(DataComponents.PROFILE, profile);
        give(p,skull);
        return 1;
    }
    private static int hat(ServerPlayer p, boolean equip) {
        if (!playable(p)) return 0;
        var current = p.getItemBySlot(EquipmentSlot.HEAD);
        var held = p.getMainHandItem();
        if (!p.isCreative() && EnchantmentHelper.has(current,EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE))
            return message(p,"绑定诅咒阻止了这次换装。");
        if (equip && held.isEmpty()) return message(p,"请把帽子拿在主手。");
        if (!equip && current.isEmpty()) return 0;
        p.setItemSlot(EquipmentSlot.HEAD,equip ? held.split(1) : ItemStack.EMPTY);
        if (!current.isEmpty()) give(p,current);
        p.inventoryMenu.broadcastChanges();
        return message(p,equip ? "已戴上帽子。" : "已摘下帽子。");
    }

    // Snapshots are server-side read-only, including shift-clicks, drag and number-key swaps.
    // A target can disconnect without leaving another player with access to a live inventory.
    private static int inspect(ServerPlayer p, ServerPlayer target, String command) {
        if (!Permissions.check(p, "nekoessentials." + command, OP)) return 0;
        boolean ender = command.equals("openender");
        int rows = ender ? 3 : 5;
        var snapshot = new SimpleContainer(rows * 9);
        if (ender) {
            for (int i=0;i<27;i++) snapshot.setItem(i,target.getEnderChestInventory().getItem(i).copy());
        } else {
            var slots = new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,
                                           EquipmentSlot.FEET,EquipmentSlot.OFFHAND};
            for (int i=0;i<slots.length;i++) snapshot.setItem(i,target.getItemBySlot(slots[i]).copy());
            for (int i=0;i<36;i++) snapshot.setItem(i<9 ? i+36 : i,target.getInventory().getItem(i).copy());
        }
        p.openMenu(new SimpleMenuProvider((id, inventory, viewer) ->
            new ChestMenu(ender ? MenuType.GENERIC_9x3 : MenuType.GENERIC_9x5,id,inventory,snapshot,rows) {
                @Override public void clicked(int slot, int button, ContainerInput action, Player who) {
                    sendAllDataToRemote();
                }
                @Override public ItemStack quickMoveStack(Player who, int slot) { return ItemStack.EMPTY; }
                @Override public boolean stillValid(Player who) {
                    return who == p && target.isAlive() && !target.isRemoved()
                        && Permissions.check(p, "nekoessentials." + command, OP);
                }
            }, Component.literal(target.getGameProfile().name() + (ender ? " 的末影箱" : " 的背包") + "（只读）")));
        return 1;
    }

    record ReturnPoint(String world, double x, double y, double z, float yaw, float pitch, GameType mode) {}
    private int toggle(ServerPlayer p) {
        if (!p.isAlive() || !Permissions.check(p,"nekoessentials.toggle",OP)) return 0;
        var saved = legacy.state(p,"return");
        var gson = new Gson();
        try {
            if (!p.isSpectator()) {
                String dim = p.level().dimension().identifier().toString();
                if (!Set.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end").contains(dim))
                    return message(p,"这个维度暂不支持切换旁观。");
                var point = new ReturnPoint(dim,p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot(),p.gameMode());
                Files.writeString(saved,gson.toJson(point),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
                return p.setGameMode(GameType.SPECTATOR) ? 1 : 0;
            }
            if (!Files.isRegularFile(saved)) return message(p,"没有可用的旁观返回点。");
            var point = gson.fromJson(Files.readString(saved),ReturnPoint.class);
            var server = p.level().getServer();
            var level = switch(point.world) {
                case "minecraft:overworld" -> server.overworld();
                case "minecraft:the_nether" -> server.getLevel(Level.NETHER);
                case "minecraft:the_end" -> server.getLevel(Level.END);
                default -> null;
            };
            if (level == null) return message(p,"原维度暂不可用。");
            p.setCamera(p);
            if (!p.teleportTo(level,point.x,point.y,point.z,Set.of(),point.yaw,point.pitch,false)) return 0;
            if (!p.setGameMode(point.mode)) return 0;
            Files.deleteIfExists(saved);
            return 1;
        } catch (IOException | RuntimeException e) {
            LOG.error("Could not save or restore a spectator return point");
            return message(p,"未能存取返回点，请联系管理员。");
        }
    }
}
