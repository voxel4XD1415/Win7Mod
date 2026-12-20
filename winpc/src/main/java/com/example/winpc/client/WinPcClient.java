package com.example.winpc.client;

import com.example.winpc.WinPcNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

public class WinPcClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(WinPcNetworking.OPEN, (client, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            NbtCompound data = buf.readNbt();
            client.execute(() -> client.setScreen(new DesktopScreen(pos, data)));
        });
    }
}
