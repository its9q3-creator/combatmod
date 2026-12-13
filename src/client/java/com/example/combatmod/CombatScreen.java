package com.example.combatmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class CombatScreen extends Screen {
    private boolean listening = false;
    private Button keyButton;

    public CombatScreen() { super(Component.literal("Combat Menu")); }

    @Override
    protected void init() {
        int cx = width / 2 - 100, cy = height / 2 - 90;

        addRenderableWidget(Button.builder(label(), b -> {
            CombatMod.trigger = !CombatMod.trigger;
            b.setMessage(label());
        }).bounds(cx, cy, 200, 20).build());

        keyButton = Button.builder(keyLabel(), b -> {
            listening = true;
            b.setMessage(Component.literal("Press a key..."));
        }).bounds(cx, cy + 30, 200, 20).build();
        addRenderableWidget(keyButton);

        addRenderableWidget(new AbstractSliderButton(cx, cy + 60, 200, 20,
                Component.literal("Hitbox: " + CombatMod.hitboxValue), CombatMod.hitboxValue / 100.0) {
            @Override protected void updateMessage() {
                setMessage(Component.literal("Hitbox: " + Math.round(value * 100)));
            }
            @Override protected void applyValue() {
                CombatMod.hitboxValue = (int) Math.round(value * 100);
            }
        });

        addRenderableWidget(Button.builder(maceLabel(), b -> {
            CombatMod.autoMace = !CombatMod.autoMace;
            b.setMessage(maceLabel());
        }).bounds(cx, cy + 90, 200, 20).build());

        addRenderableWidget(Button.builder(elytraLabel(), b -> {
            CombatMod.autoElytra = !CombatMod.autoElytra;
            b.setMessage(elytraLabel());
        }).bounds(cx, cy + 120, 200, 20).build());

        addRenderableWidget(Button.builder(cpsLabel(), b -> {
            CombatMod.showCps = !CombatMod.showCps;
            b.setMessage(cpsLabel());
        }).bounds(cx, cy + 150, 200, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(cx, cy + 180, 200, 20).build());
    }

    @Override
    public void tick() {
        super.tick();
        if (!listening) return;
        for (int k = GLFW.GLFW_KEY_SPACE; k <= GLFW.GLFW_KEY_LAST; k++) {
            if (InputConstants.isKeyDown(minecraft.getWindow(), k)) {
                if (k == GLFW.GLFW_KEY_BACKSPACE) CombatMod.triggerKey = -1;
                else if (k != GLFW.GLFW_KEY_ESCAPE) CombatMod.triggerKey = k;
                listening = false;
                keyButton.setMessage(keyLabel());
                return;
            }
        }
    }

    @Override
    public void removed() {
        super.removed();
        CombatMod.save();
    }

    private Component label() {
        return Component.literal("Trigger: " + (CombatMod.trigger ? "ON" : "OFF"));
    }

    private Component keyLabel() {
        return Component.literal("Trigger Key: " + CombatMod.keyName(CombatMod.triggerKey));
    }

    private Component maceLabel() {
        return Component.literal("Auto Mace: " + (CombatMod.autoMace ? "ON" : "OFF"));
    }

    private Component elytraLabel() {
        return Component.literal("Auto Elytra: " + (CombatMod.autoElytra ? "ON" : "OFF"));
    }

    private Component cpsLabel() {
        return Component.literal("Show CPS: " + (CombatMod.showCps ? "ON" : "OFF"));
    }
                         }
