package com.mahghuuuls.jawms.internal.casting;

import com.mahghuuuls.jawms.internal.integration.wizardry.payment.CastPaymentPlan;
import electroblob.wizardry.item.ItemWand;
import electroblob.wizardry.spell.Spell;
import electroblob.wizardry.util.WandHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

import java.util.function.BooleanSupplier;

/** Invocation bookkeeping for WizardryWandBridge. Only a direct physical call owns a refusal. */
public final class WandDecision {
    enum Reason { NO_LOCAL_SHORTAGE, RACE, SEAL, TIER, COOLDOWN, MANA }
    private static final ThreadLocal<WandDecision> EXPECTED = new ThreadLocal<>();
    private static final ThreadLocal<WandDecision> ACTIVE = new ThreadLocal<>();
    private static final WandDecision SYNTHETIC = new WandDecision(null, null, null, null, false);
    private final EntityPlayer player;
    private final ItemStack stack;
    private final Spell spell;
    private final EnumHand hand;
    private final boolean precheck;
    private Reason reason = Reason.NO_LOCAL_SHORTAGE;
    private boolean entered;

    private WandDecision(EntityPlayer player, ItemStack stack, Spell spell, EnumHand hand, boolean precheck) {
        this.player = player;
        this.stack = stack;
        this.spell = spell;
        this.hand = hand;
        this.precheck = precheck;
    }

    /** One direct call per precheck or effect. A successful precheck makes no decision. */
    public static boolean physical(EntityPlayer player, ItemStack stack, Spell spell, EnumHand hand,
            boolean precheck, BooleanSupplier call) {
        // Recursive item use inside a spell or inquiry is not another player input.
        if (player.world.isRemote || player.getHeldItem(hand) != stack
                || ACTIVE.get() != null || EXPECTED.get() != null) return call.getAsBoolean();
        WandDecision decision = new WandDecision(player, stack, spell, hand, precheck);
        EXPECTED.set(decision);
        try {
            boolean success = call.getAsBoolean();
            if (!success) WizardryWandBridge.refused(player, hand, spell, decision.reason);
            return success;
        } finally {
            EXPECTED.remove();
        }
    }

    /** Consume the direct call once. Even a recursive inquiry with identical arguments is synthetic. */
    public static boolean invoke(EntityPlayer player, ItemStack stack, Spell spell, EnumHand hand,
            boolean precheck, BooleanSupplier call) {
        WandDecision previous = enter(player, stack, spell, hand, precheck);
        try {
            return call.getAsBoolean();
        } finally {
            leave(previous);
        }
    }

    public static WandDecision enter(EntityPlayer player, ItemStack stack, Spell spell, EnumHand hand,
            boolean precheck) {
        WandDecision previous = ACTIVE.get();
        WandDecision expected = EXPECTED.get();
        if (expected != null && !expected.entered && expected.player == player && expected.stack == stack
                && expected.spell == spell && expected.hand == hand && expected.precheck == precheck) {
            expected.entered = true;
            ACTIVE.set(expected);
        } else ACTIVE.set(SYNTHETIC);
        return previous;
    }

    public static void leave(WandDecision previous) {
        if (previous == null) ACTIVE.remove();
        else ACTIVE.set(previous);
    }

    /** Each retry replaces the previous result. Do not consult the chat helper's later preview. */
    static void payment(EntityPlayer player, Spell spell, EnumHand hand, CastPaymentPlan plan) {
        WandDecision decision = ACTIVE.get();
        if (decision == null || decision.player != player || decision.spell != spell || decision.hand != hand) return;
        if (plan == null) decision.reason = Reason.NO_LOCAL_SHORTAGE;
        else if (plan.isAffordable()) decision.reason = Reason.RACE;
        else if (plan.wasSealConsidered()) decision.reason = Reason.SEAL;
        else if (!(decision.stack.getItem() instanceof ItemWand)
                || player.getHeldItem(hand) != decision.stack) decision.reason = Reason.NO_LOCAL_SHORTAGE;
        else if (spell.getTier().level > ((ItemWand) decision.stack.getItem()).tier.level) decision.reason = Reason.TIER;
        // Wizardry creates an NBT tag when asked about an untagged stack. Missing means zero.
        else if (decision.stack.hasTagCompound() && WandHelper.getCurrentCooldown(decision.stack) != 0)
            decision.reason = Reason.COOLDOWN;
        else decision.reason = Reason.MANA;
    }
}
