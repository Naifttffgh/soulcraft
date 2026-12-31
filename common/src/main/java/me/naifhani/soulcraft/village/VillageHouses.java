package me.naifhani.soulcraft.village;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

public class VillageHouses {

    // يدور أرض فاضية ومستوية ويبني بيت، ويرجع مكان الصندوق أو null
    static BlockPos tryBuild(ServerLevel level, BlockPos center, int radius, boolean hero) {
        int range = radius - 5;
        for (int attempt = 0; attempt < 60; attempt++) {
            int x = center.getX() + level.random.nextInt(range * 2 + 1) - range;
            int z = center.getZ() + level.random.nextInt(range * 2 + 1) - range;
            if (!level.hasChunksAt(x - 3, z - 3, x + 3, z + 3)) continue;
            int y = height(level, x, z);
            BlockPos floor = new BlockPos(x, y - 1, z);
            if (isFree(level, floor)) return build(level, floor, hero);
        }
        return null;
    }

    private static int height(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    // لازم 7×7 أرض طبيعية بنفس الارتفاع وفوقها فاضي، عشان ما يخرب أي بنيان
    private static boolean isFree(ServerLevel level, BlockPos floor) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                BlockPos ground = floor.offset(dx, 0, dz);
                if (height(level, ground.getX(), ground.getZ()) != floor.getY() + 1) return false;
                BlockState state = level.getBlockState(ground);
                if (!state.is(BlockTags.DIRT) && !state.is(BlockTags.SAND)) return false;
                for (int dy = 1; dy <= 5; dy++) {
                    BlockState above = level.getBlockState(ground.above(dy));
                    if (!above.canBeReplaced() || !above.getFluidState().isEmpty()) return false;
                }
            }
        }
        return true;
    }

    private static BlockPos build(ServerLevel level, BlockPos floor, boolean hero) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                set(level, floor.offset(dx, 0, dz), Blocks.OAK_PLANKS);
                set(level, floor.offset(dx, 4, dz), Blocks.SPRUCE_PLANKS);
                for (int dy = 1; dy <= 3; dy++) {
                    Block block = Blocks.AIR;
                    if (corner) block = Blocks.OAK_LOG;
                    else if (edge) block = dy == 2 && (dx == 0 || dz == 0) ? Blocks.GLASS : Blocks.OAK_PLANKS;
                    set(level, floor.offset(dx, dy, dz), block);
                }
            }
        }

        // الباب
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        level.setBlock(floor.offset(0, 1, 2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2);
        level.setBlock(floor.offset(0, 2, 2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);

        // السرير والشمعة
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        level.setBlock(floor.offset(-1, 1, 0), bed.setValue(BedBlock.PART, BedPart.FOOT), 2);
        level.setBlock(floor.offset(-1, 1, -1), bed.setValue(BedBlock.PART, BedPart.HEAD), 2);
        set(level, floor.offset(1, 1, 1), Blocks.TORCH);

        // الصندوق
        BlockPos chestPos = floor.offset(1, 1, -1);
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH), 2);
        if (level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
            Item[] loot = hero
                    ? new Item[]{Items.DIAMOND_PICKAXE, Items.DIAMOND_SWORD, Items.DIAMOND_AXE}
                    : new Item[]{Items.IRON_PICKAXE, Items.IRON_SWORD, Items.IRON_AXE};
            for (int i = 0; i < loot.length; i++) chest.setItem(11 + i, new ItemStack(loot[i]));
            chest.setItem(15, new ItemStack(Items.BREAD, 8));
        }
        return chestPos;
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), 2);
    }
}
