package org.unitego.egoequipment;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import org.junit.jupiter.api.Test;
import org.unitego.seedoflight.api.containment.GatherBlueprintsEvent;

import static org.junit.jupiter.api.Assertions.*;

class EquipmentTest {
	@Test
	void gearDoesNotRequireGiftOrFacilityRegistrations() {
		var mods = ModList.get();
		assertTrue(mods.isLoaded("seed_of_light"));
		assertFalse(mods.isLoaded("lobecorp"));
		assertFalse(mods.isLoaded("ego_abnormalities"));
		assertFalse(mods.isLoaded("ego_curios"));
		assertFalse(mods.isLoaded("containment"));
		var items = BuiltInRegistries.ITEM;
		assertEquals(69, items.stream().filter(Weapons.Weapon.class::isInstance).count());
		assertEquals(63, items.stream().filter(ArmorSuits.Suit.class::isInstance).count());
		assertTrue(items.getOptional(Identifier.parse("lobecorp:magic_bullet_curios")).isEmpty());
		assertTrue(NeoForge.EVENT_BUS.post(new GatherBlueprintsEvent()).defaults().isEmpty());
	}
}
