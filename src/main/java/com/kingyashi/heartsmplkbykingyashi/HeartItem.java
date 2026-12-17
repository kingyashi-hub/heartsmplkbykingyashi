package com.kingyashi.heartsmplkbykingyashi;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

public class HeartItem extends Item {
    private final Heart heart;

    public HeartItem(Heart heart, Properties properties) {
        super(properties);
        this.heart = heart;
    }

    public ItemStack stack(String serial) {
        ItemStack stack = new ItemStack(this);
        CompoundTag tag = new CompoundTag();
        tag.putString("serial", serial);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
        ItemStack stack = p.getItemInHand(hand);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        String serial = data == null ? "" : data.copyTag().getStringOr("serial", "");
        var server = p.level().getServer();
        Registry registry = Registry.get(server);
        Registry.Entry e = registry.entry(heart);
        stack.shrink(1);
        if (e == null || !e.owner().isEmpty() || !e.serial().equals(serial)) {
            p.sendSystemMessage(Component.literal("That heart was a powerless copy.").withStyle(ChatFormatting.RED));
        } else {
            registry.assign(server, heart, p);
            server.getPlayerList().broadcastSystemMessage(Component.literal(
                    p.getGameProfile().name() + " claimed the " + heart.title() + "!").withStyle(ChatFormatting.GOLD), false);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> out, TooltipFlag flag) {
        if (stack.has(DataComponents.LORE)) return;
        out.accept(Component.literal("Passive: " + heart.passive).withStyle(ChatFormatting.GRAY));
        out.accept(Component.literal("F: " + heart.first + "  G: " + heart.second).withStyle(ChatFormatting.AQUA));
        out.accept(Component.literal("Right-click to bind").withStyle(ChatFormatting.DARK_GRAY));
    }
}
