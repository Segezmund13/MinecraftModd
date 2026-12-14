package com.example.chaoswheel;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

public final class WheelEvents {

    // ====== НАСТРОЙКИ ======
    /** Ставка, при которой шанс хорошего события максимальный (1280 = 2 стака алмазов). */
    public static final int MAX_LUCK_DEPOSIT = 1280;
    private static final String KEY = "chaoswheel_deposit";

    public enum Kind {
        BAD(ChatFormatting.RED, "ПЛОХОЕ"),
        NEUTRAL(ChatFormatting.YELLOW, "СТРАННОЕ"),
        GOOD(ChatFormatting.GREEN, "ХОРОШЕЕ");
        final ChatFormatting color;
        final String label;
        Kind(ChatFormatting color, String label) { this.color = color; this.label = label; }
    }

    @FunctionalInterface
    public interface Effect { void run(ServerPlayer p, int deposit); }

    public record WheelEvent(String name, Kind kind, int minDeposit, Effect effect) {}

    private static final Random RNG = new Random();
    private static final List<WheelEvent> ALL = new ArrayList<>();
    private static final Set<UUID> SPINNING = new HashSet<>();

    // Сколько очков стоит предмет
    private static final Map<Item, Integer> VALUES = Map.ofEntries(
            Map.entry(Items.IRON_INGOT, 3),
            Map.entry(Items.GOLD_INGOT, 5),
            Map.entry(Items.EMERALD, 6),
            Map.entry(Items.DIAMOND, 10),
            Map.entry(Items.NETHERITE_INGOT, 80),
            Map.entry(Items.IRON_BLOCK, 27),
            Map.entry(Items.GOLD_BLOCK, 45),
            Map.entry(Items.EMERALD_BLOCK, 54),
            Map.entry(Items.DIAMOND_BLOCK, 90),
            Map.entry(Items.NETHERITE_BLOCK, 720)
    );

    public static int valueOf(Item item) { return VALUES.getOrDefault(item, 0); }

    // ====== ДЕПОЗИТ (хранится в данных игрока) ======
    public static int getDeposit(ServerPlayer p) { return p.getPersistentData().getInt(KEY); }

    public static int addDeposit(ServerPlayer p, int pts) {
        CompoundTag tag = p.getPersistentData();
        int total = tag.getInt(KEY) + pts;
        tag.putInt(KEY, total);
        return total;
    }

    private static void clearDeposit(ServerPlayer p) { p.getPersistentData().putInt(KEY, 0); }

    // ====== ШАНСЫ: {плохое, странное, хорошее} ======
    public static double[] chances(int deposit) {
        double t = Math.min(1.0, deposit / (double) MAX_LUCK_DEPOSIT);
        double good = 0.05 + 0.70 * t;   // 5% -> 75%
        double bad = 0.75 - 0.65 * t;    // 75% -> 10%
        return new double[]{bad, 1.0 - good - bad, good};
    }

    public static void sendOdds(ServerPlayer p, int deposit) {
        double[] c = chances(deposit);
        p.sendSystemMessage(Component.literal(String.format("Шансы: плохое %d%% | странное %d%% | хорошее %d%%",
                Math.round(c[0] * 100), Math.round(c[1] * 100), Math.round(c[2] * 100))).withStyle(ChatFormatting.AQUA));
    }

    private static WheelEvent roll(int deposit) {
        double[] c = chances(deposit);
        double r = RNG.nextDouble();
        final Kind kind = r < c[0] ? Kind.BAD : (r < c[0] + c[1] ? Kind.NEUTRAL : Kind.GOOD);
        List<WheelEvent> pool = ALL.stream()
                .filter(e -> e.kind() == kind && deposit >= e.minDeposit())
                .toList();
        return pool.get(RNG.nextInt(pool.size()));
    }

    // ====== КРУТИМ КОЛЕСО ======
    public static void spin(ServerPlayer p, ServerLevel wheelLevel, BlockPos wheelPos, int deposit) {
        if (!SPINNING.add(p.getUUID())) {
            p.sendSystemMessage(Component.literal("Колесо уже крутится!").withStyle(ChatFormatting.RED));
            return;
        }
        clearDeposit(p);
        setWheelSpinning(wheelLevel, wheelPos, true);

        p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 60, 10));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Ставка: " + deposit + " очков").withStyle(ChatFormatting.GRAY)));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("КРУТИМ...").withStyle(ChatFormatting.GOLD)));

        final double cx = wheelPos.getX() + 0.5, cy = wheelPos.getY() + 1.5, cz = wheelPos.getZ() + 0.5;

        for (int i = 0; i < 10; i++) {
            final int k = i;
            Scheduler.later(i * 6, () ->
                    wheelLevel.playSound(null, wheelPos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 1.0f, 0.5f + k * 0.12f));
        }
        for (int i = 0; i < 35; i++) {
            Scheduler.later(i * 2, () -> {
                wheelLevel.sendParticles(ParticleTypes.END_ROD, cx, cy, cz, 4, 0.5, 0.3, 0.5, 0.05);
                wheelLevel.sendParticles(ParticleTypes.FIREWORK, cx, cy, cz, 2, 0.4, 0.2, 0.4, 0.1);
            });
        }

        Scheduler.later(70, () -> {
            SPINNING.remove(p.getUUID());
            setWheelSpinning(wheelLevel, wheelPos, false);
            if (p.isRemoved() || !p.isAlive()) return;

            WheelEvent ev = roll(deposit);
            p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 15));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(ev.kind().label).withStyle(ev.kind().color)));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(ev.name()).withStyle(ev.kind().color, ChatFormatting.BOLD)));
            p.sendSystemMessage(Component.literal("[Колесо] " + ev.name()).withStyle(ev.kind().color));

            SoundEvent snd = switch (ev.kind()) {
                case GOOD -> SoundEvents.PLAYER_LEVELUP;
                case BAD -> SoundEvents.ANVIL_LAND;
                default -> SoundEvents.CHICKEN_EGG;
            };
            p.serverLevel().playSound(null, p.blockPosition(), snd, SoundSource.PLAYERS, 1.0f, 1.0f);

            burst(wheelLevel, cx, cy, cz, ev.kind());
            burst(p.serverLevel(), p.getX(), p.getY() + 1, p.getZ(), ev.kind());

            ev.effect().run(p, deposit);
        });
    }

    private static void setWheelSpinning(ServerLevel l, BlockPos pos, boolean spinning) {
        BlockEntity be = l.getBlockEntity(pos);
        if (be instanceof WheelBlockEntity w) w.setSpinning(spinning);
    }

    private static void burst(ServerLevel l, double x, double y, double z, Kind kind) {
        switch (kind) {
            case GOOD -> {
                l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z, 60, 0.6, 0.8, 0.6, 0.4);
                l.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 25, 0.8, 0.8, 0.8, 0.0);
            }
            case BAD -> {
                l.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 40, 0.6, 0.6, 0.6, 0.05);
                l.sendParticles(ParticleTypes.ANGRY_VILLAGER, x, y, z, 10, 0.6, 0.6, 0.6, 0.0);
            }
            default -> l.sendParticles(ParticleTypes.POOF, x, y, z, 30, 0.6, 0.6, 0.6, 0.1);
        }
    }

    // ====== ХЕЛПЕРЫ ======
    private static <T extends Entity> T spawn(ServerLevel l, EntityType<T> type, double x, double y, double z) {
        T e = type.create(l);
        if (e == null) return null;
        e.moveTo(x, y, z, RNG.nextFloat() * 360f, 0f);
        if (e instanceof Mob m) {
            m.finalizeSpawn(l, l.getCurrentDifficultyAt(e.blockPosition()), MobSpawnType.EVENT, null, null);
        }
        l.addFreshEntity(e);
        return e;
    }

    private static double around(double c, double radius) { return c + (RNG.nextDouble() * 2 - 1) * radius; }

    private static void bolt(ServerLevel l, double x, double y, double z, boolean visualOnly) {
        LightningBolt b = EntityType.LIGHTNING_BOLT.create(l);
        if (b == null) return;
        b.moveTo(x, y, z);
        b.setVisualOnly(visualOnly);
        l.addFreshEntity(b);
    }

    private static void giveOrDrop(ServerPlayer p, ItemStack s) {
        p.getInventory().add(s);
        if (!s.isEmpty()) p.drop(s, false);
    }

    private static void effect(ServerPlayer p, net.minecraft.world.effect.MobEffect e, int ticks, int amp) {
        p.addEffect(new MobEffectInstance(e, ticks, amp));
    }

    private static void add(Kind k, String name, int minDeposit, Effect fx) {
        ALL.add(new WheelEvent(name, k, minDeposit, fx));
    }

    // ====== СПИСОК СОБЫТИЙ ======
    static {
        // ---------- ПЛОХИЕ ----------
        add(Kind.BAD, "Дождь из наковален", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            BlockPos base = p.blockPosition();
            for (int i = 0; i < 12; i++) {
                BlockPos pos = base.offset(RNG.nextInt(7) - 3, 14 + RNG.nextInt(6), RNG.nextInt(7) - 3);
                if (l.getBlockState(pos).isAir()) {
                    FallingBlockEntity.fall(l, pos, Blocks.ANVIL.defaultBlockState());
                }
            }
            // Через 10 секунд убираем упавшие наковальни вокруг (радиус 6)
            Scheduler.later(200, () -> {
                for (BlockPos bp : BlockPos.betweenClosed(base.offset(-6, -3, -6), base.offset(6, 8, 6))) {
                    if (l.getBlockState(bp).is(BlockTags.ANVIL)) l.removeBlock(bp, false);
                }
            });
        });

        add(Kind.BAD, "Грозовой удар", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            bolt(l, p.getX(), p.getY(), p.getZ(), false);
            for (int i = 0; i < 3; i++) bolt(l, around(p.getX(), 4), p.getY(), around(p.getZ(), 4), false);
        });

        add(Kind.BAD, "Кредитный TNT", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            for (int i = 0; i < 3; i++) {
                PrimedTnt tnt = new PrimedTnt(l, around(p.getX(), 1.5), p.getY() + 0.5, around(p.getZ(), 1.5), null);
                tnt.setFuse(50 + i * 10);
                l.addFreshEntity(tnt);
            }
        });

        add(Kind.BAD, "Засада криперов", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            for (int i = 0; i < 4; i++) spawn(l, EntityType.CREEPER, around(p.getX(), 3), p.getY(), around(p.getZ(), 3));
        });

        add(Kind.BAD, "Коллекторы пришли за долгом", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            for (int i = 0; i < 6; i++) {
                Zombie z = spawn(l, EntityType.ZOMBIE, around(p.getX(), 4), p.getY(), around(p.getZ(), 4));
                if (z != null) z.setCustomName(Component.literal("Коллектор"));
            }
        });

        add(Kind.BAD, "Паутина-ловушка", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            BlockPos c = p.blockPosition();
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = 0; dy <= 2; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos bp = c.offset(dx, dy, dz);
                        if (l.getBlockState(bp).isAir()) l.setBlockAndUpdate(bp, Blocks.COBWEB.defaultBlockState());
                    }
        });

        add(Kind.BAD, "Колесо выбросило твою вещь", 0, (p, d) -> {
            Inventory inv = p.getInventory();
            List<Integer> slots = new ArrayList<>();
            for (int i = 0; i < inv.items.size(); i++) if (!inv.getItem(i).isEmpty()) slots.add(i);
            if (slots.isEmpty()) return;
            int slot = slots.get(RNG.nextInt(slots.size()));
            ItemStack s = inv.getItem(slot);
            inv.setItem(slot, ItemStack.EMPTY);
            ServerLevel l = p.serverLevel();
            double x = p.getX() + (RNG.nextBoolean() ? 1 : -1) * (12 + RNG.nextInt(14));
            double z = p.getZ() + (RNG.nextBoolean() ? 1 : -1) * (12 + RNG.nextInt(14));
            double y = l.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) x, (int) z) + 1;
            ItemEntity ie = new ItemEntity(l, x, y, z, s);
            ie.setGlowingTag(true);
            l.addFreshEntity(ie);
            p.sendSystemMessage(Component.literal("Ищи светящийся предмет: " + s.getHoverName().getString()).withStyle(ChatFormatting.GRAY));
        });

        add(Kind.BAD, "Похмелье", 0, (p, d) -> {
            effect(p, MobEffects.BLINDNESS, 200, 0);
            effect(p, MobEffects.MOVEMENT_SLOWDOWN, 200, 2);
            effect(p, MobEffects.CONFUSION, 240, 0);
        });

        add(Kind.BAD, "Голодовка", 0, (p, d) -> {
            effect(p, MobEffects.HUNGER, 600, 3);
            p.getFoodData().setFoodLevel(6);
        });

        add(Kind.BAD, "Полёт на Луну", 0, (p, d) -> {
            effect(p, MobEffects.LEVITATION, 60, 4); // ~3 сек вверх, потом падение
        });

        add(Kind.BAD, "MLG-испытание (лови ведро!)", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            if (l.dimensionType().hasCeiling()) { effect(p, MobEffects.CONFUSION, 200, 0); return; }
            giveOrDrop(p, new ItemStack(Items.WATER_BUCKET));
            p.teleportTo(p.getX(), p.getY() + 45, p.getZ());
            p.sendSystemMessage(Component.literal("Ведро воды в инвентаре. Удачи!").withStyle(ChatFormatting.GRAY));
        });

        add(Kind.BAD, "Метеоритный дождь", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            for (int i = 0; i < 8; i++) {
                Scheduler.later(i * 8, () -> {
                    if (p.isRemoved()) return;
                    LargeFireball fb = new LargeFireball(l, p, 0, -1, 0, 1);
                    fb.setPos(around(p.getX(), 6), p.getY() + 25, around(p.getZ(), 6));
                    l.addFreshEntity(fb);
                });
            }
        });

        // ---------- СТРАННЫЕ ----------
        add(Kind.NEUTRAL, "Куриный дождь", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            for (int i = 0; i < 25; i++) spawn(l, EntityType.CHICKEN, around(p.getX(), 4), p.getY() + 8 + RNG.nextInt(5), around(p.getZ(), 4));
        });

        add(Kind.NEUTRAL, "Внезапная гроза", 0, (p, d) ->
                p.serverLevel().setWeatherParameters(0, 6000, true, true));

        add(Kind.NEUTRAL, "Резко наступила ночь", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            l.setDayTime((l.getDayTime() / 24000L) * 24000L + 14000L);
        });

        add(Kind.NEUTRAL, "Случайная телепортация", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            if (l.dimensionType().hasCeiling()) { giveOrDrop(p, new ItemStack(Items.DIRT, 1)); return; }
            int x = (int) p.getX() + RNG.nextInt(401) - 200;
            int z = (int) p.getZ() + RNG.nextInt(401) - 200;
            int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            p.teleportTo(x + 0.5, y + 1, z + 0.5);
        });

        add(Kind.NEUTRAL, "Хаос в хотбаре", 0, (p, d) -> {
            List<ItemStack> hb = new ArrayList<>();
            for (int i = 0; i < 9; i++) hb.add(p.getInventory().getItem(i));
            Collections.shuffle(hb, RNG);
            for (int i = 0; i < 9; i++) p.getInventory().setItem(i, hb.get(i));
        });

        add(Kind.NEUTRAL, "Режим кузнечика", 0, (p, d) -> {
            effect(p, MobEffects.JUMP, 600, 6);
            effect(p, MobEffects.MOVEMENT_SPEED, 600, 3);
        });

        add(Kind.NEUTRAL, "Утешительный приз", 0, (p, d) -> {
            ItemStack s = new ItemStack(Items.DIRT, 64);
            s.setHoverName(Component.literal("Элитная земля"));
            giveOrDrop(p, s);
        });

        add(Kind.NEUTRAL, "Рентген: все светятся", 0, (p, d) -> {
            for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48))) {
                e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 1200, 0));
            }
        });

        add(Kind.NEUTRAL, "Лунная гравитация", 0, (p, d) -> {
            effect(p, MobEffects.SLOW_FALLING, 1200, 0);
            effect(p, MobEffects.JUMP, 1200, 4);
        });

        // ---------- ХОРОШИЕ ----------
        add(Kind.GOOD, "Дождь из ресурсов", 0, (p, d) -> {
            ServerLevel l = p.serverLevel();
            Item[] pool = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.EMERALD, Items.DIAMOND};
            int n = Math.min(60, 6 + d / 40);
            for (int i = 0; i < n; i++) {
                Item it = pool[Math.min(pool.length - 1, RNG.nextInt(pool.length) + (RNG.nextInt(4) == 0 ? 1 : 0))];
                l.addFreshEntity(new ItemEntity(l, around(p.getX(), 2.5), p.getY() + 6, around(p.getZ(), 2.5),
                        new ItemStack(it, 1 + RNG.nextInt(3))));
            }
        });

        add(Kind.GOOD, "Золотые яблоки", 0, (p, d) -> {
            giveOrDrop(p, new ItemStack(Items.GOLDEN_APPLE, 3 + RNG.nextInt(3)));
        });

        add(Kind.GOOD, "Фонтан опыта", 0, (p, d) -> {
            ExperienceOrb.award(p.serverLevel(), p.position(), 200 + d / 2);
        });

        add(Kind.GOOD, "Благословение колеса", 100, (p, d) -> {
            effect(p, MobEffects.DAMAGE_BOOST, 3600, 1);
            effect(p, MobEffects.REGENERATION, 600, 1);
            effect(p, MobEffects.DAMAGE_RESISTANCE, 3600, 1);
            effect(p, MobEffects.MOVEMENT_SPEED, 3600, 1);
            effect(p, MobEffects.ABSORPTION, 3600, 2);
        });

        add(Kind.GOOD, "Верные друзья", 200, (p, d) -> {
            ServerLevel l = p.serverLevel();
            for (int i = 0; i < 2; i++) {
                Wolf w = spawn(l, EntityType.WOLF, around(p.getX(), 2), p.getY(), around(p.getZ(), 2));
                if (w != null) w.tame(p);
            }
        });

        add(Kind.GOOD, "Тотем бессмертия", 300, (p, d) -> giveOrDrop(p, new ItemStack(Items.TOTEM_OF_UNDYING)));

        add(Kind.GOOD, "Двойная выплата!", 300, (p, d) -> {
            int total = Math.max(1, d / 5); // в 2 раза больше, чем внёс (в алмазах)
            while (total > 0) {
                int n = Math.min(64, total);
                giveOrDrop(p, new ItemStack(Items.DIAMOND, n));
                total -= n;
            }
        });

        add(Kind.GOOD, "Кирка Фортуны", 400, (p, d) -> {
            ItemStack s = new ItemStack(Items.DIAMOND_PICKAXE);
            s.enchant(Enchantments.BLOCK_EFFICIENCY, 5);
            s.enchant(Enchantments.UNBREAKING, 3);
            s.enchant(Enchantments.BLOCK_FORTUNE, 3);
            s.setHoverName(Component.literal("Кирка Фортуны").withStyle(ChatFormatting.GOLD));
            giveOrDrop(p, s);
        });

        add(Kind.GOOD, "Сундук сокровищ", 200, (p, d) -> {
            ServerLevel l = p.serverLevel();
            List<ItemStack> loot = new ArrayList<>();
            loot.add(new ItemStack(Items.DIAMOND, Math.min(64, 3 + d / 50)));
            loot.add(new ItemStack(Items.EMERALD, Math.min(64, 3 + d / 80)));
            loot.add(new ItemStack(Items.GOLD_INGOT, Math.min(64, 8 + d / 30)));
            loot.add(new ItemStack(Items.GOLDEN_APPLE, 2));
            loot.add(new ItemStack(Items.EXPERIENCE_BOTTLE, Math.min(64, 8 + d / 40)));
            loot.add(new ItemStack(Items.ENDER_PEARL, 4));
            BlockPos cp = p.blockPosition().relative(p.getDirection(), 2);
            boolean placed = false;
            if (l.getBlockState(cp).isAir()) {
                l.setBlockAndUpdate(cp, Blocks.CHEST.defaultBlockState());
                BlockEntity be = l.getBlockEntity(cp);
                if (be instanceof ChestBlockEntity ch) {
                    for (int i = 0; i < loot.size(); i++) ch.setItem(i, loot.get(i));
                    placed = true;
                }
            }
            if (!placed) for (ItemStack s : loot) giveOrDrop(p, s);
        });

        add(Kind.GOOD, "Крылья Фортуны", 600, (p, d) -> {
            giveOrDrop(p, new ItemStack(Items.ELYTRA));
            giveOrDrop(p, new ItemStack(Items.FIREWORK_ROCKET, 64));
        });

        add(Kind.GOOD, "Армия големов", 500, (p, d) -> {
            ServerLevel l = p.serverLevel();
            for (int i = 0; i < 3; i++) {
                IronGolem g = spawn(l, EntityType.IRON_GOLEM, around(p.getX(), 3), p.getY(), around(p.getZ(), 3));
                if (g != null) {
                    g.setPlayerCreated(true);
                    g.setCustomName(Component.literal("Страж Фортуны"));
                }
            }
        });

        add(Kind.GOOD, "Броня богов", 800, (p, d) -> {
            Item[] armor = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
            for (Item it : armor) {
                ItemStack s = new ItemStack(it);
                s.enchant(Enchantments.ALL_DAMAGE_PROTECTION, 4);
                s.enchant(Enchantments.UNBREAKING, 3);
                s.enchant(Enchantments.MENDING, 1);
                giveOrDrop(p, s);
            }
        });

        add(Kind.GOOD, "ДЖЕКПОТ!!!", 1000, (p, d) -> {
            ServerLevel l = p.serverLevel();
            giveOrDrop(p, new ItemStack(Items.NETHERITE_INGOT, 1 + d / 500));
            giveOrDrop(p, new ItemStack(Items.TOTEM_OF_UNDYING));
            giveOrDrop(p, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2));
            p.setHealth(p.getMaxHealth());
            p.getFoodData().setFoodLevel(20);
            bolt(l, p.getX(), p.getY(), p.getZ(), true);
            if (p.getServer() != null) {
                p.getServer().getPlayerList().broadcastSystemMessage(
                        Component.literal(p.getName().getString() + " сорвал ДЖЕКПОТ на колесе!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                        false);
            }
        });
    }

    private WheelEvents() {}
}
