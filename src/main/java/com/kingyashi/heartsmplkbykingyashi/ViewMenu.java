package com.kingyashi.heartsmplkbykingyashi;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.function.IntConsumer;

/** A chest screen nothing can be taken from. */
public class ViewMenu extends ChestMenu {
    private final IntConsumer onClick;

    public ViewMenu(int id, Inventory inventory, SimpleContainer box, IntConsumer onClick) {
        super(MenuType.GENERIC_9x3, id, inventory, box, 3);
        this.onClick = onClick;
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (type == ClickType.PICKUP) onClick.accept(slot);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }
}
