package com.example.chaoswheel;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Хранит только "крутится ли колесо сейчас" и синхронизирует это с клиентом для анимации. */
public class WheelBlockEntity extends BlockEntity {
    private boolean spinning;

    public WheelBlockEntity(BlockPos pos, BlockState state) {
        super(ChaosWheel.WHEEL_BE.get(), pos, state);
    }

    public boolean isSpinning() { return spinning; }

    public void setSpinning(boolean s) {
        this.spinning = s;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = super.getUpdateTag();
        t.putBoolean("spinning", spinning);
        return t;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        spinning = tag.getBoolean("spinning");
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
