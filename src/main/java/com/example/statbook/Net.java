package com.example.statbook;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public class Net {
    // Сервер -> клиент: данные для окна книги
    public record Stats(boolean open, String name, int level, int xp, int need, String title, int[] kills)
            implements CustomPacketPayload {
        public static final Type<Stats> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath("statbook", "stats"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Stats> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.open());
                    buf.writeUtf(p.name());
                    buf.writeVarInt(p.level());
                    buf.writeVarInt(p.xp());
                    buf.writeVarInt(p.need());
                    buf.writeUtf(p.title());
                    buf.writeVarIntArray(p.kills());
                },
                buf -> new Stats(buf.readBoolean(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readUtf(), buf.readVarIntArray()));

        @Override
        public Type<Stats> type() {
            return TYPE;
        }
    }

    // Клиент -> сервер: надеть титул
    public record Equip(String id) implements CustomPacketPayload {
        public static final Type<Equip> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath("statbook", "equip"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Equip> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeUtf(p.id()),
                buf -> new Equip(buf.readUtf()));

        @Override
        public Type<Equip> type() {
            return TYPE;
        }
    }
}
