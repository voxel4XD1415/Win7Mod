package com.example.winpc;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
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

    public static final Block KEYBOARD = register("keyboard",
            new FlatDeviceBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.GRAY)
                    .strength(1.0f)
                    .sounds(BlockSoundGroup.METAL)
                    .nonOpaque(),
                    Block.createCuboidShape(2, 0, 5, 14, 2, 11),
                    Block.createCuboidShape(5, 0, 2, 11, 2, 14)));

    public static final Block MOUSE = register("mouse",
            new FlatDeviceBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.GRAY)
                    .strength(1.0f)
                    .sounds(BlockSoundGroup.METAL)
                    .nonOpaque(),
                    Block.createCuboidShape(6, 0, 5, 10, 2, 11),
                    Block.createCuboidShape(5, 0, 6, 11, 2, 10)));

    public static final Block PRINTER = register("printer",
            new FlatDeviceBlock(AbstractBlock.Settings.create()
                    .mapColor(MapColor.GRAY)
                    .strength(1.5f)
                    .sounds(BlockSoundGroup.METAL)
                    .nonOpaque(),
                    Block.createCuboidShape(2, 0, 3, 14, 6, 13),
                    Block.createCuboidShape(3, 0, 2, 13, 6, 14)));

    public static final Item FLASH_DRIVE = Registry.register(Registries.ITEM,
            new Identifier(MOD_ID, "flash_drive"), new Item(new Item.Settings().maxCount(1)));

    public static final BlockEntityType<SystemUnitBlockEntity> SYSTEM_UNIT_BE = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, new Identifier(MOD_ID, "system_unit"),
            FabricBlockEntityTypeBuilder.create(SystemUnitBlockEntity::new, SYSTEM_UNIT).build());

    private static Block register(String name, Block block) {
        Identifier id = new Identifier(MOD_ID, name);
        Registry.register(Registries.BLOCK, id, block);
        Registry.register(Registries.ITEM, id, new BlockItem(block, new Item.Settings()));
        return block;
    }

    @Override
    public void onInitialize() {
        WinPcNetworking.registerServer();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> {
            entries.add(MONITOR);
            entries.add(SYSTEM_UNIT);
            entries.add(KEYBOARD);
            entries.add(MOUSE);
            entries.add(PRINTER);
            entries.add(FLASH_DRIVE);
        });
    }
}
