package me.naifhani.soulcraft;

import me.naifhani.soulcraft.land.Blessing;
import me.naifhani.soulcraft.land.Curse;
import me.naifhani.soulcraft.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SoulCraft implements ModInitializer {
	public static final String MOD_ID = "soulcraft";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		Curse.register();
		Blessing.register();
		ModItems.register();
		LOGGER.info("SoulCraft loaded!");
	}
}