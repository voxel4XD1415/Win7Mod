package com.example.winpc;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

/** Плоское устройство (клавиатура, мышь), повёрнутое лицом к игроку. */
public class FlatDeviceBlock extends HorizontalFacingBlock {
    private final VoxelShape shapeNS;
    private final VoxelShape shapeEW;

    public FlatDeviceBlock(Settings settings, VoxelShape shapeNS, VoxelShape shapeEW) {
        super(settings);
        this.shapeNS = shapeNS;
        this.shapeEW = shapeEW;
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState().with(FACING, ctx.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return state.get(FACING).getAxis() == Direction.Axis.Z ? shapeNS : shapeEW;
    }
}
