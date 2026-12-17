package com.kingyashi.heartsmplkbykingyashi;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Authoritative ownership. No entry = available. Empty owner = one claimable item exists. */
public class Registry extends SavedData {
    public record Entry(String serial, String owner, String ownerName) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("serial").forGetter(Entry::serial),
                Codec.STRING.fieldOf("owner").forGetter(Entry::owner),
                Codec.STRING.fieldOf("ownerName").forGetter(Entry::ownerName)
        ).apply(i, Entry::new));
    }

    private static final Codec<Registry> CODEC = Codec.unboundedMap(Codec.STRING, Entry.CODEC)
            .xmap(Registry::new, r -> r.entries);
    private static final SavedDataType<Registry> TYPE =
            new SavedDataType<>("heartsmplkbykingyashi_registry", Registry::new, CODEC);

    private final Map<String, Entry> entries;

    public Registry() { entries = new HashMap<>(); }

    private Registry(Map<String, Entry> loaded) { entries = new HashMap<>(loaded); }

    public static Registry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Entry entry(Heart h) { return entries.get(h.id()); }

    public boolean owns(ServerPlayer p, Heart h) {
        Entry e = entry(h);
        return e != null && e.owner().equals(p.getStringUUID());
    }

    public java.util.List<Heart> owned(ServerPlayer p) {
        return java.util.Arrays.stream(Heart.values()).filter(h -> owns(p, h)).toList();
    }

    /** The heart the F and G keys use, or null if the player has none. */
    public Heart active(ServerPlayer p) {
        Entry chosen = entries.get("active:" + p.getStringUUID());
        Heart h = chosen == null ? null : Heart.byId(chosen.serial());
        if (h != null && owns(p, h)) return h;
        var mine = owned(p);
        return mine.isEmpty() ? null : mine.get(0);
    }

    public void select(MinecraftServer server, ServerPlayer p, Heart h) {
        entries.put("active:" + p.getStringUUID(), new Entry(h.id(), "", ""));
        save(server);
    }

    public void assign(MinecraftServer server, Heart h, ServerPlayer p) {
        Entry old = entry(h);
        String serial = old == null ? UUID.randomUUID().toString() : old.serial();
        put(server, h, new Entry(serial, p.getStringUUID(), p.getGameProfile().name()));
    }

    /** Creates a fresh serial for a dropped item, which invalidates every older copy. */
    public String release(MinecraftServer server, Heart h) {
        String serial = UUID.randomUUID().toString();
        put(server, h, new Entry(serial, "", ""));
        return serial;
    }

    /** True only the first time a player is given a starter heart. */
    public boolean firstHeart(MinecraftServer server, ServerPlayer p) {
        String key = "joined:" + p.getStringUUID();
        if (entries.containsKey(key)) return false;
        entries.put(key, new Entry("", "", ""));
        save(server);
        return true;
    }

    public void revoke(MinecraftServer server, Heart h) {
        entries.remove(h.id());
        save(server);
    }

    private void put(MinecraftServer server, Heart h, Entry e) {
        entries.put(h.id(), e);
        save(server);
    }

    private void save(MinecraftServer server) {
        setDirty();
        server.overworld().getDataStorage().saveAndJoin();
    }
}
