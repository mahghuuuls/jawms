package com.mahghuuuls.jawms.testfixture.perfectionist;

import com.mahghuuuls.jawms.testfixture.ManaTestFixture;
import electroblob.wizardry.item.ItemArtefact;
import electroblob.wizardry.registry.WizardryItems;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Wizardry 4.3.20's list event no longer identifies the individual item being queried. */
@Mixin(value = ItemArtefact.class, remap = false)
public abstract class PerfectionistFixtureMixin {
    @Inject(method = "isArtefactActive", at = @At("RETURN"), cancellable = true, require = 1)
    private static void overridePerfectionist(EntityPlayer player, Item item, CallbackInfoReturnable<Boolean> result) {
        if (item == WizardryItems.ring_mana_return && player instanceof EntityPlayerMP) {
            Boolean override = ManaTestFixture.perfectionistOverride((EntityPlayerMP) player);
            if (override != null) {
                result.setReturnValue(override);
            }
        }
    }
}
