package com.example.winpc;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class MonitorBlock extends HorizontalFacingBlock {
    public static final BooleanProperty ON = BooleanProperty.of("on");

    private static final VoxelShape SHAPE_NS = Block.createCuboidShape(1, 0, 5, 15, 15, 11);
    private static final VoxelShape SHAPE_EW = Block.createCuboidShape(5, 0, 1, 11, 15, 15);

    public MonitorBlock(Settings settings) {
        super(settings);
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH).with(ON, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, ON);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState()
                .with(FACING, ctx.getHorizontalPlayerFacing().getOpposite())
                .with(ON, hasPower(ctx.getWorld(), ctx.getBlockPos()));
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return state.get(FACING).getAxis() == Direction.Axis.Z ? SHAPE_NS : SHAPE_EW;
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (world.isClient) {
            return ActionResult.SUCCESS;
        }
        if (state.get(ON)) {
            BlockPos unit = findPoweredUnit(world, pos);
            if (unit != null && player instanceof ServerPlayerEntity sp
                    && world.getBlockEntity(unit) instanceof SystemUnitBlockEntity su) {
                WinPcNetworking.sendOpen(sp, unit, su);
            }
            return ActionResult.CONSUME;
        }
        String key;
        if (state.get(ON)) {
            key = "message.winpc.monitor_on";
        } else if (hasUnit(world, pos)) {
            key = "message.winpc.monitor_standby";
        } else {
            key = "message.winpc.monitor_nosignal";
        }
        player.sendMessage(Text.translatable(key), true);
        return ActionResult.CONSUME;
    }

    /** Есть ли рядом (6 сторон) включённый системный блок. */
    public static boolean hasPower(World world, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockState s = world.getBlockState(pos.offset(d));
            if (s.isOf(WinPcMod.SYSTEM_UNIT) && s.get(SystemUnitBlock.ON)) {
                return true;
            }
        }
        return false;
    }

    /** Позиция включённого системного блока рядом или null. */
    public static BlockPos findPoweredUnit(World world, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos np = pos.offset(d);
            BlockState s = world.getBlockState(np);
            if (s.isOf(WinPcMod.SYSTEM_UNIT) && s.get(SystemUnitBlock.ON)) {
                return np;
            }
        }
        return null;
    }

    /** Есть ли рядом хоть какой-то системный блок. */
    public static boolean hasUnit(World world, BlockPos pos) {
        for (Direction d : Direction.values()) {
            if (world.getBlockState(pos.offset(d)).isOf(WinPcMod.SYSTEM_UNIT)) {
                return true;
            }
        }
        return false;
    }

    /** Обновляет экраны вокруг системного блока. */
    public static void syncAround(World world, BlockPos unitPos) {
        for (Direction d : Direction.values()) {
            BlockPos np = unitPos.offset(d);
            BlockState s = world.getBlockState(np);
            if (s.isOf(WinPcMod.MONITOR)) {
                boolean power = hasPower(world, np);
                if (s.get(ON) != power) {
                    world.setBlockState(np, s.with(ON, power));
                }
            }
        }
    }
}
