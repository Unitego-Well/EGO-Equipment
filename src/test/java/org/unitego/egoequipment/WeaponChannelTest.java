package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.EquipmentComponents;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.unitego.seedoflight.api.containment.WorkRisk.Channel.*;

class WeaponChannelTest {
	private final ServerPlayer owner = mock(ServerPlayer.class);
	private final LivingEntity target = mock(LivingEntity.class);
	private final RandomSource random = mock(RandomSource.class);
	private final ServerLevel level = mock(ServerLevel.class);
	private final MinecraftServer server = mock(MinecraftServer.class);
	private final DamageSource attack = mock(DamageSource.class);
	private final CombatRelations ledger = mock(CombatRelations.class);
	private MockedStatic<CombatRelations> relations;
	private ItemStack stack;
	private long time = 100;

	@BeforeEach void setup() {
		relations = mockStatic(CombatRelations.class);
		relations.when(() -> CombatRelations.get(server)).thenReturn(ledger);
		when(owner.getRandom()).thenReturn(random);
		when(owner.isAlive()).thenReturn(true);
		when(owner.isCreative()).thenReturn(true);
		when(owner.getMainHandItem()).thenAnswer(call -> stack);
		when(owner.level()).thenReturn(level);
		when(target.isAlive()).thenReturn(true);
		when(target.isAttackable()).thenReturn(true);
		when(target.attackable()).thenReturn(true);
		doReturn(EntityType.COW).when(target).getType();
		when(target.getPersistentData()).thenReturn(new CompoundTag());
		when(target.level()).thenReturn(level);
		when(target.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		when(target.getAttributeValue(CombatAttributes.DAMAGE_TAKEN)).thenReturn(1D);
		when(attack.getEntity()).thenReturn(owner);
		when(attack.getDirectEntity()).thenReturn(owner);
		when(attack.is(DamageTypes.PLAYER_ATTACK)).thenReturn(true);
		when(level.getServer()).thenReturn(server);
		when(level.getGameTime()).thenAnswer(call -> time);
		var players = mock(PlayerList.class);
		var ownerId = UUID.randomUUID();
		var victimId = UUID.randomUUID();
		when(owner.getUUID()).thenReturn(ownerId);
		when(target.getUUID()).thenReturn(victimId);
		when(server.getPlayerList()).thenReturn(players);
		when(players.getPlayer(ownerId)).thenReturn(owner);
		when(level.getEntity(ownerId)).thenReturn(owner);
		when(level.getEntity(victimId)).thenReturn(target);
		var data = new AttachmentHolder() {};
		when(level.getData(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return data.getData(type);
		});
		when(level.getExistingDataOrNull(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return data.getExistingDataOrNull(type);
		});
	}

	@AfterEach void close() { relations.close(); }

	private static ItemStack weapon(String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_weapon"));
		var weapon = assertInstanceOf(Weapons.Weapon.class, item);
		var components = DataComponentMap.builder().set(EquipmentComponents.CHANNELS.get(), weapon.pattern.component).build();
		return new ItemStack(Holder.direct(weapon, components));
	}

	private static CustomData legacy(String selection, String... channels) {
		var data = new CompoundTag();
		var list = new ListTag();
		for (var channel : channels) list.add(StringTag.valueOf(channel));
		data.put("channels", list);
		data.putString("selection", selection);
		return CustomData.of(data);
	}

	private LivingIncomingDamageEvent hit() {
		return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(target, new DamageContainer(attack, 4)));
	}

	private void finish(LivingIncomingDamageEvent event) {
		assertFalse(event.isCanceled());
		NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(target, event.getContainer()));
		NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(target, event.getContainer()));
	}

	private void tick() {
		time++;
		NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
	}

	@Test void nativeAttackUsesTheLegacyFixedColorAndRejectsBrokenOrRemovedComponents() {
		stack = weapon("detonating_baton");
		var key = EquipmentComponents.CHANNELS.get();
		assertEquals(legacy("FIXED", "PHYSICS"), stack.get(key));
		when(target.getAttributeValue(CombatAttributes.PHYSICAL)).thenReturn(1D);
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D);
		assertEquals(4, hit().getAmount());
		stack.set(key, legacy("FIXED", "SPIRIT"));
		assertEquals(2, hit().getAmount());
		for (var invalid : List.of(legacy("RANDOM"), legacy("SIMULTANEOUS"), legacy("FIXED", "SPIRIT", "PHYSICS"),
				legacy("FIXED", "INVALID"), legacy("INVALID", "PHYSICS"))) {
			stack.set(key, invalid);
			assertTrue(hit().isCanceled());
		}
		stack.remove(key);
		assertTrue(hit().isCanceled());
		verify(random, never()).nextInt(anyInt());
	}

	@Test void frostSplinterDealsSpiritDamageAndSlowsForSixtyTicksWithoutAnOverride() {
		var frost = weapon("frost_splinter");
		assertEquals(legacy("FIXED", "SPIRIT"), frost.get(EquipmentComponents.CHANNELS.get()));
		stack = new ItemStack(Holder.direct(frost.getItem(), DataComponentMap.EMPTY));
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D);
		var incoming = hit();
		assertEquals(2, incoming.getAmount());
		verify(target, never()).addEffect(any(MobEffectInstance.class));
		finish(incoming);
		verify(target).addEffect(argThat((MobEffectInstance effect) -> effect.getDuration() == 60
				&& effect.getEffect().is(Identifier.parse("lobecorp:ego_frost_slow"))));
	}

	@Test void absorbedAndCanceledNestedHitsCannotConsumeTheOuterHitFromTheSameSource() {
		stack = weapon("frost_splinter");
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D, 0D, 1D);
		var outer = hit();
		var absorbed = hit();
		assertEquals(0, absorbed.getAmount());
		finish(absorbed);
		hit().setCanceled(true);
		verify(target, never()).addEffect(any(MobEffectInstance.class));
		finish(outer);
		tick();
		verify(target).addEffect(any(MobEffectInstance.class));
	}

	@Test void twoResourceLossesAndHealthDamageOnlyStartOneChain() {
		stack = weapon("amita");
		stack.set(EquipmentComponents.CHANNELS.get(), legacy("SIMULTANEOUS", "PHYSICS", "SPIRIT", "THE_SOUL"));
		when(target.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(target.getAttribute(CombatAttributes.MAX_SOUL)).thenReturn(mock(AttributeInstance.class));
		when(target.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
		when(target.getAttributeValue(CombatAttributes.MAX_SOUL)).thenReturn(20D);
		when(target.getAttributeValue(CombatAttributes.PHYSICAL)).thenReturn(1D);
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D);
		when(target.getAttributeValue(CombatAttributes.SOUL)).thenReturn(1D);
		var incoming = hit();
		assertEquals(4, incoming.getAmount());
		assertFalse(target.getPersistentData().contains("containment:rationality"));
		assertFalse(target.getPersistentData().contains("containment:soul"));
		finish(incoming);
		assertEquals(16, target.getPersistentData().getFloatOr("containment:rationality", -1));
		assertEquals(16, target.getPersistentData().getFloatOr("containment:soul", -1));
		try (var combat = mockStatic(CombatResources.class, RETURNS_MOCKS)) {
			tick();
			tick();
			tick();
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(PHYSICS, 4F, SPIRIT, 4F, THE_SOUL, 4F)), times(2));
		}
	}

	@Test void canceledResourceHitCannotApplyFrostAtTickEnd() {
		stack = weapon("frost_splinter");
		when(target.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(target.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D);
		var canceled = hit();
		canceled.setCanceled(true);
		tick();
		assertFalse(target.getPersistentData().contains("containment:rationality"));
		verify(target, never()).addEffect(any(MobEffectInstance.class));
		var valid = hit();
		assertEquals(0, valid.getAmount());
		finish(valid);
		tick();
		verify(target).addEffect(any(MobEffectInstance.class));
	}

	@Test void lowHealthFriendlyFireUsesTheSameBoundaryAsTheWeaponBonus() {
		when(ledger.allied(owner.getUUID(), target.getUUID())).thenReturn(true);
		when(owner.getMaxHealth()).thenReturn(20F);
		when(owner.getHealth()).thenReturn(10F);
		when(target.getAttributeValue(CombatAttributes.PHYSICAL)).thenReturn(1D);
		stack = weapon("crimson_scar");
		assertTrue(hit().isCanceled());
		stack = weapon("cobalt_scar");
		assertEquals(6, hit().getAmount());
		when(owner.getHealth()).thenReturn(9F);
		stack = weapon("crimson_scar");
		assertEquals(6, hit().getAmount());
	}

	@Test void simultaneousColorsKeepTheFullAmountAndSurviveMutationBetweenHits() {
		stack = weapon("amita");
		stack.set(EquipmentComponents.CHANNELS.get(), legacy("SIMULTANEOUS", "THE_SOUL", "SPIRIT", "THE_SOUL"));
		try (var combat = mockStatic(CombatResources.class, RETURNS_MOCKS)) {
			finish(hit());
			stack.set(EquipmentComponents.CHANNELS.get(), legacy("FIXED", "EROSION"));
			tick();
			tick();
			tick();
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(THE_SOUL, 4F, SPIRIT, 4F)), times(3));
			verify(random, never()).nextInt(anyInt());
		}
	}

	@Test void randomUsesOneDrawPerBurstAndReplacingTheSourceCancelsOutstandingHits() {
		stack = weapon("amita");
		stack.set(EquipmentComponents.CHANNELS.get(), legacy("RANDOM", "PHYSICS", "EROSION"));
		when(random.nextInt(2)).thenReturn(1, 0);
		try (var combat = mockStatic(CombatResources.class, RETURNS_MOCKS)) {
			finish(hit());
			tick();
			tick();
			verify(random).nextInt(2);
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(EROSION, 4F)), times(3));
			finish(hit());
			stack = stack.copy();
			tick();
			tick();
			verify(random, times(2)).nextInt(2);
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(PHYSICS, 4F)));
		}
	}

	@Test void moonlightSpecialRetainsItsOwnErosionAndOrdinaryHitsUseTheStack() {
		stack = weapon("moonlight");
		stack.set(EquipmentComponents.CHANNELS.get(), legacy("FIXED", "THE_SOUL"));
		when(random.nextFloat()).thenReturn(0.15F, 0.14F);
		assertEquals(Map.of(THE_SOUL, 4F), AttackPattern.MOONLIGHT.roll(owner, 4).amounts());
		var special = AttackPattern.MOONLIGHT.roll(owner, 4);
		assertEquals(Map.of(EROSION, 5.5F), special.amounts());
		assertEquals(List.of(5.5F, 10F), special.later());
	}

	@Test void mimicryAcceptsAStackOverrideWhileStaffContactStaysPhysical() {
		var key = EquipmentComponents.CHANNELS.get();
		var types = legacy("FIXED", "SPIRIT");
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D);
		stack = weapon("mimicry");
		stack.set(key, types);
		assertEquals(2, hit().getAmount());
		stack = weapon("in_the_name_of_love_and_hate");
		assertEquals(legacy("RANDOM", "PHYSICS", "SPIRIT", "EROSION", "THE_SOUL"), stack.get(key));
		stack.set(key, types);
		assertEquals(4, hit().getAmount());
		assertEquals(legacy("SIMULTANEOUS", "PHYSICS", "SPIRIT", "EROSION", "THE_SOUL"), weapon("twilight").get(key));
	}

	private void prepareFlight() {
		when(server.isSameThread()).thenReturn(true);
		when(level.dimension()).thenReturn(Level.OVERWORLD);
		when(owner.getEyePosition()).thenReturn(Vec3.ZERO);
		when(owner.getBoundingBox()).thenReturn(new AABB(-0.3, -1, -0.3, 0.3, 1, 0.3));
		when(owner.getMainArm()).thenReturn(HumanoidArm.RIGHT);
		when(owner.getLookAngle()).thenReturn(new Vec3(0, 0, 1));
		var border = mock(WorldBorder.class);
		when(level.getWorldBorder()).thenReturn(border);
		when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
		when(level.hasChunksAt(any(BlockPos.class), any(BlockPos.class))).thenReturn(true);
		var miss = mock(BlockHitResult.class);
		when(miss.getType()).thenReturn(HitResult.Type.MISS);
		when(level.clip(any())).thenReturn(miss);
		when(target.getBoundingBox()).thenReturn(new AABB(-1, -1, -1, 1, 1, 1));
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(), any())).thenAnswer(call -> {
			Predicate<LivingEntity> filter = call.getArgument(2);
			return filter.test(target) ? List.of(target) : List.of();
		});
	}

	@Test void eachDreamAndBlossomSegmentRequeriesTargetsInTheSameStepAfterSwitchingStacks() {
		prepareFlight();
		var second = mock(LivingEntity.class);
		when(second.isAlive()).thenReturn(true);
		when(second.getUUID()).thenReturn(UUID.randomUUID());
		when(second.getBoundingBox()).thenReturn(new AABB(-1, -1, 2, 1, 1, 3));
		doReturn(List.of(target), List.of(second), List.of(second), List.of(target), List.of(second), List.of(second))
				.when(level).getEntitiesOfClass(eq(LivingEntity.class), any(), any());
		try (var combat = mockStatic(CombatResources.class, RETURNS_MOCKS)) {
			for (var name : List.of("engulfing_dream", "cherry_blossoms")) {
				stack = weapon(name);
				var action = ((Weapons.Weapon) stack.getItem()).skill;
				Skills.cast(owner, stack, action, 1.5F);
				stack.set(EquipmentComponents.CHANNELS.get(), legacy("FIXED", "PHYSICS"));
				stack = ItemStack.EMPTY;
				tick();
				combat.verify(() -> CombatResources.prepare(target, owner, Map.of(SPIRIT, 1.5F)));
				combat.verify(() -> CombatResources.prepare(second, owner, Map.of(SPIRIT, 1.5F)), times(2));
				combat.clearInvocations();
				tick();
				combat.verifyNoInteractions();
			}
		}
	}

	@Test void flightTakesTheFiringStackEvenWhenTheOtherHandHoldsAnotherWeapon() {
		prepareFlight();
		stack = weapon("solemn_lament_white");
		var other = weapon("solemn_lament_black");
		other.set(EquipmentComponents.CHANNELS.get(), legacy("SIMULTANEOUS", "PHYSICS", "THE_SOUL"));
		try (var combat = mockStatic(CombatResources.class, RETURNS_MOCKS)) {
			Skills.cast(owner, other, Skills.BLACK, 7);
			other.set(EquipmentComponents.CHANNELS.get(), legacy("FIXED", "EROSION"));
			tick();
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(PHYSICS, 7F, THE_SOUL, 7F)));
		}
	}

	@Test void starsSnapshotThePhysicalHandAimAttributeAndWeaponAtLaunch() {
		prepareFlight();
		var access = mock(RegistryAccess.class);
		Registry<DamageType> types = mock();
		Holder.Reference<DamageType> type = mock();
		var key = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse("lobecorp:weapon_star_physics"));
		when(level.registryAccess()).thenReturn(access);
		when(access.lookupOrThrow(Registries.DAMAGE_TYPE)).thenReturn(types);
		when(types.getOrThrow(key)).thenReturn(type);
		var damage = new AttributeInstance(Attributes.ATTACK_DAMAGE, ignored -> {});
		when(owner.getAttribute(Attributes.ATTACK_DAMAGE)).thenReturn(damage);
		when(target.getAttributeValue(CombatAttributes.PHYSICAL)).thenReturn(1D);
		var channels = EquipmentComponents.CHANNELS.get();
		var fixed = legacy("FIXED", "PHYSICS");
		for (var arm : List.of(HumanoidArm.RIGHT, HumanoidArm.LEFT)) {
			stack = weapon("in_the_name_of_love_and_hate");
			stack.set(channels, fixed);
			var fired = stack;
			when(owner.getMainArm()).thenReturn(arm);
			when(owner.getYRot()).thenReturn(90F);
			when(owner.getXRot()).thenReturn(-30F);
			damage.setBaseValue(11);
			Skills.stars(owner, stack, false);
			stack.set(channels, legacy("FIXED", "SPIRIT"));
			stack = ItemStack.EMPTY;
			when(owner.getYRot()).thenReturn(0F);
			when(owner.getXRot()).thenReturn(0F);
			damage.setBaseValue(1);
			tick();
			var path = ArgumentCaptor.forClass(ClipContext.class);
			verify(level).clip(path.capture());
			var from = path.getValue().getFrom();
			assertEquals(0, from.distanceTo(new Vec3(0, 0, arm == HumanoidArm.LEFT ? 0.3 : -0.3)), 1e-6);
			var direction = Vec3.directionFromRotation(-30, 90).normalize();
			assertEquals(0, path.getValue().getTo().subtract(from).distanceTo(direction.scale(0.6)), 1e-6);
			var source = ArgumentCaptor.forClass(DamageSource.class);
			verify(target).hurtServer(eq(level), source.capture(), eq(11F));
			assertSame(type, source.getValue().typeHolder());
			assertTrue(source.getValue().is(DamageTypeTags.BYPASSES_COOLDOWN));
			var snapshot = source.getValue().getWeaponItem();
			assertNotSame(fired, snapshot);
			assertSame(fired.getItem(), snapshot.getItem());
			assertEquals(fixed, snapshot.get(channels));
			clearInvocations(level, target);
		}
	}

	@Test void eachStarDrawsAtLaunchAndSimultaneousStarsUseOnePriorityColor() {
		prepareFlight();
		stack = weapon("in_the_name_of_love_and_hate");
		var key = EquipmentComponents.CHANNELS.get();
		stack.set(key, legacy("RANDOM", "EROSION", "SPIRIT"));
		when(random.nextInt(2)).thenReturn(0, 1, 0);
		var damage = new AttributeInstance(Attributes.ATTACK_DAMAGE, ignored -> {});
		damage.setBaseValue(6);
		when(owner.getAttribute(Attributes.ATTACK_DAMAGE)).thenReturn(damage);
		try (var combat = mockStatic(CombatResources.class, RETURNS_MOCKS)) {
			Skills.stars(owner, stack, true);
			verify(random, times(3)).nextInt(2);
			stack.set(key, legacy("SIMULTANEOUS", "SPIRIT", "THE_SOUL", "EROSION"));
			Skills.stars(owner, stack, false);
			tick();
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(EROSION, 6F)), times(2));
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(SPIRIT, 6F)));
			combat.verify(() -> CombatResources.prepare(target, owner, Map.of(THE_SOUL, 6F)));
		}
	}
}
