package net.nekocraft;

// Based on the command behavior of BBleae/NekoEssentials (CC0), ported for NekoCraft.
import carpet.CarpetServer;
import carpet.patches.EntityPlayerMPFake;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.luckperms.api.LuckPermsProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.block.Blocks;
import net.william278.huskhomes.event.HomeCreateCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public final class NekoEssentials implements DedicatedServerModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("NekoEssentials");
    private static final Pattern MENTION = Pattern.compile("(?:^|[^a-zA-Z0-9_])@([a-zA-Z0-9_]{1,16})(?![a-zA-Z0-9_])");
    private final Map<UUID, Integer> pendingJoin = new HashMap<>();
    private final Map<UUID, Integer> pendingHome = new HashMap<>();
    private final Legacy legacy = new Legacy();
    private MinecraftServer server;

    @Override public void onInitializeServer() {
        CarpetServer.manageExtension(new NekoEssentialsCarpet());
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
            new NekoCommands(legacy).register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTING.register(s -> {
            server = s;
            legacy.load(s);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            pendingJoin.clear();
            pendingHome.clear();
            server = null;
        });
        // Carpet creates local entities without the network LOGIN event. Preload only these
        // users through the normal LP API, before LP's own play-stage validation runs.
        var phase = Identifier.parse("nekoessentials:carpet_login");
        ServerPlayConnectionEvents.JOIN.addPhaseOrdering(phase, Event.DEFAULT_PHASE);
        ServerPlayConnectionEvents.JOIN.register(phase, (handler, sender, s) -> {
            if (!(handler.player instanceof EntityPlayerMPFake bot)) return;
            var manager = LuckPermsProvider.get().getUserManager();
            if (manager.isLoaded(bot.getUUID())) return;
            try {
                manager.loadUser(bot.getUUID(), bot.getGameProfile().name()).get(750, TimeUnit.MILLISECONDS);
                LOG.info("Loaded permissions for a server-side Carpet player");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                LOG.warn("Carpet permission lookup failed. LuckPerms will validate the connection normally", e);
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            if (!(handler.player instanceof EntityPlayerMPFake)) {
                Welcome.join(handler.player,legacy);
                pendingJoin.put(handler.player.getUUID(), s.getTickCount() + 100);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, s) -> {
            Welcome.clear(handler.player);
            pendingJoin.remove(handler.player.getUUID());
            pendingHome.remove(handler.player.getUUID());
        });
        HomeCreateCallback.EVENT.register(event -> {
            // Wait until the database has actually saved a home before awarding the advancement.
            var s = server;
            var owner = event.getOwner().getUuid();
            if (s != null) s.execute(() -> pendingHome.put(owner, s.getTickCount() + 60));
            return InteractionResult.PASS;
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            NekoEssentialsCarpet.onEndTick(s);
            if (s.getTickCount() % 20 != 0) return;
            var spawn = s.getRespawnData();
            for (var p : s.getPlayerList().getPlayers()) {
                UUID id = p.getUUID();
                if (pendingJoin.getOrDefault(id, Integer.MAX_VALUE) <= s.getTickCount()) {
                    pendingJoin.remove(id);
                    legacy.restore(p);
                }
                if (pendingHome.getOrDefault(id, Integer.MAX_VALUE) <= s.getTickCount()) {
                    pendingHome.remove(id);
                    legacy.checkHomes(p);
                }
                if (p.level().dimension() != spawn.dimension() || !spawn.pos().closerThan(p.blockPosition(), 32))
                    award(p, "first_step");
            }
        });
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, p, params) -> {
            if (!Welcome.waiting(p)) return true;
            Welcome.rules(p);
            return false;
        });
        ServerMessageEvents.CHAT_MESSAGE.register((message, p, params) -> {
            String text = message.signedContent();
            award(p, "chat");
            if (text.contains("¿")) award(p, "chat_question");
            var match = MENTION.matcher(text);
            var notified = new java.util.HashSet<UUID>();
            while (match.find()) {
                ServerPlayer other = p.level().getServer().getPlayerList().getPlayerByName(match.group(1));
                if (other != null && other != p && notified.add(other.getUUID())) {
                    award(p, "chat_at");
                    other.sendSystemMessage(net.minecraft.network.chat.Component.empty()
                        .append(p.getDisplayName()).append(" 在聊天里提到了你"),true);
                }
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof ServerPlayer p)) return;
            if (source.is(DamageTypes.STARVE)) award(p, "death_hungry");
            if (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH)) award(p, "death_stabbed");
            if (source.is(DamageTypes.LIGHTNING_BOLT)) award(p, "death_strike");
            if (p.level().getBlockState(p.blockPosition()).is(Blocks.STONECUTTER)
                || p.level().getBlockState(p.blockPosition().below()).is(Blocks.STONECUTTER))
                award(p, "death_stonecutter");
        });
    }

    static boolean award(ServerPlayer player, String name) {
        var key = Identifier.parse("nekocraft:nekocraft/" + name);
        var adv = player.level().getServer().getAdvancements().get(key);
        return adv != null && !player.getAdvancements().getOrStartProgress(adv).isDone()
            && player.getAdvancements().award(adv, "trigger");
    }
}
