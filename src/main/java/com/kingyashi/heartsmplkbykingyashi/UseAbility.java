package com.kingyashi.heartsmplkbykingyashi;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record UseAbility(int slot) implements CustomPacketPayload {
    public static final Type<UseAbility> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(HeartSmp.MOD_ID, "use_ability"));
    public static final StreamCodec<ByteBuf, UseAbility> CODEC =
            ByteBufCodecs.VAR_INT.map(UseAbility::new, UseAbility::slot);

    @Override
    public Type<UseAbility> type() {
        return TYPE;
    }
}
