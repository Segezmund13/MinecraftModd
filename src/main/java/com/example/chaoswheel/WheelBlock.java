package com.example.chaoswheel;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class WheelBlock extends Block implements EntityBlock {

    public WheelBlock(Properties props) {
        super(props);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WheelBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return hand == InteractionHand.MAIN_HAND ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }

        ItemStack held = sp.getItemInHand(hand);

        // 1) Предмет в руке -> внести в депозит
        if (!held.isEmpty()) {
            int value = WheelEvents.valueOf(held.getItem());
            if (value <= 0) {
                sp.sendSystemMessage(Component.literal("Колесо принимает: алмазы, изумруды, золото, железо, незерит и их блоки.")
                        .withStyle(ChatFormatting.GRAY));
                return InteractionResult.CONSUME;
            }
            int pts = value * held.getCount();
            sp.setItemInHand(hand, ItemStack.EMPTY);
            int total = WheelEvents.addDeposit(sp, pts);
            sp.sendSystemMessage(Component.literal("Внесено +" + pts + " очков. Ставка: " + total)
                    .withStyle(ChatFormatting.GOLD));
            WheelEvents.sendOdds(sp, total);
            sp.sendSystemMessage(Component.literal("Пустая рука + ПКМ = крутить, Shift + ПКМ = посмотреть ставку.")
                    .withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }

        int deposit = WheelEvents.getDeposit(sp);

        // 2) Пустая рука + Shift -> показать ставку и шансы
        if (sp.isShiftKeyDown()) {
            sp.sendSystemMessage(Component.literal("Твоя ставка: " + deposit + " очков").withStyle(ChatFormatting.GOLD));
            WheelEvents.sendOdds(sp, deposit);
            return InteractionResult.CONSUME;
        }

        // 3) Пустая рука -> крутить
        if (deposit <= 0) {
            sp.sendSystemMessage(Component.literal("Сначала внеси ставку: возьми в руку алмазы/золото и нажми ПКМ по колесу.")
                    .withStyle(ChatFormatting.RED));
            return InteractionResult.CONSUME;
        }
        WheelEvents.spin(sp, (ServerLevel) level, pos, deposit);
        return InteractionResult.CONSUME;
    }
}
