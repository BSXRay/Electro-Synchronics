package de.yumii.electrosynchronics.alternator;

import de.yumii.electrosynchronics.ElectroSynchronics;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * CEE renames the clicked node when right-clicking with a name tag (its own RightClickBlock handler).
 * On the smart alternator the name tag sets the alternator ID instead, so we run first and cancel.
 */
@EventBusSubscriber(modid = ElectroSynchronics.MOD_ID)
public final class AlternatorIdEvents {
    private AlternatorIdEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getItemStack().is(Items.NAME_TAG))
            return;
        var block = event.getLevel().getBlockState(event.getPos()).getBlock();
        if (!(block instanceof SmartThreePhaseAlternatorBrushesBlock
                || block instanceof de.yumii.electrosynchronics.meter.DataMeterBlock))
            return;

        SmartThreePhaseAlternatorBrushesBlock.applyNameTag(event.getItemStack(), event.getLevel(), event.getPos(), event.getEntity());
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
    }
}
