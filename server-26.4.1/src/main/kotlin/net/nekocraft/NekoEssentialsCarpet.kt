package net.nekocraft

import carpet.CarpetExtension
import carpet.logging.HUDController
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket
import net.minecraft.network.protocol.common.custom.BrandPayload
import net.minecraft.server.MinecraftServer

/** NekoCraft's original Carpet HUD and alternating F3 brand on the 26.4.1 server. */
class NekoEssentialsCarpet : CarpetExtension {
    override fun registerLoggers() {
        HUDController.register { server ->
            server.playerList.players.forEach { player ->
                HUDController.scarpet_headers[player.gameProfile.name] = Component.literal(
                    "§3§m            §r §a[§6NekoCraft§a] §3§m            §r\n§7Telegram:§3@NekoCraft  §7QQ:§37923309§r"
                )
                if (!HUDController.player_huds.containsKey(player)) {
                    HUDController.addMessage(player, Component.literal("§7使用 /log 监听的信息会显示在这里§r"))
                }
                HUDController.addMessage(player, Component.literal("§3§m                                    §r"))
            }
        }
    }

    companion object {
        @JvmStatic fun onEndTick(server: MinecraftServer) {
            if (server.tickCount % 64 != 0 || server.playerList.players.isEmpty()) return
            val message = when (server.tickCount / 64 % 2) {
                0 -> "正在经历第${server.overworld().levelData.gameTime}个tick的NekoCraft"
                else -> "正在与${server.playerList.playerCount}只猫猫玩耍的NekoCraft"
            }
            val packet = ClientboundCustomPayloadPacket(BrandPayload(message))
            for (player in server.playerList.players) player.connection.send(packet)
        }
    }
}
