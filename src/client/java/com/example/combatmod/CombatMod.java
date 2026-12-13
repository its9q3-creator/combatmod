package com.example.combatmod;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.function.Predicate;

public class CombatMod implements ClientModInitializer {
    public static boolean trigger = true;
    public static boolean autoMace = false;
    public static boolean autoElytra = false;
    public static boolean showCps = true;

    public static int hitboxValue = 30;
    public static float hitbox() { return hitboxValue * 0.01f; }

    public static int triggerKey = GLFW.GLFW_KEY_R;
    private static boolean keyWasDown = false;

    private static final ArrayDeque<Long> hits = new ArrayDeque<>();
    private static int prevSlot = -1;
    private static int elytraCooldown = 0;

    private static Path cfgPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("combatmod.json");
    }

    public static void save() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("trigger", trigger);
            o.addProperty("autoMace", autoMace);
            o.addProperty("autoElytra", autoElytra);
            o.addProperty("showCps", showCps);
            o.addProperty("hitboxValue", hitboxValue);
            o.addProperty("triggerKey", triggerKey);
            Files.writeString(cfgPath(), new GsonBuilder().setPrettyPrinting().create().toJson(o));
        } catch (Exception ignored) { }
    }

    public static void load() {
        try {
            Path p = cfgPath();
            if (!Files.exists(p)) return;
            JsonObject o = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
            if (o.has("trigger")) trigger = o.get("trigger").getAsBoolean();
            if (o.has("autoMace")) autoMace = o.get("autoMace").getAsBoolean();
            if (o.has("autoElytra")) autoElytra = o.get("autoElytra").getAsBoolean();
            if (o.has("showCps")) showCps = o.get("showCps").getAsBoolean();
            if (o.has("hitboxValue")) hitboxValue = Math.max(0, Math.min(100, o.get("hitboxValue").getAsInt()));
            if (o.has("triggerKey")) triggerKey = o.get("triggerKey").getAsInt();
        } catch (Exception ignored) { }
    }

    public static int getCps() {
        long now = System.currentTimeMillis();
        while (!hits.isEmpty() && now - hits.peekFirst() > 1000) hits.pollFirst();
        return hits.size();
    }

    public static String keyName(int key) {
        if (key == -1) return "NONE";
        String n = GLFW.glfwGetKeyName(key, 0);
        if (n != null) return n.toUpperCase();
        return switch (key) {
            case GLFW.GLFW_KEY_SPACE -> "SPACE";
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "L-SHIFT";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "R-SHIFT";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "L-CTRL";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "R-CTRL";
            case GLFW.GLFW_KEY_LEFT_ALT -> "L-ALT";
            case GLFW.GLFW_KEY_RIGHT_ALT -> "R-ALT";
            case GLFW.GLFW_KEY_TAB -> "TAB";
            case GLFW.GLFW_KEY_CAPS_LOCK -> "CAPS";
            default -> "KEY " + key;
        };
    }

    @Override
    public void onInitializeClient() {
        load();

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("combatmod", "cps"), (graphics, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!showCps || mc.player == null || mc.options.hideGui) return;
            graphics.drawString(mc.font, "CPS: " + getCps(), 6, 6, 0xFFFFFFFF);
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null || mc.level == null) return;

            boolean w = InputConstants.isKeyDown(mc.getWindow(), GLFW.GLFW_KEY_W);
            boolean e = InputConstants.isKeyDown(mc.getWindow(), GLFW.GLFW_KEY_E);
            boolean r = InputConstants.isKeyDown(mc.getWindow(), GLFW.GLFW_KEY_R);
            boolean down = triggerKey != -1 && InputConstants.isKeyDown(mc.getWindow(), triggerKey);

            if (mc.screen == null && w && e && r) {
                keyWasDown = down;
                mc.setScreen(new CombatScreen());
                return;
            }

            if (down && !keyWasDown && mc.screen == null) {
                trigger = !trigger;
                mc.player.displayClientMessage(Component.literal("Trigger: " + (trigger ? "ON" : "OFF")), true);
                save();
            }
            keyWasDown = down;

            if (mc.screen != null) return;

            if (autoMace) doAutoMace(mc);
            if (autoElytra) doAutoElytra(mc);

            if (!trigger) return;
            if (!mc.player.getMainHandItem().is(ItemTags.SWORDS)) return;
            if (mc.hitResult instanceof EntityHitResult res
                    && res.getEntity() instanceof LivingEntity target && target.isAlive()
                    && mc.player.getAttackStrengthScale(0f) >= 0.95f) {
                mc.gameMode.attack(mc.player, target);
                mc.player.swing(InteractionHand.MAIN_HAND);
                hits.addLast(System.currentTimeMillis());
            }
        });
    }

    private static void doAutoMace(Minecraft mc) {
        LocalPlayer p = mc.player;
        Inventory inv = p.getInventory();
        boolean falling = p.fallDistance > 1.5 && !p.onGround();

        if (falling) {
            boolean enemyNear = !mc.level.getEntities(p, p.getBoundingBox().inflate(6),
                    en -> en instanceof LivingEntity le && le.isAlive()).isEmpty();

            if (enemyNear && !p.getMainHandItem().is(Items.MACE)) {
                for (int i = 0; i < 9; i++) {
                    if (inv.getItem(i).is(Items.MACE)) {
                        prevSlot = inv.getSelectedSlot();
                        inv.setSelectedSlot(i);
                        break;
                    }
                }
            }

            if (p.getMainHandItem().is(Items.MACE)
                    && mc.hitResult instanceof EntityHitResult res
                    && res.getEntity() instanceof LivingEntity target && target.isAlive()) {
                mc.gameMode.attack(p, target);
                p.swing(InteractionHand.MAIN_HAND);
            }
        } else if (prevSlot != -1 && p.onGround()) {
            inv.setSelectedSlot(prevSlot);
            prevSlot = -1;
        }
    }

    private static void doAutoElytra(Minecraft mc) {
        if (elytraCooldown > 0) { elytraCooldown--; return; }
        LocalPlayer p = mc.player;
        boolean wearing = p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);

        if (!p.onGround() && p.fallDistance > 3 && !wearing) {
            swapChest(mc, s -> s.is(Items.ELYTRA));
        } else if (p.onGround() && wearing) {
            swapChest(mc, s -> s.is(ItemTags.CHEST_ARMOR));
        }
    }

    private static void swapChest(Minecraft mc, Predicate<ItemStack> match) {
        LocalPlayer p = mc.player;
        AbstractContainerMenu m = p.inventoryMenu;
        for (int i = 9; i <= 44; i++) {
            if (match.test(m.getSlot(i).getItem())) {
                mc.gameMode.handleInventoryMouseClick(m.containerId, i, 0, ClickType.PICKUP, p);
                mc.gameMode.handleInventoryMouseClick(m.containerId, 6, 0, ClickType.PICKUP, p);
                mc.gameMode.handleInventoryMouseClick(m.containerId, i, 0, ClickType.PICKUP, p);
                elytraCooldown = 10;
                return;
            }
        }
    }
}
