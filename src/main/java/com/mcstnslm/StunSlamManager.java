package com.mcstnslm;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public class StunSlamManager {
    // Legit-looking tick delays (1 tick = 50ms) instead of a 1-tick/instant swap
    private static final int HIT_TO_SWAP_DELAY_TICKS = 2;
    private static final int SWAP_TO_HIT_DELAY_TICKS = 2;
    private static final double FALL_THRESHOLD_BLOCKS = 9.0;
    private static final double MAX_ATTACK_DISTANCE_SQ = 4.5 * 4.5;

    private enum Step {
        IDLE,
        SWAP_TO_AXE,
        ATTACK_WITH_AXE,
        SWAP_TO_MACE,
        ATTACK_WITH_MACE
    }

    private Step currentStep = Step.IDLE;
    private int ticksRemaining = 0;
    private int targetEntityId = -1;
    private int plannedAxeSlot = -1;
    private boolean shouldFollowWithMace = false;
    private boolean isModAttacking = false;

    public InteractionResult onAttackEntity(
            Player player,
            Level level,
            InteractionHand hand,
            Entity entity,
            @Nullable EntityHitResult hitResult
    ) {
        if (isModAttacking) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.player == null || player != client.player || client.gameMode == null) {
            return InteractionResult.PASS;
        }
        if (!(entity instanceof Player targetPlayer) || targetPlayer == player || !targetPlayer.isAlive()) {
            return InteractionResult.PASS;
        }
        if (currentStep != Step.IDLE) {
            return InteractionResult.PASS;
        }

        LocalPlayer localPlayer = client.player;
        Inventory inventory = localPlayer.getInventory();
        ItemStack held = localPlayer.getMainHandItem();
        boolean targetBlocking = targetPlayer.isBlocking();

        int maceSlot = findBestMaceSlot(inventory, level, localPlayer);
        int axeSlot = findAxeSlot(inventory);

        // 1. Holding an Axe: if opponent is blocking with a shield, let axe hit break shield,
        //    then swap to Mace (if present) for a legit-paced stun slam. If no mace, just break shield.
        if (held.is(ItemTags.AXES)) {
            if (!targetBlocking || maceSlot == -1) {
                return InteractionResult.PASS;
            }
            scheduleMaceAfterAxeHit(targetPlayer.getId());
            return InteractionResult.PASS;
        }

        // 2. Holding a Spear: if opponent is blocking with a shield, swap to Axe to break shield,
        //    then swap to Mace (if present) for a stun slam. If no mace, just break shield with Axe.
        if (held.is(ItemTags.SPEARS)) {
            if (!targetBlocking || axeSlot == -1) {
                return InteractionResult.PASS;
            }
            scheduleAxeThenOptionalMace(targetPlayer.getId(), axeSlot, maceSlot != -1);
            return InteractionResult.FAIL;
        }

        // 3. Holding a Sword:
        //    - If opponent is blocking with a shield and Mace is present (+ Axe to break shield): stun slam.
        //    - If opponent is NOT blocking with a shield and Mace is present: swap to Mace normally.
        if (held.is(ItemTags.SWORDS)) {
            if (maceSlot == -1) {
                return InteractionResult.PASS;
            }
            if (targetBlocking) {
                if (axeSlot == -1) {
                    return InteractionResult.PASS;
                }
                scheduleAxeThenOptionalMace(targetPlayer.getId(), axeSlot, true);
                return InteractionResult.FAIL;
            } else {
                scheduleDirectMace(targetPlayer.getId());
                return InteractionResult.FAIL;
            }
        }

        return InteractionResult.PASS;
    }

    public void onClientTick(Minecraft client) {
        if (currentStep == Step.IDLE) {
            return;
        }
        LocalPlayer player = client.player;
        if (player == null || client.level == null || client.gameMode == null) {
            reset();
            return;
        }

        if (ticksRemaining > 0) {
            ticksRemaining--;
            return;
        }

        Entity target = client.level.getEntity(targetEntityId);
        if (!(target instanceof Player targetPlayer) || !targetPlayer.isAlive()) {
            reset();
            return;
        }

        Inventory inventory = player.getInventory();

        switch (currentStep) {
            case SWAP_TO_AXE -> {
                if (plannedAxeSlot < 0 || plannedAxeSlot >= 9 || !inventory.getItem(plannedAxeSlot).is(ItemTags.AXES)) {
                    reset();
                    return;
                }
                inventory.setSelectedSlot(plannedAxeSlot);
                currentStep = Step.ATTACK_WITH_AXE;
                ticksRemaining = SWAP_TO_HIT_DELAY_TICKS;
            }
            case ATTACK_WITH_AXE -> {
                if (player.distanceToSqr(targetPlayer) > MAX_ATTACK_DISTANCE_SQ) {
                    reset();
                    return;
                }
                performClientAttack(client, player, targetPlayer);
                if (shouldFollowWithMace && findBestMaceSlot(inventory, client.level, player) != -1) {
                    currentStep = Step.SWAP_TO_MACE;
                    ticksRemaining = HIT_TO_SWAP_DELAY_TICKS;
                } else {
                    reset();
                }
            }
            case SWAP_TO_MACE -> {
                int maceSlot = findBestMaceSlot(inventory, client.level, player);
                if (maceSlot == -1) {
                    reset();
                    return;
                }
                inventory.setSelectedSlot(maceSlot);
                currentStep = Step.ATTACK_WITH_MACE;
                ticksRemaining = SWAP_TO_HIT_DELAY_TICKS;
            }
            case ATTACK_WITH_MACE -> {
                if (player.distanceToSqr(targetPlayer) <= MAX_ATTACK_DISTANCE_SQ
                        && player.getMainHandItem().is(Items.MACE)) {
                    performClientAttack(client, player, targetPlayer);
                }
                reset();
            }
            case IDLE -> {
            }
        }
    }

    private void performClientAttack(Minecraft client, LocalPlayer player, Player target) {
        if (client.gameMode == null) {
            return;
        }
        isModAttacking = true;
        try {
            client.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND);
        } finally {
            isModAttacking = false;
        }
    }

    private void scheduleMaceAfterAxeHit(int entityId) {
        this.targetEntityId = entityId;
        this.plannedAxeSlot = -1;
        this.shouldFollowWithMace = true;
        this.currentStep = Step.SWAP_TO_MACE;
        this.ticksRemaining = HIT_TO_SWAP_DELAY_TICKS;
    }

    private void scheduleAxeThenOptionalMace(int entityId, int axeSlot, boolean followWithMace) {
        this.targetEntityId = entityId;
        this.plannedAxeSlot = axeSlot;
        this.shouldFollowWithMace = followWithMace;
        this.currentStep = Step.SWAP_TO_AXE;
        this.ticksRemaining = 1;
    }

    private void scheduleDirectMace(int entityId) {
        this.targetEntityId = entityId;
        this.plannedAxeSlot = -1;
        this.shouldFollowWithMace = true;
        this.currentStep = Step.SWAP_TO_MACE;
        this.ticksRemaining = 1;
    }

    private void reset() {
        this.currentStep = Step.IDLE;
        this.ticksRemaining = 0;
        this.targetEntityId = -1;
        this.plannedAxeSlot = -1;
        this.shouldFollowWithMace = false;
    }

    private int findAxeSlot(Inventory inventory) {
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).is(ItemTags.AXES)) {
                return i;
            }
        }
        return -1;
    }

    private int findBestMaceSlot(Inventory inventory, Level level, LocalPlayer player) {
        Optional<Registry<Enchantment>> enchantRegistryOpt = level.registryAccess().lookup(Registries.ENCHANTMENT);
        Holder<Enchantment> densityHolder = enchantRegistryOpt
                .flatMap(reg -> reg.get(Enchantments.DENSITY))
                .orElse(null);
        Holder<Enchantment> breachHolder = enchantRegistryOpt
                .flatMap(reg -> reg.get(Enchantments.BREACH))
                .orElse(null);

        int bestDensitySlot = -1;
        int bestDensityLevel = 0;
        int bestBreachSlot = -1;
        int bestBreachLevel = 0;
        int plainMaceSlot = -1;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(Items.MACE)) {
                continue;
            }

            int densityLevel = densityHolder != null ? EnchantmentHelper.getItemEnchantmentLevel(densityHolder, stack) : 0;
            int breachLevel = breachHolder != null ? EnchantmentHelper.getItemEnchantmentLevel(breachHolder, stack) : 0;

            if (densityLevel > bestDensityLevel) {
                bestDensityLevel = densityLevel;
                bestDensitySlot = i;
            }
            if (breachLevel > bestBreachLevel) {
                bestBreachLevel = breachLevel;
                bestBreachSlot = i;
            }
            if (plainMaceSlot == -1) {
                plainMaceSlot = i;
            }
        }

        if (plainMaceSlot == -1) {
            return -1;
        }

        boolean isFalling = !player.onGround()
                && !player.isInWater()
                && !player.isFallFlying()
                && (player.fallDistance > 1.5 || player.getDeltaMovement().y < -0.08);

        if (isFalling) {
            if (player.fallDistance < FALL_THRESHOLD_BLOCKS) {
                // Fell less than 9 blocks -> prefer Breach, fallback to Density, then any mace
                if (bestBreachSlot != -1) return bestBreachSlot;
                if (bestDensitySlot != -1) return bestDensitySlot;
                return plainMaceSlot;
            } else {
                // Fell 9+ blocks -> prefer Density, fallback to Breach, then any mace
                if (bestDensitySlot != -1) return bestDensitySlot;
                if (bestBreachSlot != -1) return bestBreachSlot;
                return plainMaceSlot;
            }
        }

        // Default / non-falling -> prefer Density, fallback to Breach, then any mace
        if (bestDensitySlot != -1) return bestDensitySlot;
        if (bestBreachSlot != -1) return bestBreachSlot;
        return plainMaceSlot;
    }
}
