package com.mahghuuuls.jawms.mixin;

import electroblob.wizardry.item.ItemArtefact;
import electroblob.wizardry.item.IManaStoringItem;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.selectors.ElementNode;
import org.spongepowered.asm.mixin.injection.selectors.ITargetSelector;
import org.spongepowered.asm.mixin.injection.selectors.MemberMatcher;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemArtefactBytecodeContractTest {

    @Test
    void extractionFollowsHurtLambdasAndRequiresTheConsumerArguments() throws Exception {
        Redirect redirect = ItemArtefactMixin.class.getDeclaredMethod(
                "jawms$disableOriginalExtractionRecharge", IManaStoringItem.class, ItemStack.class,
                int.class, World.class, ItemStack.class).getAnnotation(Redirect.class);
        assertEquals(1, redirect.require());
        assertEquals(1, redirect.allow());
        assertEquals(1, redirect.method().length);
        ITargetSelector selector = MemberMatcher.parse(redirect.method()[0], null).validate();
        String consumer = "(Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;)V";
        ClassNode owner = new ClassNode();
        owner.name = "electroblob/wizardry/item/ItemArtefact";
        for (String suffix : new String[]{"26", "27", "103"}) {
            String name = "lambda$onLivingHurtEvent$" + suffix;
            assertTrue(matches(selector, owner, name, consumer));
            assertFalse(matches(selector, owner, "lambda$onPlayerTickEvent$" + suffix, consumer));
            assertFalse(matches(selector, owner, name + "other", consumer));
        }
    }

    private static boolean matches(ITargetSelector selector, ClassNode owner, String name, String desc) {
        MethodNode method = new MethodNode(Opcodes.ACC_STATIC, name, desc, null, null);
        return selector.match(ElementNode.of(owner, method)).isExactMatch();
    }

    @Test
    void pinnedHungerCastingBranchContainsBothRequiredAnchors() throws IOException {
        String resource = "/" + ItemArtefact.class.getName().replace('.', '/') + ".class";
        InputStream input = ItemArtefact.class.getResourceAsStream(resource);
        assertNotNull(input);
        Visitor visitor = new Visitor();
        try {
            new ClassReader(input).accept(visitor, 0);
        } finally {
            input.close();
        }
        assertTrue(visitor.methodFound);
        assertEquals(1, visitor.getManaCalls);
        assertEquals(1, visitor.foodLevelCalls);
        assertEquals(1, visitor.foodPaymentCalls);
        assertEquals(1, visitor.extractionMethods);
        assertEquals(1, visitor.extractionRechargeCalls);
    }

    private static final class Visitor extends ClassVisitor {
        private boolean methodFound;
        private int getManaCalls;
        private int foodLevelCalls;
        private int foodPaymentCalls;
        private int extractionMethods;
        private int extractionRechargeCalls;

        private Visitor() {
            super(Opcodes.ASM5);
        }

        @Override
        public MethodVisitor visitMethod(
                int access, String name, String descriptor, String signature, String[] exceptions
        ) {
            if (name.matches("lambda\\$onLivingHurtEvent\\$[0-9]+")
                    && "(Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;)V"
                    .equals(descriptor)) {
                extractionMethods++;
                return new MethodVisitor(Opcodes.ASM5) {
                    @Override
                    public void visitMethodInsn(
                            int opcode,
                            String owner,
                            String invokedName,
                            String invokedDescriptor,
                            boolean isInterface
                    ) {
                        if ("electroblob/wizardry/item/IManaStoringItem".equals(owner)
                                && "rechargeMana".equals(invokedName)
                                && "(Lnet/minecraft/item/ItemStack;I)V"
                                .equals(invokedDescriptor)) {
                            extractionRechargeCalls++;
                        }
                    }
                };
            }
            if (!"onSpellCastPreEvent".equals(name)
                    || !"(Lelectroblob/wizardry/event/SpellCastEvent$Pre;)V".equals(descriptor)) {
                return null;
            }
            methodFound = true;
            return new MethodVisitor(Opcodes.ASM5) {
                @Override
                public void visitMethodInsn(
                        int opcode,
                        String owner,
                        String invokedName,
                        String invokedDescriptor,
                        boolean isInterface
                ) {
                    if ("electroblob/wizardry/item/IManaStoringItem".equals(owner)
                            && "getMana".equals(invokedName)) {
                        getManaCalls++;
                    }
                    if ("net/minecraft/util/FoodStats".equals(owner)
                            && "getFoodLevel".equals(invokedName)
                            && "()I".equals(invokedDescriptor)) {
                        foodLevelCalls++;
                    }
                    if ("net/minecraft/util/FoodStats".equals(owner)
                            && "addStats".equals(invokedName)
                            && "(IF)V".equals(invokedDescriptor)) {
                        foodPaymentCalls++;
                    }
                }
            };
        }
    }
}
