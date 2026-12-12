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
	void activeActionsAreBoundToTheirRegisteredItems() {
		var items = BuiltInRegistries.ITEM;
		assertEquals(24, items.stream().filter(item -> item instanceof Weapons.Weapon weapon && weapon.skill != null).count());
		var magic = (Weapons.Weapon) items.getOptional(Identifier.parse("lobecorp:magic_bullet_weapon")).orElseThrow();
		assertSame(Skills.MAGIC, magic.skill);
		assertEquals(60, magic.skill.range());
		assertTrue(magic.skill.pierce());
		assertFalse(magic.skill.dual());
		assertTrue(Skills.BLACK.dual() && Skills.WHITE.dual());
		assertTrue(Skills.STAR.pierce());
		assertFalse(Skills.STAR.throughWalls());
	}

	@Test
	void armorPieceTotalsMatchWholeSuitAndAllLegacyIdsResolve() {
		var items = BuiltInRegistries.ITEM;
		assertEquals(189, items.stream().filter(ArmorSuits.Piece.class::isInstance).count());
		for (var grade : ArmorSuits.Grade.values()) {
			assertEquals(grade.defense, grade.byPart.values().stream().mapToInt(Integer::intValue).sum());
		}
		for (var baseline : new double[]{1, 1.5, 2}) {
			for (var factor : new double[]{0.2, 0.8, 1, 1.5, 2}) {
				assertEquals(factor, baseline + ArmorSuits.PARTS.stream()
						.mapToDouble(type -> ArmorSuits.resistance(type, factor, baseline)).sum(), 1.0e-9);
			}
		}
		for (var suit : items.stream().filter(ArmorSuits.Suit.class::isInstance).toList()) {
			var key = items.getKey(suit);
			for (var type : ArmorSuits.PARTS) {
				var part = key.withPath(path -> path.substring(0, path.length() - 4) + type.getName());
				assertInstanceOf(ArmorSuits.Piece.class, items.getOptional(part).orElseThrow());
				assertNotNull(getClass().getResource("/assets/lobecorp/items/" + part.getPath() + ".json"));
			}
		}
	}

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
