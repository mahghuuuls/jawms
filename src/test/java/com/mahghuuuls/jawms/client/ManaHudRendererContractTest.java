package com.mahghuuuls.jawms.client;

import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManaHudRendererContractTest {

    @Test void cancellationPrecedesOwnershipAndBothGateNativeSettings() throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(ManaHudRenderer.class.getResourceAsStream("ManaHudRenderer.class"))
                .accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        MethodNode render = node.methods.stream().filter(m -> m.name.equals("render")).findFirst().get();
        java.util.List<String> calls = new java.util.ArrayList<>();
        for (AbstractInsnNode instruction : render.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode)) continue;
            String name = ((MethodInsnNode) instruction).name;
            if (name.equals("current")) {
                calls.add(name);
                break;
            }
            if (name.equals("post") || name.equals("getAsBoolean")) {
                calls.add(name);
                JumpInsnNode jump = (JumpInsnNode) instruction.getNext();
                assertEquals(Opcodes.IFNE, jump.getOpcode());
                assertEquals(Opcodes.RETURN, name.equals("post")
                        ? jump.label.getNext().getOpcode() : jump.getNext().getNext().getOpcode());
            }
        }
        assertEquals(java.util.Arrays.asList("post", "getAsBoolean", "current"), calls);
    }

    @Test
    void rendererUsesThePreVanillaChatBoundaryAndReceivesCanceledChatEvents()
            throws NoSuchMethodException {
        Method render = ManaHudRenderer.class.getDeclaredMethod(
                "render",
                RenderGameOverlayEvent.Chat.class
        );
        SubscribeEvent subscription = render.getAnnotation(SubscribeEvent.class);

        assertEquals(void.class, render.getReturnType());
        assertTrue(subscription.receiveCanceled());
    }
}
