package me.naifhani.soulcraft.land;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.TickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

public class Blessing extends SavedData {
    private static final double STEP = 0.05;          // المضاعف = 1 + STEP × عدد الحصادات (غيره لـ 0.1 لو تبي)
    private static final double CHECKS_PER_STAGE = 36; // تقريبًا 3 دقايق للمرحلة الطبيعية

    // مكان الزرعة -> كم مرة انحصدت فيه
    private final Map<Long, Integer> harvests = new HashMap<>();

    private static final SavedData.Factory<Blessing> FACTORY =
            new SavedData.Factory<>(Blessing::new, Blessing::load, null);

    private static Blessing get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "soulcraft_blessing");
    }

    private static boolean isWatered(ServerLevel level, BlockPos cropPos) {
        BlockState soil = level.getBlockState(cropPos.below());
        return soil.getBlock() instanceof FarmBlock && soil.getValue(FarmBlock.MOISTURE) > 0;
    }

    public static void register() {
        // الحصاد: زيادة في الإنتاج
        BlockEvent.BREAK.register((world, pos, state, player, xp) -> {
            if (!(world instanceof ServerLevel level) || player.isCreative()) return EventResult.pass();
            if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) return EventResult.pass();
            if (!isWatered(level, pos)) return EventResult.pass();

            Blessing data = get(level);
            int count = data.harvests.merge(pos.asLong(), 1, Integer::sum);
            // أول حصاد عادي، والزيادة تبدأ من اللي بعده
            data.setDirty();

            double bonus = STEP * (count - 1);
            for (ItemStack drop : Block.getDrops(state, level, pos, null)) {
                double exact = drop.getCount() * bonus;
                long extra = (long) exact;
                if (level.random.nextDouble() < exact - extra) extra++;

                while (extra > 0) {
                    int size = (int) Math.min(extra, drop.getMaxStackSize());
                    Block.popResource(level, pos, drop.copyWithCount(size));
                    extra -= size;
                }
            }
            return EventResult.pass();
        });

        // النمو: أسرع في الأماكن المباركة (يفحص كل 5 ثواني)
        TickEvent.SERVER_LEVEL_POST.register(level -> {
            if (level.getGameTime() % 100 != 0) return;
            get(level).harvests.forEach((key, count) -> {
                BlockPos pos = BlockPos.of(key);
                if (!level.hasChunkAt(pos)) return;
                BlockState state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof CropBlock crop) || crop.isMaxAge(state)) return;
                if (!isWatered(level, pos)) return;

                double exact = STEP * count / CHECKS_PER_STAGE;
                int stages = (int) Math.min(exact, crop.getMaxAge());
                if (level.random.nextDouble() < exact - (long) exact) stages++;

                if (stages > 0) {
                    int age = Math.min(crop.getAge(state) + stages, crop.getMaxAge());
                    level.setBlockAndUpdate(pos, crop.getStateForAge(age));
                }
            });
        });
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        long[] positions = new long[harvests.size()];
        int[] counts = new int[harvests.size()];
        int i = 0;
        for (Map.Entry<Long, Integer> entry : harvests.entrySet()) {
            positions[i] = entry.getKey();
            counts[i] = entry.getValue();
            i++;
        }
        tag.putLongArray("positions", positions);
        tag.putIntArray("counts", counts);
        return tag;
    }

    private static Blessing load(CompoundTag tag, HolderLookup.Provider registries) {
        Blessing blessing = new Blessing();
        long[] positions = tag.getLongArray("positions");
        int[] counts = tag.getIntArray("counts");
        for (int i = 0; i < Math.min(positions.length, counts.length); i++) {
            blessing.harvests.put(positions[i], counts[i]);
        }
        return blessing;
    }
}
