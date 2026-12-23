package fr.mtrcityrail.annonces;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

public final class HautParleurBlock extends HorizontalDirectionalBlock {
    public HautParleurBlock() {
        super(BlockBehaviour.Properties.of().strength(2f, 1200f).sound(SoundType.METAL));
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer p) {
            if (!p.hasPermissions(2)) {
                p.displayClientMessage(Component.literal("§cRéservé aux opérateurs (OP)."), true);
            } else {
                String dim = level.dimension().location().toString();
                SpeakerData.Speaker s = SpeakerData.get(p.server).speakers.get(SpeakerData.key(dim, pos));
                Net.send(p, new Net.Open(pos, s == null ? "" : s.url(), s == null ? Size.DEFAULT : s.size()));
            }
        }
        return InteractionResult.CONSUME;
    }

    @SuppressWarnings("deprecation")
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel sl) {
            String dim = sl.dimension().location().toString();
            if (SpeakerData.get(sl.getServer()).speakers.remove(SpeakerData.key(dim, pos)) != null) MtrMod.changed(sl.getServer());
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
