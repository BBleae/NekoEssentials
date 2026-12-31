package net.nekocraft;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.william278.huskhomes.api.FabricHuskHomesAPI;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import static net.nekocraft.NekoEssentials.*;

final class Legacy {
    record Home(String world, double x, double y, double z, float yaw, float pitch) {}
    record Record(boolean accepted, Home home) {}
    private Map<UUID,Record> records = Map.of();
    private final Set<UUID> busy = new HashSet<>();
    private Path state;

    void load(MinecraftServer s) {
        Path root = s.getWorldPath(LevelResource.ROOT).resolve("serverconfig");
        Path path = root.resolve("nekocraft-legacy.json");
        state = root.resolve("nekocraft");
        try {
            Files.createDirectories(state);
            if (Files.isRegularFile(path)) {
                records = new Gson().fromJson(Files.readString(path), new TypeToken<Map<UUID,Record>>() {});
                LOG.info("Ready to restore {} private homes on owner login", records.values().stream().filter(r -> r.home != null).count());
            }
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Cannot verify NekoCraft legacy state", ex);
        }
    }

    Path state(ServerPlayer p, String key) {
        return state.resolve(p.getUUID() + "." + key);
    }
    boolean returning(ServerPlayer p) {
        return records.containsKey(p.getUUID());
    }
    boolean accepted(ServerPlayer p) {
        Record r = records.get(p.getUUID());
        return (r != null && r.accepted) || Files.isRegularFile(state(p, "accepted"));
    }
    void restore(ServerPlayer p) {
        if (accepted(p)) award(p,"root");
        var r = records.get(p.getUUID());
        if (r != null && r.home != null && !Files.exists(state(p,"imported"))) restoreHome(p,r.home);
        else checkHomes(p);
    }

    void checkHomes(ServerPlayer p) {
        var s = p.level().getServer();
        var api = FabricHuskHomesAPI.getInstance();
        api.getUserHomes(api.adaptUser(p)).whenComplete((homes, failure) -> {
            if (failure != null) LOG.warn("Could not check the home advancement. Will retry on login");
            else if (!homes.isEmpty()) s.execute(() -> {
                if (s.getPlayerList().getPlayer(p.getUUID()) == p) award(p,"home");
            });
        });
    }

    // Only called after the owner has joined. Never resolve an owner by their current name.
    // The durable marker prevents re-creating a home after the owner chooses to remove it.
    void restoreHome(ServerPlayer p, Home home) {
        var server = p.level().getServer();
        UUID owner = p.getUUID();
        var world = switch (home.world) {
            case "minecraft:overworld" -> server.overworld();
            case "minecraft:the_nether" -> server.getLevel(Level.NETHER);
            case "minecraft:the_end" -> server.getLevel(Level.END);
            default -> null;
        };
        if (world == null || !busy.add(owner)) return;
        var api = FabricHuskHomesAPI.getInstance();
        var user = api.adaptUser(p);
        var pos = api.adaptPosition(new Vec3(home.x, home.y, home.z), world, home.yaw, home.pitch);
        api.getHome(user, "neko").whenCompleteAsync((prior, error) -> {
            if (error != null || server.getPlayerList().getPlayer(owner) != p) {
                busy.remove(owner);
                if (error != null) LOG.warn("Home lookup failed. Will retry on owner login");
                return;
            }
            if (prior.isPresent()) {
                busy.remove(owner);
                LOG.warn("Skipped a name conflict during private home import");
                p.sendSystemMessage(Component.literal("已有同名的家，未覆盖。要恢复旧家，请先将 neko 改名再重新登录。"));
                return;
            }
            // HuskHomes' default overload creates a private home without overwrite.
            api.createHome(user, "neko", pos).whenCompleteAsync((created, failure) -> {
                busy.remove(owner);
                if (failure != null || created == null || created.isPublic()) {
                    LOG.warn("Private home import failed. Will retry on owner login");
                    return;
                }
                try {
                    Files.createFile(state(p,"imported"));
                } catch (IOException e) {
                    LOG.error("Could not save the private home migration receipt");
                }
                if (server.getPlayerList().getPlayer(owner) == p) {
                    award(p,"home");
                    p.sendSystemMessage(Component.literal("已找回旧服的私人家点。用 /home neko 回家。"));
                }
                LOG.info("Imported one private home for its original owner");
            }, server);
        }, server);
    }
}
