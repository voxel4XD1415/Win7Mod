package com.example.winpc;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

public class WinPcMod implements ModInitializer {
    public static final String MOD_ID = "winpc";

    public static final Block MONITOR = register("monitor",
            new MonitorBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.GRAY)
                    .strength(2.0f)
                    .sounds(BlockSoundGroup.METAL)
                    .nonOpaque()
                    .luminance(state -> state.get(MonitorBlock.ON) ? 8 : 0)));

    public static final Block SYSTEM_UNIT = register("system_unit",
            new SystemUnitBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.LIGHT_GRAY)
                    .strength(2.0f)
                    .sounds(BlockSoundGroup.METAL)
                    .nonOpaque()));

    private static Block register(String name, Block block) {
        Identifier id = new Identifier(MOD_ID, name);
        Registry.register(Registries.BLOCK, id, block);
        Registry.register(Registries.ITEM, id, new BlockItem(block, new Item.Settings()));
        return block;
    }

    @Override
    public void onInitialize() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> {
            entries.add(MONITOR);
            entries.add(SYSTEM_UNIT);
        });
    }
}
