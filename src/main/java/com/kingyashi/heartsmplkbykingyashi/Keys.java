package com.kingyashi.heartsmplkbykingyashi;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = HeartSmp.MOD_ID, dist = Dist.CLIENT)
public class Keys {
    private static final KeyMapping FIRST = new KeyMapping("key.heartsmplkbykingyashi.ability1",
            InputConstants.KEY_F, KeyMapping.Category.MISC);
    private static final KeyMapping SECOND = new KeyMapping("key.heartsmplkbykingyashi.ability2",
            InputConstants.KEY_G, KeyMapping.Category.MISC);

    private static final KeyMapping SWITCH = new KeyMapping("key.heartsmplkbykingyashi.switch",
            InputConstants.KEY_R, KeyMapping.Category.MISC);

    public Keys(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(FIRST);
            event.register(SECOND);
            event.register(SWITCH);
        });
        // Stop F also swapping hands while both use the same key.
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> {
            var swap = Minecraft.getInstance().options.keySwapOffhand;
            if (FIRST.same(swap)) while (swap.consumeClick()) { }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            while (FIRST.consumeClick()) ClientPacketDistributor.sendToServer(new UseAbility(1));
            while (SECOND.consumeClick()) ClientPacketDistributor.sendToServer(new UseAbility(2));
            while (SWITCH.consumeClick()) ClientPacketDistributor.sendToServer(new UseAbility(3));
        });
    }
}
