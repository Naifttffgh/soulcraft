package me.naifhani.soulcraft.neoforge;

import me.naifhani.soulcraft.SoulCraft;
import net.neoforged.fml.common.Mod;

@Mod(SoulCraft.MOD_ID)
public final class SoulCraftNeoForge {
    public SoulCraftNeoForge() {
        // Run our common setup.
        SoulCraft.init();
    }
}
