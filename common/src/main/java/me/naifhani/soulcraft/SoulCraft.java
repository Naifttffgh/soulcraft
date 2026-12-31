package me.naifhani.soulcraft;

import me.naifhani.soulcraft.land.Blessing;
import me.naifhani.soulcraft.land.Curse;
import me.naifhani.soulcraft.registry.ModItems;
import me.naifhani.soulcraft.village.Reputation;

public final class SoulCraft {
    public static final String MOD_ID = "soulcraft";

    public static void init() {
        ModItems.register();
        Curse.register();
        Blessing.register();
        Reputation.register();   // داخل init()
    }
}
