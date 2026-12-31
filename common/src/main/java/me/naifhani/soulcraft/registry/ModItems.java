package me.naifhani.soulcraft.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import me.naifhani.soulcraft.SoulCraft;
import me.naifhani.soulcraft.land.Curse;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

public class ModItems {
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(SoulCraft.MOD_ID, Registries.ITEM);

    public static final RegistrySupplier<Item> PURITY_SEED = ITEMS.register("purity_seed",
            () -> new Item(new Item.Properties().arch$tab(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
                @Override
                public InteractionResult useOn(UseOnContext context) {
                    if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
                    if (!Curse.purify(level, context.getClickedPos())) return InteractionResult.PASS;
                    context.getItemInHand().shrink(1);
                    return InteractionResult.SUCCESS;
                }
            });

    public static void register() {
        ITEMS.register();
    }
}
