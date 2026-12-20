package com.example.winpc;

import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class SystemUnitBlock extends HorizontalFacingBlock implements BlockEntityProvider {
    public static final BooleanProperty ON = BooleanProperty.of("on");

    private static final VoxelShape SHAPE_NS = Block.createCuboidShape(3, 0, 1, 13, 15, 15);
    private static final VoxelShape SHAPE_EW = Block.createCuboidShape(1, 0, 3, 15, 15, 13);

    public SystemUnitBlock(Settings settings) {
        super(settings);
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH).with(ON, false));
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new SystemUnitBlockEntity(pos, state);
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, ON);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState().with(FACING, ctx.getHorizontalPlayerFacing().getOpposite());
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
        ItemStack held = player.getStackInHand(hand);
        BlockEntity be = world.getBlockEntity(pos);

        // флешка в руке: вставить
        if (held.isOf(WinPcMod.FLASH_DRIVE) && be instanceof SystemUnitBlockEntity su) {
            if (su.hasFlash()) {
                player.sendMessage(Text.translatable("message.winpc.flash_busy"), true);
            } else {
                su.insertFlash(held);
                if (!player.isCreative()) {
                    held.decrement(1);
                }
                world.playSound(null, pos, SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.BLOCKS, 0.8f, 1.2f);
                player.sendMessage(Text.translatable("message.winpc.flash_in"), true);
            }
            return ActionResult.CONSUME;
        }

        // Shift + пустая рука: достать флешку
        if (player.isSneaking() && held.isEmpty() && be instanceof SystemUnitBlockEntity su && su.hasFlash()) {
            player.getInventory().offerOrDrop(su.ejectFlash());
            world.playSound(null, pos, SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.BLOCKS, 0.8f, 0.8f);
            player.sendMessage(Text.translatable("message.winpc.flash_out"), true);
            return ActionResult.CONSUME;
        }

        boolean turnOn = !state.get(ON);
        world.setBlockState(pos, state.with(ON, turnOn));
        world.playSound(null, pos,
                turnOn ? SoundEvents.BLOCK_BEACON_ACTIVATE : SoundEvents.BLOCK_BEACON_DEACTIVATE,
                SoundCategory.BLOCKS, 0.6f, turnOn ? 1.6f : 1.0f);
        player.sendMessage(Text.translatable(turnOn ? "message.winpc.boot" : "message.winpc.shutdown"), true);
        MonitorBlock.syncAround(world, pos);
        return ActionResult.CONSUME;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            if (world.getBlockEntity(pos) instanceof SystemUnitBlockEntity su && su.hasFlash()) {
                ItemScatterer.spawn(world, pos.getX(), pos.getY(), pos.getZ(), su.ejectFlash());
            }
        }
        super.onStateReplaced(state, world, pos, newState, moved);
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            MonitorBlock.syncAround(world, pos);
        }
    }
}
