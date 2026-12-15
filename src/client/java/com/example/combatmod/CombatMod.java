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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.function.Predicate;

public class CombatMod implements ClientModInitializer {
    public static boolean trigger = true;
    public static boolean autoMace = false;
    public static boolean autoElytra = false;
    public static boolean autoCrystal = false;
    public static boolean showCps = true;

    public static int hitboxValue = 30;
    public static float hitbox() { return hitboxValue * 0.01f; }

    // ديلاي التريقر بالملي ثانية (1 - 1000). أقل من 10 = ما يضرب
    public static int delayMs = 500;

    public static int triggerKey = GLFW.GLFW_KEY_R;
    public static int bridgeKey = -1;
    private static boolean keyWasDown = false;
    private static long lastHit = 0;

    private static final ArrayDeque<Long> hits = new ArrayDeque<>();
    private static int elytraCooldown = 0;

    // أوتو ميس
    private static int maceStage = 0;
    private static int windCd = 0;
    private static int prevSlot = -1;
    private static boolean restorePitch = false;
    private static float savedPitch = 0f;

    // أوتو كرستال
    private static int crystalTimer = 0;
    private static int crystalPrev = -1;

    // بناء سريع
    private static int bridgeCd = 0;

    private static Path cfgPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("combatmod.json");
    }

    public static void save() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("trigger", trigger);
            o.addProperty("autoMace", autoMace);
            o.addProperty("autoElytra", autoElytra);
            o.addProperty("autoCrystal", autoCrystal);
            o.addProperty("showCps", showCps);
            o.addProperty("hitboxValue", hitboxValue);
            o.addProperty("delayMs", delayMs);
            o.addProperty("triggerKey", triggerKey);
            o.addProperty("bridgeKey", bridgeKey);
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
            if (o.has("autoCrystal")) autoCrystal = o.get("autoCrystal").getAsBoolean();
            if (o.has("showCps")) showCps = o.get("showCps").getAsBoolean();
            if (o.has("hitboxValue")) hitboxValue = Math.max(0, Math.min(100, o.get("hitboxValue").getAsInt()));
            if (o.has("delayMs")) delayMs = Math.max(1, Math.min(1000, o.get("delayMs").getAsInt()));
            if (o.has("triggerKey")) triggerKey = o.get("triggerKey").getAsInt();
            if (o.has("bridgeKey")) bridgeKey = o.get("bridgeKey").getAsInt();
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

    // التريقر يضرب بأي شي ما عدا: أكل، فيروورك، ترايدنت، واليد الفاضية
    private static boolean canTriggerWith(ItemStack s) {
        if (s.isEmpty()) return false;
        if (s.has(DataComponents.FOOD)) return false;
        return !(s.is(Items.FIREWORK_ROCKET) || s.is(Items.TRIDENT)
                || s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE));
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
            if (autoCrystal) doAutoCrystal(mc);
            if (bridgeKey != -1 && InputConstants.isKeyDown(mc.getWindow(), bridgeKey)) doBridge(mc);

            // التريقر
            if (!trigger) return;
            if (delayMs < 10) return;
            if (!canTriggerWith(mc.player.getMainHandItem())) return;

            long now = System.currentTimeMillis();
            if (now - lastHit < delayMs) return;

            if (mc.hitResult instanceof EntityHitResult res
                    && res.getEntity() instanceof LivingEntity target && target.isAlive()) {
                attack(mc, target);
                lastHit = now;
                hits.addLast(now);
            }
        });
    }

    // ===== أدوات مساعدة =====
    private static void attack(Minecraft mc, Entity target) {
        mc.gameMode.attack(mc.player, target);
        mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private static int findHotbar(Inventory inv, Predicate<ItemStack> m) {
        for (int i = 0; i < 9; i++) if (m.test(inv.getItem(i))) return i;
        return -1;
    }

    private static LivingEntity nearest(Minecraft mc, double range) {
        LocalPlayer p = mc.player;
        LivingEntity best = null;
        double bd = range * range;
        for (Entity en : mc.level.getEntities(p, p.getBoundingBox().inflate(range),
                x -> x instanceof LivingEntity le && le.isAlive() && !(x instanceof ArmorStand))) {
            double d = en.distanceToSqr(p);
            if (d < bd) { bd = d; best = (LivingEntity) en; }
        }
        return best;
    }

    // ===== أوتو ميس: ويند تشارج ثم فأس ثم ميس (ستن سلام) =====
    private static void doAutoMace(Minecraft mc) {
        LocalPlayer p = mc.player;
        Inventory inv = p.getInventory();

        if (windCd > 0) windCd--;
        if (restorePitch) { p.setXRot(savedPitch); restorePitch = false; }

        boolean falling = !p.onGround() && p.getDeltaMovement().y < 0 && p.fallDistance > 1.0;
        LivingEntity near = nearest(mc, 6);

        // الإطلاق بالويند تشارج
        if (p.onGround() && near != null && windCd == 0 && maceStage == 0) {
            int wc = findHotbar(inv, s -> s.is(Items.WIND_CHARGE));
            int mace = findHotbar(inv, s -> s.is(Items.MACE));
            if (wc != -1 && mace != -1) {
                if (prevSlot == -1) prevSlot = inv.getSelectedSlot();
                inv.setSelectedSlot(wc);
                savedPitch = p.getXRot();
                p.setXRot(90f);
                restorePitch = true;
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                windCd = 40;
                return;
            }
        }

        // النزول: فأس ثم ميس
        if (falling && near != null) {
            if (mc.hitResult instanceof EntityHitResult res
                    && res.getEntity() instanceof LivingEntity t && t.isAlive()) {
                int axe = findHotbar(inv, s -> s.is(ItemTags.AXES));
                int mace = findHotbar(inv, s -> s.is(Items.MACE));
                switch (maceStage) {
                    case 0 -> {
                        if (prevSlot == -1) prevSlot = inv.getSelectedSlot();
                        if (axe != -1) { inv.setSelectedSlot(axe); maceStage = 1; }
                        else if (mace != -1) { inv.setSelectedSlot(mace); maceStage = 3; }
                    }
                    case 1 -> { attack(mc, t); maceStage = 2; }
                    case 2 -> { if (mace != -1) inv.setSelectedSlot(mace); maceStage = 3; }
