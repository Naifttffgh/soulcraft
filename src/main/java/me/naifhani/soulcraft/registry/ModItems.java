package me.naifhani.soulcraft.registry;

import me.naifhani.soulcraft.land.Curse;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

public class ModItems {
    public static final Item PURITY_SEED = Registry.register(
            BuiltInRegistries.ITEM,
            ResourceLocation.fromNamespaceAndPath("soulcraft", "purity_seed"),
            new Item(new Item.Properties()) {
                @Override
                public InteractionResult useOn(UseOnContext context) {
                    if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
                    if (!Curse.purify(level, context.getClickedPos())) return InteractionResult.PASS;
                    context.getItemInHand().shrink(1);
                    return InteractionResult.SUCCESS;
                }
            });

    public static void register() {
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(entries -> entries.accept(PURITY_SEED));
    }
}