package com.kingyashi.heartsmplkbykingyashi;

import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Abilities {
    static final Map<String, Long> COOLDOWNS = new HashMap<>();

    /** Returns seconds left, or 0 if the ability was cast. */
    static long cast(ServerPlayer p, Heart h, int slot) {
        ServerLevel level = p.level();
        long now = level.getServer().getTickCount();
        String key = p.getStringUUID() + h.id() + slot;
        long left = COOLDOWNS.getOrDefault(key, 0L) - now;
        if (left > 0) return (left + 19) / 20;

        boolean a = slot == 1;
        int seconds = a ? 20 : 45;
        switch (h) {
            case AIR -> { if (a) launch(p, p.getLookAngle().scale(1.8)); else { launch(p, new Vec3(0, 1.3, 0)); buff(p, MobEffects.SLOW_FALLING, 8, 0); } }
            case DIAMOND -> { if (a) { buff(p, MobEffects.RESISTANCE, 6, 2); buff(p, MobEffects.ABSORPTION, 15, 1); } else hit(p, 6, 8); }
            case STRENGTH -> { if (a) buff(p, MobEffects.STRENGTH, 8, 2); else for (var t : hit(p, 6, 8)) push(t, new Vec3(0, 0.9, 0)); }
            case FIRE -> { if (a) for (var t : hit(p, 7, 6)) t.igniteForSeconds(6); else { launch(p, p.getLookAngle().scale(1.4)); buff(p, MobEffects.SPEED, 6, 2); } }
            case CREEPER -> { if (a) for (var t : hit(p, 6, 10)) away(p, t, 1.4); else { launch(p, p.getLookAngle().scale(1.2).add(0, 0.8, 0)); buff(p, MobEffects.SLOW_FALLING, 5, 0); } }
            case ENDER -> { if (a) blink(p, 12); else for (var t : hit(p, 10, 4)) away(p, t, -1.2); }
            case ICE -> { if (a) for (var t : hit(p, 7, 5)) { debuff(t, MobEffects.SLOWNESS, 6, 3); t.setTicksFrozen(300); } else { buff(p, MobEffects.RESISTANCE, 8, 1); buff(p, MobEffects.ABSORPTION, 20, 2); } }
            case LIGHTNING -> { if (a) for (var t : hit(p, 9, 4)) bolt(level, t); else { buff(p, MobEffects.SPEED, 10, 3); buff(p, MobEffects.HASTE, 10, 1); } }
            case VAMPIRE -> { if (a) p.heal(hit(p, 6, 6).size() * 3F); else { buff(p, MobEffects.SPEED, 12, 1); buff(p, MobEffects.STRENGTH, 12, 0); buff(p, MobEffects.NIGHT_VISION, 30, 0); } }
            case NATURE -> { if (a) { p.heal(10); buff(p, MobEffects.REGENERATION, 8, 1); } else for (var t : hit(p, 8, 3)) { debuff(t, MobEffects.SLOWNESS, 5, 6); debuff(t, MobEffects.POISON, 5, 0); } }
            case SHADOW -> { if (a) { blink(p, 8); buff(p, MobEffects.INVISIBILITY, 4, 0); } else for (var t : hit(p, 8, 4)) debuff(t, MobEffects.DARKNESS, 6, 0); }
            case INFERNO -> { if (a) for (var t : hit(p, 8, 12)) t.igniteForSeconds(8); else { buff(p, MobEffects.STRENGTH, 10, 2); buff(p, MobEffects.SPEED, 10, 1); } }
            case ABYSS -> { if (a) for (var t : hit(p, 9, 8)) away(p, t, 1.8); else for (var t : hit(p, 8, 4)) { debuff(t, MobEffects.SLOWNESS, 5, 9); debuff(t, MobEffects.WEAKNESS, 5, 1); } }
            case SOUL -> { if (a) p.heal(hit(p, 8, 8).size() * 4F); else for (var t : hit(p, 9, 10)) debuff(t, MobEffects.WITHER, 6, 1); }
            case ARCANE -> { if (a) hit(p, 12, 10); else for (var t : hit(p, 8, 12)) push(t, new Vec3(0, 0.8, 0)); }
            case VOID -> { if (a) { for (var t : hit(p, 10, 8)) away(p, t, -1.5); seconds = 25; } else { for (var t : hit(p, 10, 14)) { debuff(t, MobEffects.LEVITATION, 3, 1); debuff(t, MobEffects.WEAKNESS, 8, 1); } seconds = 90; } }
        }
        if (Registry.get(level.getServer()).owns(p, Heart.VOID) && (h == Heart.ENDER || h == Heart.SHADOW) && a) seconds = seconds * 7 / 10;
        COOLDOWNS.put(key, now + seconds * 20L);
        effects(p, h);
        return 0;
    }

    static void buff(LivingEntity e, Holder<MobEffect> effect, int seconds, int amplifier) {
        e.addEffect(new MobEffectInstance(effect, seconds * 20, amplifier));
    }

    private static void debuff(LivingEntity e, Holder<MobEffect> effect, int seconds, int amplifier) {
        buff(e, effect, seconds, amplifier);
    }

    private static List<LivingEntity> hit(ServerPlayer p, double radius, float damage) {
        List<LivingEntity> targets = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                t -> t != p && t.isAlive() && (!(t instanceof Player o) || p.canHarmPlayer(o)));
        for (LivingEntity t : targets) t.hurtServer(p.level(), p.damageSources().indirectMagic(p, p), damage);
        return targets;
    }

    private static void push(LivingEntity e, Vec3 v) {
        e.push(v.x, v.y, v.z);
        e.hurtMarked = true;
    }

    private static void launch(ServerPlayer p, Vec3 v) { push(p, v); }

    private static void away(ServerPlayer p, LivingEntity t, double strength) {
        Vec3 d = t.position().subtract(p.position()).normalize().scale(strength);
        push(t, d.add(0, 0.3, 0));
    }

    private static void blink(ServerPlayer p, int distance) {
        Vec3 look = p.getLookAngle(), best = Vec3.ZERO;
        for (int i = 1; i <= distance; i++) {
            Vec3 next = look.scale(i);
            if (!p.level().noCollision(p, p.getBoundingBox().move(next))) break;
            best = next;
        }
        p.teleportTo(p.getX() + best.x, p.getY() + best.y, p.getZ() + best.z);
    }

    private static void bolt(ServerLevel level, LivingEntity t) {
        var bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
        if (bolt == null) return;
        bolt.snapTo(t.getX(), t.getY(), t.getZ());
        level.addFreshEntity(bolt);
    }

    private static void effects(ServerPlayer p, Heart h) {
        SimpleParticleType particle = switch (h) {
            case AIR -> ParticleTypes.CLOUD;
            case DIAMOND, STRENGTH -> ParticleTypes.CRIT;
            case FIRE, INFERNO -> ParticleTypes.FLAME;
            case CREEPER -> ParticleTypes.EXPLOSION;
            case ENDER -> ParticleTypes.PORTAL;
            case ICE -> ParticleTypes.SNOWFLAKE;
            case LIGHTNING -> ParticleTypes.ELECTRIC_SPARK;
            case VAMPIRE -> ParticleTypes.DAMAGE_INDICATOR;
            case NATURE -> ParticleTypes.HAPPY_VILLAGER;
            case SHADOW -> ParticleTypes.LARGE_SMOKE;
            case ABYSS -> ParticleTypes.SPLASH;
            case SOUL -> ParticleTypes.SOUL;
            case ARCANE -> ParticleTypes.ENCHANT;
            case VOID -> ParticleTypes.REVERSE_PORTAL;
        };
        SoundEvent sound = switch (h) {
            case AIR, NATURE, ARCANE, DIAMOND -> SoundEvents.EVOKER_CAST_SPELL;
            case FIRE, INFERNO -> SoundEvents.BLAZE_SHOOT;
            case ENDER, SHADOW, VOID -> SoundEvents.ENDERMAN_TELEPORT;
            case ICE, ABYSS -> SoundEvents.PLAYER_HURT_FREEZE;
            case STRENGTH, CREEPER, LIGHTNING -> SoundEvents.ANVIL_LAND;
            case VAMPIRE, SOUL -> SoundEvents.WITHER_SHOOT;
        };
        p.level().sendParticles(particle, p.getX(), p.getY() + 1, p.getZ(), 60, 2, 1, 2, 0.05);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, 1F, 1F);
    }
}
