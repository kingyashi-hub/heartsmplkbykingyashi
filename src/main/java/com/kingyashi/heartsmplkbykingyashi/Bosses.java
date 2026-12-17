package com.kingyashi.heartsmplkbykingyashi;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** Five bosses built on enlarged vanilla mobs. */
final class Bosses {
    private static final String TAG = "heartsmp_boss";

    enum Type {
        TITAN("Infernal Titan", Heart.INFERNO, 400, 3.0, 12, 3),
        LEVIATHAN("Abyssal Leviathan", Heart.ABYSS, 450, 2.0, 10, 3),
        GUARDIAN("Soul Guardian", Heart.SOUL, 500, 2.5, 12, 3),
        ARCANIST("Ancient Arcanist", Heart.ARCANE, 450, 2.0, 11, 3),
        EMPEROR("Void Emperor", Heart.VOID, 800, 3.5, 16, 4);

        final String title;
        final Heart reward;
        final double health, scale;
        final float damage;
        final int phases;

        Type(String title, Heart reward, double health, double scale, float damage, int phases) {
            this.title = title;
            this.reward = reward;
            this.health = health;
            this.scale = scale;
            this.damage = damage;
            this.phases = phases;
        }

        String id() { return name().toLowerCase(Locale.ROOT); }

        EntityType<? extends Mob> body() {
            return switch (this) {
                case TITAN -> EntityType.HUSK;
                case LEVIATHAN -> EntityType.ELDER_GUARDIAN;
                case GUARDIAN -> EntityType.WITHER_SKELETON;
                case ARCANIST -> EntityType.EVOKER;
                case EMPEROR -> EntityType.VINDICATOR;
            };
        }

        EntityType<? extends Mob> minion() {
            return switch (this) {
                case TITAN -> EntityType.BLAZE;
                case LEVIATHAN -> EntityType.DROWNED;
                case GUARDIAN, ARCANIST -> EntityType.VEX;
                case EMPEROR -> EntityType.ENDERMITE;
            };
        }

        SimpleParticleType particle() {
            return switch (this) {
                case TITAN -> ParticleTypes.FLAME;
                case LEVIATHAN -> ParticleTypes.SPLASH;
                case GUARDIAN -> ParticleTypes.SOUL_FIRE_FLAME;
                case ARCANIST -> ParticleTypes.END_ROD;
                case EMPEROR -> ParticleTypes.REVERSE_PORTAL;
            };
        }

        Holder<MobEffect> curse() {
            return switch (this) {
                case TITAN -> MobEffects.WEAKNESS;
                case LEVIATHAN -> MobEffects.SLOWNESS;
                case GUARDIAN -> MobEffects.WITHER;
                case ARCANIST -> MobEffects.LEVITATION;
                case EMPEROR -> MobEffects.DARKNESS;
            };
        }

        Item offering() {
            return switch (this) {
                case TITAN -> Items.BLAZE_ROD;
                case LEVIATHAN -> Items.HEART_OF_THE_SEA;
                case GUARDIAN -> Items.GHAST_TEAR;
                case ARCANIST -> Items.AMETHYST_SHARD;
                case EMPEROR -> Items.NETHER_STAR;
            };
        }

        Block altar() {
            return switch (this) {
                case TITAN -> Blocks.MAGMA_BLOCK;
                case LEVIATHAN -> Blocks.PRISMARINE;
                case GUARDIAN -> Blocks.SOUL_SAND;
                case ARCANIST -> Blocks.BOOKSHELF;
                case EMPEROR -> Blocks.END_STONE;
            };
        }
    }

    /** A marked area that hurts when its warning ends. */
    private record Strike(long time, Vec3 pos, double radius, boolean jumpable) {}

    private static final class Fight {
        final Type type;
        final Mob mob;
        final Vec3 home;
        final ServerBossEvent bar;
        final Map<UUID, Float> damage = new HashMap<>();
        final List<Strike> strikes = new ArrayList<>();
        final List<Mob> minions = new ArrayList<>();
        int phase = 1, attack, emptyTicks;

        Fight(Type type, Mob mob) {
            this.type = type;
            this.mob = mob;
            this.home = mob.position();
            this.bar = new ServerBossEvent(Component.literal(type.title),
                    BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
        }
    }

    private static final Map<UUID, Fight> FIGHTS = new HashMap<>();
    private static final Map<Type, Long> READY_AT = new EnumMap<>(Type.class);

    static void register() {
        NeoForge.EVENT_BUS.addListener(Bosses::tick);
        NeoForge.EVENT_BUS.addListener(Bosses::damaged);
        NeoForge.EVENT_BUS.addListener(Bosses::died);
        NeoForge.EVENT_BUS.addListener(Bosses::offer);
        NeoForge.EVENT_BUS.addListener(Bosses::commands);
        // A boss does not survive a restart or chunk unload, so it never returns as an ordinary mob.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && e.getEntity().getPersistentData().contains(TAG)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            FIGHTS.clear();
            READY_AT.clear();
        });
    }

    private static boolean alive(Type type) {
        return FIGHTS.values().stream().anyMatch(f -> f.type == type);
    }

    private static void set(Mob mob, Holder<Attribute> attribute, double value) {
        var instance = mob.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    private static List<ServerPlayer> near(ServerLevel level, Vec3 pos, double range) {
        return level.players().stream()
                .filter(p -> p.isAlive() && !p.isSpectator() && p.position().distanceToSqr(pos) < range * range)
                .toList();
    }

    private static boolean spawn(ServerLevel level, Type type, Vec3 pos) {
        if (alive(type)) return false;
        Mob mob = type.body().create(level, EntitySpawnReason.COMMAND);
        if (mob == null) return false;
        mob.snapTo(pos.x, pos.y, pos.z);
        int players = Math.max(1, near(level, pos, 48).size());
        set(mob, Attributes.MAX_HEALTH, Math.min(1024, type.health * (1 + 0.4 * (players - 1))));
        set(mob, Attributes.SCALE, type.scale);
        set(mob, Attributes.ATTACK_DAMAGE, type.damage);
        set(mob, Attributes.FOLLOW_RANGE, 48);
        set(mob, Attributes.KNOCKBACK_RESISTANCE, 1);
        mob.setHealth(mob.getMaxHealth());
        mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, -1, 0));
        if (type == Type.GUARDIAN) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
        if (type == Type.EMPEROR) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_AXE));
        mob.setCustomName(Component.literal(type.title));
        mob.setPersistenceRequired();
        mob.getPersistentData().putString(TAG, type.id());
        level.addFreshEntity(mob);
        FIGHTS.put(mob.getUUID(), new Fight(type, mob));
        level.getServer().getPlayerList().broadcastSystemMessage(
                Component.literal("The " + type.title + " has awakened!"), false);
        return true;
    }

    private static void end(Fight f) {
        f.bar.removeAllPlayers();
        f.minions.forEach(Mob::discard);
    }

    private static void tick(ServerTickEvent.Post event) {
        for (Iterator<Fight> it = FIGHTS.values().iterator(); it.hasNext(); ) {
            Fight f = it.next();
            if (f.mob.isRemoved() || !(f.mob.level() instanceof ServerLevel level)) {
                end(f);
                it.remove();
                continue;
            }
            long now = level.getGameTime();
            var players = near(level, f.home, 48);
            f.emptyTicks = players.isEmpty() ? f.emptyTicks + 1 : 0;
            if (f.emptyTicks > 600) {
                f.mob.discard();
                continue;
            }
            f.bar.setProgress(Math.max(0, Math.min(1, f.mob.getHealth() / f.mob.getMaxHealth())));
            for (ServerPlayer p : level.players()) {
                if (players.contains(p)) f.bar.addPlayer(p); else f.bar.removePlayer(p);
            }
            resolve(level, f, now);
            if (players.isEmpty()) continue;

            var targets = players.stream().filter(p -> !p.isCreative()).toList();
            if (targets.isEmpty()) continue;
            ServerPlayer target = targets.get(f.mob.getRandom().nextInt(targets.size()));
            if (now % 100 == 0) f.mob.setTarget(target);
            // Arena limit: the boss cannot be led away or parked out of reach.
            if (f.mob.position().distanceTo(f.home) > 32) f.mob.teleportTo(f.home.x, f.home.y, f.home.z);

            int phase = Math.min(f.type.phases,
                    1 + (int) ((1 - f.mob.getHealth() / f.mob.getMaxHealth()) * f.type.phases));
            if (phase > f.phase) {
                f.phase = phase;
                players.forEach(p -> p.displayClientMessage(
                        Component.literal(f.type.title + " - phase " + f.phase + "!"), true));
                level.playSound(null, f.mob.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 1, 1);
                if (phase == f.type.phases) f.mob.addEffect(new MobEffectInstance(MobEffects.SPEED, -1, 1));
                summon(level, f, target);
            }
            if (now % Math.max(50, 120 - f.phase * 18) == 0) attack(level, f, target, targets, now);
        }
    }

    private static void attack(ServerLevel level, Fight f, ServerPlayer target, List<ServerPlayer> targets, long now) {
        level.playSound(null, f.mob.blockPosition(), SoundEvents.EVOKER_PREPARE_ATTACK, SoundSource.HOSTILE, 2, 0.7F);
        switch (f.attack++ % 4) {
            // Shockwave around the boss: jump or run out of it.
            case 0 -> f.strikes.add(new Strike(now + 30, f.mob.position(), 7 + f.phase, true));
            // A mark under every player: move away.
            case 1 -> targets.forEach(p -> f.strikes.add(new Strike(now + 30, p.position(), 3, false)));
            // A line of blasts toward one player: step aside.
            case 2 -> {
                Vec3 step = target.position().subtract(f.mob.position()).normalize().scale(3);
                for (int i = 1; i <= 8; i++) {
                    f.strikes.add(new Strike(now + 25 + i * 3, f.mob.position().add(step.scale(i)), 2, false));
                }
            }
            default -> {
                if (f.type == Type.ARCANIST) f.mob.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 80, 2));
                if (f.type == Type.GUARDIAN) f.mob.heal(20);
                if (f.type == Type.ARCANIST || f.type == Type.EMPEROR) {
                    f.mob.teleportTo(target.getX() + 2, target.getY(), target.getZ() + 2);
                }
                summon(level, f, target);
            }
        }
    }

    private static void resolve(ServerLevel level, Fight f, long now) {
        for (Iterator<Strike> it = f.strikes.iterator(); it.hasNext(); ) {
            Strike s = it.next();
            Vec3 c = s.pos();
            if (now < s.time()) {
                if (now % 4 == 0) {
                    for (int i = 0; i < 24; i++) {
                        double angle = i * Math.PI / 12;
                        level.sendParticles(f.type.particle(), c.x + Math.cos(angle) * s.radius(), c.y + 0.2,
                                c.z + Math.sin(angle) * s.radius(), 1, 0, 0, 0, 0);
                    }
                }
                continue;
            }
            level.sendParticles(f.type.particle(), c.x, c.y + 0.5, c.z, 80, s.radius() / 2, 0.5, s.radius() / 2, 0.1);
            level.playSound(null, BlockPos.containing(c), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1, 0.6F);
            for (ServerPlayer p : near(level, c, s.radius())) {
                if (s.jumpable() && !p.onGround()) continue;
                if (p.hurtServer(level, level.damageSources().mobAttack(f.mob), f.type.damage)) {
                    p.addEffect(new MobEffectInstance(f.type.curse(), 60, 0));
                    if (f.type == Type.TITAN) p.igniteForSeconds(4);
                }
            }
            it.remove();
        }
    }

    private static void summon(ServerLevel level, Fight f, ServerPlayer target) {
        f.minions.removeIf(m -> !m.isAlive());
        for (int i = 0; i < f.phase && f.minions.size() < 6; i++) {
            Mob m = f.type.minion().create(level, EntitySpawnReason.MOB_SUMMONED);
            if (m == null) return;
            m.snapTo(f.mob.getX() + i - 1, f.mob.getY() + 1, f.mob.getZ() + 2);
            m.setTarget(target);
            level.addFreshEntity(m);
            f.minions.add(m);
        }
    }

    private static void damaged(LivingDamageEvent.Post event) {
        Fight f = FIGHTS.get(event.getEntity().getUUID());
        if (f != null && event.getSource().getEntity() instanceof ServerPlayer p) {
            f.damage.merge(p.getUUID(), event.getNewDamage(), Float::sum);
        }
    }

    private static void died(LivingDeathEvent event) {
        Fight f = FIGHTS.remove(event.getEntity().getUUID());
        if (f == null || !(f.mob.level() instanceof ServerLevel level)) return;
        end(f);
        var server = level.getServer();
        READY_AT.put(f.type, level.getGameTime() + 20 * 60 * 30);
        level.sendParticles(ParticleTypes.EXPLOSION, f.mob.getX(), f.mob.getY() + 2, f.mob.getZ(), 40, 2, 2, 2, 0);
        ServerPlayer winner = f.damage.entrySet().stream()
                .sorted(Map.Entry.<UUID, Float>comparingByValue().reversed())
                .map(e -> server.getPlayerList().getPlayer(e.getKey()))
                .filter(Objects::nonNull).findFirst().orElse(null);
        Registry registry = Registry.get(server);
        String message = "The " + f.type.title + " was defeated!";
        if (winner != null && registry.entry(f.type.reward) == null) {
            registry.assign(server, f.type.reward, winner);
            message += " " + winner.getGameProfile().name() + " won the " + f.type.reward.title() + "!";
        } else {
            level.addFreshEntity(new ItemEntity(level, f.mob.getX(), f.mob.getY() + 1, f.mob.getZ(),
                    new ItemStack(Items.DIAMOND, 8)));
        }
        server.getPlayerList().broadcastSystemMessage(Component.literal(message), false);
    }

    /** Right-click a boss's altar block while holding its offering. */
    private static void offer(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ServerLevel level = p.level();
        BlockPos pos = event.getPos();
        for (Type type : Type.values()) {
            if (!event.getItemStack().is(type.offering()) || !level.getBlockState(pos).is(type.altar())) continue;
            String problem = null;
            if (type == Type.TITAN && level.dimension() != Level.NETHER) problem = "Summon this in the Nether.";
            else if (type == Type.EMPEROR && level.dimension() != Level.END) problem = "Summon this in the End.";
            else if (alive(type)) problem = "That boss is already awake.";
            else if (level.getGameTime() < READY_AT.getOrDefault(type, 0L)) problem = "That boss is still resting.";
            if (problem != null) {
                p.displayClientMessage(Component.literal(problem), true);
            } else if (spawn(level, type, Vec3.atBottomCenterOf(pos.above()))) {
                event.getItemStack().shrink(1);
                event.setCanceled(true);
            }
            return;
        }
    }

    private static void commands(RegisterCommandsEvent event) {
        var list = Commands.literal("bosses").executes(c -> {
            for (Type t : Type.values()) {
                c.getSource().sendSystemMessage(Component.literal(t.title + " [" + t.id() + "]: hold "
                        + new ItemStack(t.offering()).getHoverName().getString() + " and right-click "
                        + t.altar().getName().getString() + (alive(t) ? " (awake)" : "")));
            }
            return 1;
        });
        java.util.function.Predicate<CommandSourceStack> admin = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
        var boss = Commands.literal("boss").requires(admin);
        for (String action : new String[]{"spawn", "remove"}) {
            boss.then(Commands.literal(action).then(Commands.argument("boss", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Type.values()).map(Type::id), b))
                    .executes(c -> {
                        String id = StringArgumentType.getString(c, "boss");
                        for (Type t : Type.values()) {
                            if (!t.id().equals(id)) continue;
                            if (action.equals("remove")) {
                                FIGHTS.values().stream().filter(f -> f.type == t).forEach(f -> f.mob.discard());
                                return 1;
                            }
                            return spawn(c.getSource().getLevel(), t, c.getSource().getPosition()) ? 1 : 0;
                        }
                        c.getSource().sendSystemMessage(Component.literal("Unknown boss."));
                        return 0;
                    })));
        }
        event.getDispatcher().register(Commands.literal("uh").then(list).then(boss));
    }
}
