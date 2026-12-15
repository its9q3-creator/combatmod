package com.example.combatmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class CombatScreen extends Screen {
    private int listening = 0; // 0 = ولا شي، 1 = زر التريقر، 2 = زر البناء
    private Button keyButton;
    private Button bridgeButton;

    public CombatScreen() { super(Component.literal("Combat Menu")); }

    @Override
    protected void init() {
        int lx = width / 2 - 155, rx = width / 2 + 5, w = 150;
        int cy = height / 2 - 75;

        // ===== العمود الأيسر =====
        addRenderableWidget(Button.builder(label(), b -> {
            CombatMod.trigger = !CombatMod.trigger;
            b.setMessage(label());
        }).bounds(lx, cy, w, 20).build());

        keyButton = Button.builder(keyLabel(), b -> {
            listening = 1;
            b.setMessage(Component.literal("Press a key..."));
        }).bounds(lx, cy + 25, w, 20).build();
        addRenderableWidget(keyButton);

        addRenderableWidget(new AbstractSliderButton(lx, cy + 50, w, 20,
                Component.literal("Delay: " + CombatMod.delayMs + "ms"), (CombatMod.delayMs - 1) / 999.0) {
            @Override protected void updateMessage() {
                setMessage(Component.literal("Delay: " + (1 + (int) Math.round(value * 999)) + "ms"));
            }
            @Override protected void applyValue() {
                CombatMod.delayMs = 1 + (int) Math.round(value * 999);
            }
        });

        addRenderableWidget(new AbstractSliderButton(lx, cy + 75, w, 20,
                Component.literal("Hitbox: " + CombatMod.hitboxValue), CombatMod.hitboxValue / 100.0) {
            @Override protected void updateMessage() {
                setMessage(Component.literal("Hitbox: " + Math.round(value * 100)));
            }
            @Override protected void applyValue() {
                CombatMod.hitboxValue = (int) Math.round(value * 100);
            }
        });

        addRenderableWidget(Button.builder(cpsLabel(), b -> {
            CombatMod.showCps = !CombatMod.showCps;
            b.setMessage(cpsLabel());
        }).bounds(lx, cy + 100, w, 20).build());

        // ===== العمود الأيمن =====
        addRenderableWidget(Button.builder(maceLabel(), b -> {
            CombatMod.autoMace = !CombatMod.autoMace;
            b.setMessage(maceLabel());
        }).bounds(rx, cy, w, 20).build());

        addRenderableWidget(Button.builder(elytraLabel(), b -> {
            CombatMod.autoElytra = !CombatMod.autoElytra;
            b.setMessage(elytraLabel());
        }).bounds(rx, cy + 25, w, 20).build());

        addRenderableWidget(Button.builder(crystalLabel(), b -> {
            CombatMod.autoCrystal = !CombatMod.autoCrystal;
            b.setMessage(crystalLabel());
        }).bounds(rx, cy + 50, w, 20).build());

        bridgeButton = Button.builder(bridgeLabel(), b -> {
            listening = 2;
            b.setMessage(Component.literal("Press a key..."));
        }).bounds(rx, cy + 75, w, 20).build();
        addRenderableWidget(bridgeButton);

        // ===== إغلاق =====
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(width / 2 - 100, cy + 130, 200, 20).build());
    }

    // Backspace = بدون زر، Esc = إلغاء
    @Override
    public void tick() {
        super.tick();
        if (listening == 0) return;
        for (int k = GLFW.GLFW_KEY_SPACE; k <= GLFW.GLFW_KEY_LAST; k++) {
            if (InputConstants.isKeyDown(minecraft.getWindow(), k)) {
                int val = k;
                if (k == GLFW.GLFW_KEY_BACKSPACE) val = -1;
                if (k != GLFW.GLFW_KEY_ESCAPE) {
                    if (listening == 1) CombatMod.triggerKey = val;
                    else CombatMod.bridgeKey = val;
                }
                listening = 0;
                keyButton.setMessage(keyLabel());
                bridgeButton.setMessage(bridgeLabel());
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

    private Component crystalLabel() {
        return Component.literal("Auto Crystal: " + (CombatMod.autoCrystal ? "ON" : "OFF"));
    }

    private Component bridgeLabel() {
        return Component.literal("Bridge Key: " + CombatMod.keyName(CombatMod.bridgeKey));
    }

    private Component cpsLabel() {
        return Component.literal("Show CPS: " + (CombatMod.showCps ? "ON" : "OFF"));
    }
          }
