package org.unitego.egoequipment;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.ISlotType;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.SlotContext;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;
import org.unitego.seedoflight.api.virtue.VirtueType;
import org.unitego.seedoflight.api.containment.GatherBlueprintsEvent;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;
import org.unitego.seedoflight.api.hitbox.BoxSize;
import org.unitego.seedoflight.api.transform.LcTransform;
import org.unitego.seedoflight.api.volume.util.SdfQueryUtil;

import java.util.EnumMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class EquipmentTest {
	@Test void allWeaponRequirementsRoundTripAndRespectRatingsAndStackOverrides() {
		var items = BuiltInRegistries.ITEM;
		var player = mock(ServerPlayer.class);
		var stack = mock(ItemStack.class);
		var points = new EnumMap<VirtueType, AttributeInstance>(VirtueType.class);
		for (var type : VirtueType.values()) {
			var value = new AttributeInstance(type.attribute(), ignored -> {});
			points.put(type, value);
			when(player.getAttribute(type.attribute())).thenReturn(value);
		}
		int restricted = 0;
		for (var item : items) {
			if (!(item instanceof Weapons.EgoWeapon weapon)) continue;
			var encoded = VirtueRequirements.CODEC.encodeStart(NbtOps.INSTANCE, weapon.requirements()).getOrThrow();
			assertEquals(weapon.requirements(), VirtueRequirements.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow());
			if (!weapon.allowed(player, stack)) restricted++;
		}
		assertEquals(43, restricted);
		var magic = (Weapons.Weapon) items.getValue(Identifier.parse("lobecorp:magic_bullet_weapon"));
		points.get(VirtueType.TEMPERANCE).setBaseValue(44);
		assertFalse(magic.allowed(player, stack));
		points.get(VirtueType.TEMPERANCE).setBaseValue(45);
		assertTrue(magic.allowed(player, stack));
		var mimicry = (Weapons.Weapon) items.getValue(Identifier.parse("lobecorp:mimicry_weapon"));
		points.get(VirtueType.FORTITUDE).setBaseValue(85);
		assertFalse(mimicry.allowed(player, stack));
		points.values().forEach(value -> value.setBaseValue(85));
		assertTrue(mimicry.allowed(player, stack));
		var twilight = (Weapons.Weapon) items.getValue(Identifier.parse("lobecorp:twilight_weapon"));
		points.values().forEach(value -> value.setBaseValue(110));
		assertFalse(twilight.allowed(player, stack));
		when(player.isCreative()).thenReturn(true);
		assertTrue(twilight.allowed(player, stack));
		when(player.isCreative()).thenReturn(false);
		points.values().forEach(value -> value.setBaseValue(111));
		assertTrue(twilight.allowed(player, stack));
		var override = VirtueRequirements.builder().atMost(VirtueRequirements.Target.JUSTICE,
				VirtueRequirements.Scale.EFFECTIVE_VALUE, 100).build();
		var encoded = VirtueRequirements.CODEC.encodeStart(NbtOps.INSTANCE, override).getOrThrow();
		when(stack.get(EquipmentComponents.REQUIREMENTS.get())).thenReturn(CustomData.of(encoded.asCompound().orElseThrow()));
		assertFalse(twilight.allowed(player, stack));
	}

	@Test void suitSlotAndStackRequirementsApplyToTheWearer() {
		var suit = (ArmorSuits.Suit) BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:mimicry_suit"));
		var wearer = mock(ServerPlayer.class);
		var stack = mock(ItemStack.class);
		var primary = new SlotContext("ego_curios_suit", wearer, 0, false, true);
		assertTrue(suit.canEquip(primary, stack));
		assertFalse(suit.canEquip(new SlotContext("ego_curios_suit", wearer, 1, false, true), stack));
		assertFalse(suit.canEquip(new SlotContext("ego_curios_suit", wearer, 0, true, true), stack));
		var requirement = VirtueRequirements.fromLegacy(2, 0, 0, 0, 0);
		var encoded = VirtueRequirements.CODEC.encodeStart(NbtOps.INSTANCE, requirement).getOrThrow();
		when(stack.get(EquipmentComponents.REQUIREMENTS.get())).thenReturn(CustomData.of(encoded.asCompound().orElseThrow()));
		assertFalse(suit.canEquip(primary, stack));
		assertFalse(suit.canEquipFromUse(primary, stack));
		var points = new AttributeInstance(VirtueType.FORTITUDE.attribute(), ignored -> {});
		when(wearer.getAttribute(VirtueType.FORTITUDE.attribute())).thenReturn(points);
		points.setBaseValue(30);
		assertTrue(suit.canEquipFromUse(primary, stack));
	}

	@Test void wornSuitLosesAndRegainsModifiersWithoutEjectionOrStacking() {
		var suit = (ArmorSuits.Suit) BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:mimicry_suit"));
		var wearer = mock(ServerPlayer.class);
		when(wearer.level()).thenReturn(mock(ServerLevel.class));
		var stack = new ItemStack(Holder.direct(suit, DataComponentMap.EMPTY));
		var requirement = VirtueRequirements.fromLegacy(2, 0, 0, 0, 0);
		var encoded = VirtueRequirements.CODEC.encodeStart(NbtOps.INSTANCE, requirement).getOrThrow();
		stack.set(EquipmentComponents.REQUIREMENTS.get(), CustomData.of(encoded.asCompound().orElseThrow()));
		var primary = new SlotContext("ego_curios_suit", wearer, 0, false, true);
		var inventory = mock(ICuriosItemHandler.class);
		var slot = mock(ICurioStacksHandler.class);
		var stacks = mock(IDynamicStackHandler.class);
		when(inventory.getStacksHandler(primary.identifier())).thenReturn(Optional.of(slot));
		when(slot.getStacks()).thenReturn(stacks);
		when(stacks.getSlots()).thenReturn(1);
		when(stacks.getStackInSlot(0)).thenReturn(stack);
		var points = new AttributeInstance(VirtueType.FORTITUDE.attribute(), ignored -> {});
		var armor = new AttributeInstance(Attributes.ARMOR, ignored -> {});
		when(wearer.getAttribute(VirtueType.FORTITUDE.attribute())).thenReturn(points);
		when(wearer.getAttribute(Attributes.ARMOR)).thenReturn(armor);
		var defaults = suit.getDefaultCurioAttributeModifiers(stack);
		var event = NeoForge.EVENT_BUS.post(new CurioAttributeModifierEvent(stack, defaults));
		assertTrue(event.build().modifiers().isEmpty());
		var type = mock(ISlotType.class);
		try (var api = mockStatic(CuriosApi.class); var types = mockStatic(ISlotType.class)) {
			types.when(() -> ISlotType.get(primary.identifier())).thenReturn(type);
			api.when(() -> CuriosApi.getCuriosInventory(wearer)).thenReturn(Optional.of(inventory));
			points.setBaseValue(30);
			suit.onEquip(primary, ItemStack.EMPTY, stack);
			double equipped = armor.getValue();
			assertTrue(equipped > 0);
			when(wearer.getExistingDataOrNull(ArmorSuits.ACTIVE)).thenReturn(defaults);
			suit.curioTick(primary, stack);
			assertEquals(equipped, armor.getValue());
			points.setBaseValue(29);
			assertTrue(suit.canEquip(primary, stack));
			assertFalse(suit.canEquipFromUse(primary, stack));
			suit.curioTick(primary, stack);
			assertEquals(0, armor.getValue());
			when(wearer.getExistingDataOrNull(ArmorSuits.ACTIVE)).thenReturn(null);
			points.setBaseValue(30);
			suit.curioTick(primary, stack);
			assertEquals(equipped, armor.getValue());
			when(wearer.getExistingDataOrNull(ArmorSuits.ACTIVE)).thenReturn(defaults);
			suit.onUnequip(primary, ItemStack.EMPTY, stack);
			assertEquals(0, armor.getValue());
		}
	}

	@Test void originalsAndMirrorsUseThePhysicalHandForEveryCombo() {
		for (var action : Combo.Motion.values()) {
			var right = new WeaponMotion(1, 0, 1, Optional.of(action), false, false).sample(action.begin);
			var left = new WeaponMotion(1, 0, 1, Optional.of(action), true, false).sample(action.begin);
			assertEquals(HumanoidArm.RIGHT, right.arm());
			assertEquals(HumanoidArm.LEFT, left.arm());
			assertTrue(right.pose().bones().containsKey("right_item"));
			assertTrue(left.pose().bones().containsKey("left_item"));
			assertTrue(right.grip().matrix().isFinite());
			assertTrue(left.grip().matrix().isFinite());
		}
		var guard = new WeaponMotion(1, 0, 1, Optional.empty(), false, false);
		assertTrue(guard.sample(1).grip().matrix().isFinite());
		assertTrue(guard.sample(10).grip().matrix().isFinite());
	}
	@Test void sweptContactsFollowTheHeldBoneAndRespectTheWindow() {
		for (var motion : Combo.Motion.values()) {
			if (motion == Combo.Motion.PUSH) continue;
			var track = new WeaponMotion(1, 0, 1, Optional.of(motion), false, false);
			var sweep = track.sweep(motion.begin + 1, LcTransform.identity());
			var center = track.sample(motion.begin + 0.5).heldBox(LcTransform.identity(),
					new BoxSize(1, 1, 1), 0).position();
			assertNotNull(sweep.contact(AABB.ofSize(center, 0.5, 1, 0.5)), motion.name());
			assertNull(sweep.contact(AABB.ofSize(center.add(20, 0, 0), 0.5, 1, 0.5)));
			assertThrows(IllegalArgumentException.class, () -> track.sweep(motion.end + 2, LcTransform.identity()));
		}
	}
	@Test void dailyRewardsResetAndLegacyStatusEffectsAreRegistered() {
		var first = new EquipmentEffects.Daily(-1, 0).killed(10).killed(10);
		assertEquals(2, first.kills());
		assertEquals(1, first.killed(11).kills());
		for (var name : List.of("smile_reward", "red_eyes_hunting", "red_eyes_speed", "fragments_spirit", "gold_rush_power", "gold_rush_cost", "frost_slow")) {
			assertTrue(BuiltInRegistries.MOB_EFFECT.containsKey(Identifier.parse("lobecorp:ego_" + name)), name);
		}
	}
	@Test void arcIsAnOrientedShellAndDoesNotFillItsCenter() {
		var arc = Slash.Visual.ARC;
		assertFalse(SdfQueryUtil.contains(arc.program(), Vec3.ZERO, 0));
		assertTrue(arc.samples().size() > 20);
		for (var point : arc.samples()) assertTrue(SdfQueryUtil.contains(arc.program(), point, 0));
		var slash = new Slash(Vec3.ZERO, 90, 0, false, true);
		assertTrue(slash.placement().localToWorld(new Vec3(0, 0, 1)).x < -3);
	}
	@Test void followUpsAndRepeatedContactsAreLimitedToTheirOwnWindows() {
		assertSame(Combo.Motion.THIRD, Combo.Motion.LIGHT.next().next());
		assertSame(Combo.Motion.THIRD, Combo.Motion.COUNTER.next().next());
		assertNull(Combo.Motion.THIRD.next());
		assertNull(Combo.Motion.STAFF.next().next());
		assertEquals(2.5F, Combo.Motion.COUNTER.power);
		var hit = new Combo.Contact(1, 80);
		assertFalse(hit.accepts(Combo.Motion.HEAVY, 100, 1));
		assertFalse(hit.accepts(Combo.Motion.SPECIAL, 81, 1));
		assertTrue(hit.accepts(Combo.Motion.SPECIAL, 82, 1));
		assertTrue(hit.accepts(Combo.Motion.SPECIAL, 81, 2));
		assertFalse(new Combo.Contact(5, 80).accepts(Combo.Motion.SPECIAL, 100, 4));
	}
	@Test void multiHitAndConditionalPlansKeepTheirChannelAndThresholds() {
		var random = RandomSource.create(11);
		var gaze = AttackPattern.GAZE.roll(random, 3, 1);
		assertEquals(3F, gaze.amounts().get(Channel.PHYSICS));
		assertEquals(8, gaze.later().size());
		assertEquals(5, AttackPattern.JUSTITIA.roll(random, 3, 1).hits());
		assertEquals(1, AttackPattern.STAR.roll(random, 1, 0.29F).hits());
		assertEquals(2, AttackPattern.STAR.roll(random, 1, 0.3F).hits());
		assertEquals(3, AttackPattern.STAR.roll(random, 1, 0.6F).hits());
		assertEquals(10F, AttackPattern.CRIMSON.roll(random, 10, 0.5F).amounts().get(Channel.PHYSICS));
		assertEquals(15F, AttackPattern.COBALT.roll(random, 10, 0.5F).amounts().get(Channel.PHYSICS));
		assertEquals(4, AttackPattern.TWILIGHT.roll(random, 2, 0).amounts().size());
		assertEquals(0, AttackPattern.TEARS.roll(random, 0, 0).hits());
		boolean changed = false;
		for (int trial = 0; trial < 100; trial++) {
			var plan = AttackPattern.MOONLIGHT.roll(random, 9, 1);
			if (plan.hits() == 3) {
				changed = true;
				assertEquals(5.5F, plan.amounts().get(Channel.EROSION));
				assertEquals(10F, plan.later().getLast());
			} else assertEquals(9F, plan.amounts().get(Channel.SPIRIT));
		}
		assertTrue(changed);
	}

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
		assertEquals(69, items.stream().filter(Weapons.EgoWeapon.class::isInstance).count());
		assertEquals(66, items.stream().filter(Weapons.Weapon.class::isInstance).count());
		assertEquals(3, items.stream().filter(EgoCrossbowItem.class::isInstance).count());
		assertEquals(63, items.stream().filter(ArmorSuits.Suit.class::isInstance).count());
		assertTrue(items.getOptional(Identifier.parse("lobecorp:magic_bullet_curios")).isEmpty());
		assertTrue(NeoForge.EVENT_BUS.post(new GatherBlueprintsEvent()).defaults().isEmpty());
	}
}
