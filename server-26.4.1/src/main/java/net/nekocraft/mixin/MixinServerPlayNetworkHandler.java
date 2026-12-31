package net.nekocraft.mixin;

import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.nekocraft.Welcome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MixinServerPlayNetworkHandler {
    @Shadow public ServerPlayer player;
    private static final String MAIN = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";
    private static final String EXECUTE = "Lnet/minecraft/commands/Commands;performCommand(Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/commands/ParseBox$Result;Ljava/lang/String;)V";

    @Inject(method="handleMovePlayer",at=@At(value="INVOKE",target=MAIN,shift=At.Shift.AFTER),cancellable=true)
    private void nekoMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (!Welcome.waiting(player) || !packet.hasPosition()) return;
        if (packet.getX(player.getX()) != player.getX() || packet.getY(player.getY()) != player.getY()
                || packet.getZ(player.getZ()) != player.getZ()) {
            player.connection.teleport(player.getX(),player.getY(),player.getZ(),player.getYRot(),player.getXRot());
            ci.cancel();
        }
    }

    @Inject(method={"handlePlayerAction","handleContainerClick","handleContainerButtonClick","handleInteract",
        "handleUseItem","handleUseItemOn","handleSetCreativeModeSlot"},
        at=@At(value="INVOKE",target=MAIN,shift=At.Shift.AFTER),cancellable=true,require=7)
    private void nekoAction(CallbackInfo ci) {
        if (!Welcome.waiting(player)) return;
        player.containerMenu.sendAllDataToRemote();
        ci.cancel();
    }

    // Wait until the normal signed-command chain has already been processed.
    @Inject(method="performSignedChatCommand",at=@At(value="INVOKE",target=EXECUTE),cancellable=true)
    private void nekoSigned(ServerboundChatCommandSignedPacket packet, LastSeenMessages last, CallbackInfo ci) {
        if (!Welcome.allow(player,packet.command())) ci.cancel();
    }
    @Inject(method="performUnsignedChatCommand",at=@At(value="INVOKE",target=EXECUTE),cancellable=true)
    private void nekoUnsigned(String command, CallbackInfo ci) {
        if (!Welcome.allow(player,command)) ci.cancel();
    }
}
