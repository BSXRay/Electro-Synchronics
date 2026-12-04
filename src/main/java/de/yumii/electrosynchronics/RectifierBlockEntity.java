package de.yumii.electrosynchronics;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import de.yumii.electrosynchronics.cee.RectifierDevice;
import de.yumii.electrosynchronics.cee.RectifierState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** CEE rectifier panel host for saved settings and measured AC input. */
public class RectifierBlockEntity extends SmartBlockEntity implements RectifierState.Host {
    private final RectifierState rectifier = new RectifierState(this, RectifierDevice.CEE_MAX_POWER);

    public RectifierBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    @Override public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}
    @Override public RectifierState rectifier() { return rectifier; }

    @Override
    public void tick() {
        super.tick();
        rectifier.tick();
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        rectifier.read(tag, registries, clientPacket);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        rectifier.write(tag, registries, clientPacket);
    }
}
