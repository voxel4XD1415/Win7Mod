package com.example.winpc;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class WinPcNetworking {
    public static final Identifier OPEN = new Identifier(WinPcMod.MOD_ID, "open_desktop");
    public static final Identifier DISK_OP = new Identifier(WinPcMod.MOD_ID, "disk_op");

    public static void registerServer() {
        ServerPlayNetworking.registerGlobalReceiver(DISK_OP, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            String op = buf.readString(16);
            char drive = (char) buf.readByte();
            String path = buf.readString(128);
            String content = buf.readString(5000);
            server.execute(() -> {
                if (player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 100) {
                    return;
                }
                if (player.getServerWorld().getBlockEntity(pos) instanceof SystemUnitBlockEntity su) {
                    su.applyOp(op, drive, path, content);
                }
            });
        });
    }

    public static void sendOpen(ServerPlayerEntity player, BlockPos unit, SystemUnitBlockEntity su) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(unit);
        buf.writeNbt(su.toClientNbt());
        ServerPlayNetworking.send(player, OPEN, buf);
    }
}
