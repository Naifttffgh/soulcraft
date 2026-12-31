package me.naifhani.soulcraft.land;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.EntityEvent;
import dev.architectury.event.events.common.TickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

public class Curse extends SavedData {
    private static final int KILLS_TO_CURSE = 5;  // كم قتلة عشان تنلعن الأرض
    private static final int PLAYER_POINTS = 5;   // قتل لاعب يساوي 5
    private static final int AREA = 16;           // القتلات القريبة تنحسب مع بعض
    private static final int START_RADIUS = 8;
    private static final int MAX_RADIUS = 64;

    private static class Spot {
        BlockPos center;
        int kills;
        long startDay = -1; // -1 يعني لسا ما انلعنت

        Spot(BlockPos center) {
            this.center = center;
        }
    }

    private final List<Spot> spots = new ArrayList<>();

    private static final SavedData.Factory<Curse> FACTORY =
            new SavedData.Factory<>(Curse::new, Curse::load, null);

    private static Curse get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "soulcraft_curse");
    }

    public static void register() {
        EntityEvent.LIVING_DEATH.register((killed, source) -> {
            // الوحوش ما تنحسب، عشان ما تنلعن أرضك وأنت تدافع عن نفسك
            if (killed.level() instanceof ServerLevel level
                    && source.getEntity() instanceof ServerPlayer player
                    && !(killed instanceof Monster)) {
                int points = killed instanceof Player ? PLAYER_POINTS : 1;
                get(level).addKill(level, player, killed.blockPosition(), points);
            }
            return EventResult.pass();
        });

        // كل 5 ثواني: ننشر اللعنة (وعشان القراس ما يرجع ينبت)
        TickEvent.SERVER_LEVEL_POST.register(level -> {
            if (level.getGameTime() % 100 != 0) return;
            for (Spot spot : get(level).spots) {
                if (spot.startDay >= 0) spread(level, spot);
            }
        });
    }

    private void addKill(ServerLevel level, ServerPlayer player, BlockPos pos, int points) {
        Spot spot = null;
        for (Spot s : spots) {
            if (s.center.closerThan(pos, AREA)) {
                spot = s;
                break;
            }
        }
        if (spot == null) {
            spot = new Spot(pos);
            spots.add(spot);
        }

        spot.kills += points;
        if (spot.startDay < 0 && spot.kills >= KILLS_TO_CURSE) {
            spot.startDay = level.getDayTime() / 24000;
            spread(level, spot);
        }
        setDirty();
    }

    private static void spread(ServerLevel level, Spot spot) {
        long days = Math.max(0, level.getDayTime() / 24000 - spot.startDay);
        int radius = (int) Math.min(MAX_RADIUS, START_RADIUS + days);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z > radius * radius) continue;
                for (int y = -6; y <= 6; y++) {
                    pos.setWithOffset(spot.center, x, y, z);
                    if (level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.GRASS_BLOCK)) {
                        level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
                    }
                }
            }
        }
    }

    // تطهير أي لعنة تغطي هذا المكان، ويرجع true إذا طهر شي
    public static boolean purify(ServerLevel level, BlockPos clicked) {
        Curse curse = get(level);
        boolean removed = curse.spots.removeIf(spot -> {
            if (spot.startDay < 0) return false;
            long days = Math.max(0, level.getDayTime() / 24000 - spot.startDay);
            int radius = (int) Math.min(MAX_RADIUS, START_RADIUS + days);
            int dx = clicked.getX() - spot.center.getX();
            int dz = clicked.getZ() - spot.center.getZ();
            if (dx * dx + dz * dz > radius * radius) return false;
            restore(level, spot.center, radius);
            return true;
        });
        if (removed) curse.setDirty();
        return removed;
    }

    private static void restore(ServerLevel level, BlockPos center, int radius) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z > radius * radius) continue;
                for (int y = -6; y <= 6; y++) {
                    pos.setWithOffset(center, x, y, z);
                    if (level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.DIRT)
                            && level.getBlockState(pos.above()).isAir()) {
                        level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
                    }
                }
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Spot spot : spots) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("pos", spot.center.asLong());
            entry.putInt("kills", spot.kills);
            entry.putLong("startDay", spot.startDay);
            list.add(entry);
        }
        tag.put("spots", list);
        return tag;
    }

    private static Curse load(CompoundTag tag, HolderLookup.Provider registries) {
        Curse curse = new Curse();
        ListTag list = tag.getList("spots", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Spot spot = new Spot(BlockPos.of(entry.getLong("pos")));
            spot.kills = entry.getInt("kills");
            spot.startDay = entry.getLong("startDay");
            curse.spots.add(spot);
        }
        return curse;
    }
}
