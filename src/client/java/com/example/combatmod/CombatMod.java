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

    public static int delayMs = 500;

    public static int triggerKey = GLFW.GLFW_KEY_R;
    public static int bridgeKey = -1;
    private static boolean keyWasDown = false;
    private static long lastHit = 0;

    private static final ArrayDeque<Long> hits = new ArrayDeque<>();
    private static int elytraCooldown = 0;

    private static int maceStage = 0;
    private static int windCd = 0;
    private static int prevSlot = -1;
    private static boolean restorePitch = false;
    private static float savedPitch = 0f;

    private static int crystalTimer = 0;
    private static int crystalPrev = -1;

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

    private static void doAutoMace(Minecraft mc) {
        LocalPlayer p = mc.player;
        Inventory inv = p.getInventory();

        if (windCd > 0) windCd--;
        if (restorePitch) { p.setXRot(savedPitch); restorePitch = false; }

        boolean falling = !p.onGround() && p.getDeltaMovement().y < 0 && p.fallDistance > 1.0;
        LivingEntity near = nearest(mc, 6);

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
                    case 3 -> { attack(mc, t); maceStage = 4; }
                    default -> { }
                }
            }
        } else if (p.onGround() && windCd < 30) {
            maceStage = 0;
            if (prevSlot != -1) { inv.setSelectedSlot(prevSlot); prevSlot = -1; }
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
    }    private static boolean isAir(Minecraft mc, BlockPos pos) {
        return mc.level.getBlockState(pos).isAir();
    }

    private static boolean isSolid(Minecraft mc, BlockPos pos) {
        return !mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
    }

    private static void doAutoCrystal(Minecraft mc) {
        if (crystalTimer > 0) { crystalTimer--; return; }
        LocalPlayer p = mc.player;
        Inventory inv = p.getInventory();
        LivingEntity t = nearest(mc, 6);

        if (t == null) {
            if (crystalPrev != -1) { inv.setSelectedSlot(crystalPrev); crystalPrev = -1; }
            return;
        }

        var crystals = mc.level.getEntitiesOfClass(EndCrystal.class,
                t.getBoundingBox().inflate(3.5), c -> c.distanceTo(p) <= 4.5);
        if (!crystals.isEmpty()) {
            attack(mc, crystals.get(0));
            crystalTimer = 2;
            return;
        }

        int obsSlot = findHotbar(inv, s -> s.is(Items.OBSIDIAN));
        int crySlot = findHotbar(inv, s -> s.is(Items.END_CRYSTAL));
        if (obsSlot == -1 || crySlot == -1) return;

        BlockPos tp = t.blockPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos q = tp.offset(dx, 0, dz);
                if (p.getEyePosition().distanceTo(Vec3.atCenterOf(q)) > 4.5) continue;
                if (!isAir(mc, q.above()) || !isAir(mc, q.above(2))) continue;

                var st = mc.level.getBlockState(q);
                if (st.is(Blocks.OBSIDIAN) || st.is(Blocks.BEDROCK)) {
                    if (crystalPrev == -1) crystalPrev = inv.getSelectedSlot();
                    inv.setSelectedSlot(crySlot);
                    Vec3 hit = Vec3.atCenterOf(q).add(0, 0.5, 0);
                    mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, q, false));
                    p.swing(InteractionHand.MAIN_HAND);
                    crystalTimer = 2;
                    return;
                } else if (st.isAir() && isSolid(mc, q.below())) {
                    if (crystalPrev == -1) crystalPrev = inv.getSelectedSlot();
                    inv.setSelectedSlot(obsSlot);
                    BlockPos base = q.below();
                    Vec3 hit = Vec3.atCenterOf(base).add(0, 0.5, 0);
                    mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, base, false));
                    p.swing(InteractionHand.MAIN_HAND);
                    crystalTimer = 2;
                    return;
                }
            }
        }
    }

    private static void doBridge(Minecraft mc) {
        if (bridgeCd > 0) { bridgeCd--; return; }
        LocalPlayer p = mc.player;
        if (!(p.getMainHandItem().getItem() instanceof BlockItem)) return;
        if (!mc.mouseHandler.isRightPressed()) return;

        BlockPos below = p.blockPosition().below();
        if (!isAir(mc, below)) return;

        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = below.relative(d);
            if (!isAir(mc, n)) {
                Direction face = d.getOpposite();
                Vec3 hit = Vec3.atCenterOf(n).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
                mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, n, false));
                p.swing(InteractionHand.MAIN_HAND);
                bridgeCd = 1;
                return;
            }
        }

        BlockPos under = below.below();
        if (!isAir(mc, under)) {
            Vec3 hit = Vec3.atCenterOf(under).add(0, 0.5, 0);
            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, under, false));
            p.swing(InteractionHand.MAIN_HAND);
            bridgeCd = 1;
        }
    }
}
