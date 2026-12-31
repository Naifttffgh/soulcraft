package me.naifhani.soulcraft.village;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.EntityEvent;
import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.event.events.common.TickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Reputation extends SavedData {
    private static final int HERO = 50;
    private static final int LIKED = 20;
    private static final int HATED = -20;
    private static final int ENEMY = -50;
    private static final int VILLAGE_RADIUS = 96;

    private static class Village {
        BlockPos center;
        int fence = 0;   // 0 ما فيه، 1 خشب، 2 حديد
        int radius = 0;  // نص ضلع السياج
        int houses = 0;  // البيوت اللي انبنت
        final Set<Long> chests = new HashSet<>(); // صناديق البيوت الجديدة
        final Map<UUID, Integer> scores = new HashMap<>();
        final Map<UUID, Long> gifts = new HashMap<>(); // آخر يوم أخذ فيه هدية

        Village(BlockPos center) {
            this.center = center;
        }
    }

    private final List<Village> villages = new ArrayList<>();

    private static final SavedData.Factory<Reputation> FACTORY =
            new SavedData.Factory<>(Reputation::new, Reputation::load, null);

    private static Reputation get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "soulcraft_reputation");
    }

    public static void register() {
        // القتل
        EntityEvent.LIVING_DEATH.register((killed, source) -> {
            if (killed.level() instanceof ServerLevel level
                    && source.getEntity() instanceof ServerPlayer player) {
                int change = 0;
                if (killed instanceof Villager) change = -20;
                else if (killed instanceof IronGolem) change = -10;
                else if (killed instanceof Raider) change = 5;
                if (change != 0) add(level, player, killed.blockPosition(), change);
            }
            return EventResult.pass();
        });

        // تخريب محاصيل القرية
        BlockEvent.BREAK.register((world, pos, state, player, xp) -> {
            if (world instanceof ServerLevel level && !player.isCreative()
                    && state.getBlock() instanceof CropBlock
                    && hasVillagers(level, pos, 16)) {
                add(level, player, pos, -2);
            }
            return EventResult.pass();
        });

        // المكروه ما يقدر يتاجر، وكليك يمين مع Shift يوريك سمعتك
        InteractionEvent.INTERACT_ENTITY.register((player, entity, hand) -> {
            if (!(entity instanceof Villager) || !(player.level() instanceof ServerLevel level)) {
                return EventResult.pass();
            }
            Village village = get(level).find(entity.blockPosition());
            int score = village == null ? 0 : village.scores.getOrDefault(player.getUUID(), 0);

            if (player.isShiftKeyDown()) {
                if (hand == InteractionHand.MAIN_HAND) {
                    ItemStack held = player.getMainHandItem();
                    if (held.is(Items.EMERALD) && player instanceof ServerPlayer giver) {
                        held.shrink(1); // تبرع: +2 سمعة
                        add(level, giver, entity.blockPosition(), 2);
                        Village updated = get(level).find(entity.blockPosition());
                        score = updated == null ? 0 : updated.scores.getOrDefault(player.getUUID(), 0);
                    }
                    player.displayClientMessage(Component.literal("Reputation: " + score), true);
                }
                return EventResult.interruptFalse();
            }
            return score <= HATED ? EventResult.interruptFalse() : EventResult.pass();
        });

        // فتح صندوق القرية وأنت مو محبوب = سرقة
        InteractionEvent.RIGHT_CLICK_BLOCK.register((player, hand, pos, face) -> {
            if (hand != InteractionHand.MAIN_HAND || player.isCreative()
                    || !(player instanceof ServerPlayer thief)
                    || !(player.level() instanceof ServerLevel level)
                    || !(level.getBlockState(pos).getBlock() instanceof ChestBlock)) {
                return EventResult.pass();
            }
            Reputation data = get(level);
            Village village = data.find(pos);
            if (village == null) return EventResult.pass();

            boolean ours = village.chests.contains(pos.asLong());
            // صناديق القرية الأصلية اللي ما انفتحت من قبل
            boolean natural = level.getBlockEntity(pos) instanceof RandomizableContainer box
                    && box.getLootTable() != null && hasVillagers(level, pos, 32);
            if ((ours || natural) && village.scores.getOrDefault(player.getUUID(), 0) < LIKED) {
                add(level, thief, pos, -5);
                village.chests.remove(pos.asLong()); // ما تنحسب مرتين
                data.setDirty();
            }
            return EventResult.pass();
        });

        // كل ثانيتين: الغولم يهاجم العدو، والبطل ياخذ هدية يومية
        TickEvent.SERVER_LEVEL_POST.register(level -> {
            if (level.getGameTime() % 40 != 0) return;
            Reputation data = get(level);
            long today = level.getDayTime() / 24000;

            for (ServerPlayer player : level.players()) {
                if (player.isCreative() || player.isSpectator()) continue;
                Village village = data.find(player.blockPosition());
                if (village == null) village = data.discover(level, player.blockPosition());
                if (village == null) continue;
                int score = village.scores.getOrDefault(player.getUUID(), 0);

                // البطل أو العدو يخلي القرية تحصّن نفسها بالحديد
                int wanted = score >= HERO || score <= ENEMY ? 2 : 1;
                if (wanted > village.fence && buildFence(level, village, wanted)) {
                    data.setDirty();
                }

                // المحبوب ينبني له بيت، والبطل لين ثلاثة (محاولة كل 10 ثواني)
                int homes = score >= HERO ? 3 : score >= LIKED ? 1 : 0;
                if (village.houses < homes && village.radius > 0 && level.getGameTime() % 200 == 0) {
                    BlockPos chest = VillageHouses.tryBuild(level, village.center, village.radius, score >= HERO);
                    if (chest != null) {
                        village.houses++;
                        village.chests.add(chest.asLong());
                        data.setDirty();
                    }
                }

                if (score <= ENEMY) {
                    for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class,
                            player.getBoundingBox().inflate(32))) {
                        golem.setTarget(player);
                    }
                } else if (score >= HERO
                        && village.gifts.getOrDefault(player.getUUID(), -1L) < today
                        && hasVillagers(level, player.blockPosition(), 16)) {
                    Block.popResource(level, player.blockPosition(), new ItemStack(Items.EMERALD, 4));
                    village.gifts.put(player.getUUID(), today);
                    data.setDirty();
                }
            }
        });
    }

    // أول ما تقرب من قرية تنحفظ، ومركزها متوسط أماكن القرويين
    private Village discover(ServerLevel level, BlockPos near) {
        List<Villager> list = level.getEntitiesOfClass(Villager.class, new AABB(near).inflate(48));
        if (list.size() < 2) return null;
        int x = 0, y = 0, z = 0;
        for (Villager v : list) {
            x += v.getBlockX();
            y += v.getBlockY();
            z += v.getBlockZ();
        }
        BlockPos center = new BlockPos(x / list.size(), y / list.size(), z / list.size());
        if (find(center) != null) return null;
        Village village = new Village(center);
        villages.add(village);
        setDirty();
        return village;
    }

    // سياج مربع بأربع بوابات، وما يشيل أي بلوك من بنيانك
    private static boolean buildFence(ServerLevel level, Village village, int wanted) {
        if (village.radius == 0) {
            int far = 0;
            for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(village.center).inflate(48))) {
                far = Math.max(far, Math.max(Math.abs(v.getBlockX() - village.center.getX()),
                        Math.abs(v.getBlockZ() - village.center.getZ())));
            }
            village.radius = Math.max(24, Math.min(48, far + 12));
        }
        int r = village.radius;
        int cx = village.center.getX(), cz = village.center.getZ();
        if (!level.hasChunksAt(cx - r, cz - r, cx + r, cz + r)) return false;

        Block material = wanted == 2 ? Blocks.IRON_BARS : Blocks.OAK_FENCE;
        for (int i = -r; i <= r; i++) {
            if (Math.abs(i) <= 2) continue; // البوابات
            placeFence(level, cx + i, cz - r, material);
            placeFence(level, cx + i, cz + r, material);
            placeFence(level, cx - r, cz + i, material);
            placeFence(level, cx + r, cz + i, material);
        }
        village.fence = wanted;
        return true;
    }

    private static void placeFence(ServerLevel level, int x, int z, Block material) {
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);

        // ترقية السياج الخشبي إلى حديد
        if (material == Blocks.IRON_BARS && level.getBlockState(pos.below()).is(Blocks.OAK_FENCE)) {
            pos = pos.below();
        } else {
            BlockState ground = level.getBlockState(pos.below());
            boolean natural = ground.is(BlockTags.DIRT) || ground.is(BlockTags.SAND)
                    || ground.is(BlockTags.BASE_STONE_OVERWORLD) || ground.is(Blocks.SNOW_BLOCK);
            if (!natural || !level.getBlockState(pos).canBeReplaced()
                    || !level.getFluidState(pos).isEmpty()) return;
        }
        level.setBlockAndUpdate(pos,
                Block.updateFromNeighbourShapes(material.defaultBlockState(), level, pos));
    }

    private static boolean hasVillagers(ServerLevel level, BlockPos pos, int range) {
        return !level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(range)).isEmpty();
    }

    private Village find(BlockPos pos) {
        for (Village village : villages) {
            if (village.center.closerThan(pos, VILLAGE_RADIUS)) return village;
        }
        return null;
    }

    private static void add(ServerLevel level, ServerPlayer player, BlockPos pos, int change) {
        Reputation data = get(level);
        Village village = data.find(pos);
        if (village == null) {
            if (!hasVillagers(level, pos, 48)) return; // ما فيه قرية هنا
            village = new Village(pos);
            data.villages.add(village);
        }
        int score = village.scores.getOrDefault(player.getUUID(), 0) + change;
        village.scores.put(player.getUUID(), Math.max(-100, Math.min(100, score)));
        data.setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Village village : villages) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("center", village.center.asLong());
            entry.putInt("fence", village.fence);
            entry.putInt("radius", village.radius);
            entry.putInt("houses", village.houses);
            entry.putLongArray("chests", village.chests.stream().mapToLong(Long::longValue).toArray());
            ListTag players = new ListTag();
            village.scores.forEach((id, score) -> {
                CompoundTag p = new CompoundTag();
                p.putUUID("id", id);
                p.putInt("score", score);
                p.putLong("gift", village.gifts.getOrDefault(id, -1L));
                players.add(p);
            });
            entry.put("players", players);
            list.add(entry);
        }
        tag.put("villages", list);
        return tag;
    }

    private static Reputation load(CompoundTag tag, HolderLookup.Provider registries) {
        Reputation data = new Reputation();
        ListTag list = tag.getList("villages", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Village village = new Village(BlockPos.of(entry.getLong("center")));
            village.fence = entry.getInt("fence");
            village.radius = entry.getInt("radius");
            village.houses = entry.getInt("houses");
            for (long chest : entry.getLongArray("chests")) village.chests.add(chest);
            ListTag players = entry.getList("players", Tag.TAG_COMPOUND);
            for (int j = 0; j < players.size(); j++) {
                CompoundTag p = players.getCompound(j);
                village.scores.put(p.getUUID("id"), p.getInt("score"));
                village.gifts.put(p.getUUID("id"), p.getLong("gift"));
            }
            data.villages.add(village);
        }
        return data;
    }
}
