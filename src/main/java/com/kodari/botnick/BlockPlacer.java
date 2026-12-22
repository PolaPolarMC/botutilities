package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Set;

final class BlockPlacer {
    private static final Set<String> BRIDGE_SAFE = Set.of(
            "COBBLESTONE", "DIRT", "STONE", "NETHERRACK", "ANDESITE", "DIORITE", "GRANITE",
            "DEEPSLATE", "TUFF", "OAK_PLANKS", "SPRUCE_PLANKS");

    private BlockPlacer() {
    }

    static boolean place(Player bot, Block target) {
        if (target == null || bot == null) return false;
        if (!target.isEmpty() && !target.isReplaceable()) return false;
        PlayerInventory inv = bot.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getAmount() <= 0 || !usable(stack.getType())) continue;

            BlockState replaced = target.getState();
            // The "against" block is the block this placement is made against.
            // For a bridge block placed under the bot, the support is the block BELOW the target.
            Block against = target.getRelative(0, -1, 0);

            // Fire the event BEFORE mutating the world. Region plugins, anti-cheat,
            // and protection listeners rely on getBlock() showing the pre-state and
            // getBlockAgainst() showing the support block.
            BlockPlaceEvent event = new BlockPlaceEvent(
                    target, replaced, against, stack, bot, true, EquipmentSlot.HAND);
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled() || !event.canBuild()) return false;

            target.setType(stack.getType(), false);
            stack.setAmount(stack.getAmount() - 1);
            inv.setItem(i, stack.getAmount() > 0 ? stack : null);
            return true;
        }
        return false;
    }

    static boolean usable(Material m) {
        return m != null && BRIDGE_SAFE.contains(m.name());
    }
}