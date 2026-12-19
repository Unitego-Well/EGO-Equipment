package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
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
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.EquipmentComponents;

import java.util.List;
import java.util.Map;
import java.util.UUID;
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
	private ItemStack stack;
	private long time = 100;

	@BeforeEach void setup() {
		when(owner.getRandom()).thenReturn(random);
		when(owner.isAlive()).thenReturn(true);
		when(owner.isCreative()).thenReturn(true);
		when(owner.getMainHandItem()).thenAnswer(call -> stack);
		when(owner.level()).thenReturn(level);
		when(target.isAlive()).thenReturn(true);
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
		assertEquals(2, hit().getAmount());
		verify(target).addEffect(argThat((MobEffectInstance effect) -> effect.getDuration() == 60
				&& effect.getEffect().is(Identifier.parse("lobecorp:ego_frost_slow"))));
	}

	@Test void simultaneousColorsKeepTheFullAmountAndSurviveMutationBetweenHits() {
		stack = weapon("engulfing_dream");
		stack.set(EquipmentComponents.CHANNELS.get(), legacy("SIMULTANEOUS", "THE_SOUL", "SPIRIT", "THE_SOUL"));
		try (var combat = mockStatic(CombatResources.class); var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(server)).thenReturn(mock(CombatRelations.class));
			assertFalse(hit().isCanceled());
			stack.set(EquipmentComponents.CHANNELS.get(), legacy("FIXED", "EROSION"));
			tick();
			tick();
			tick();
			combat.verify(() -> CombatResources.resolve(target, owner, Map.of(THE_SOUL, 4F, SPIRIT, 4F)), times(3));
			verify(random, never()).nextInt(anyInt());
		}
	}

	@Test void randomUsesOneDrawPerBurstAndReplacingTheSourceCancelsOutstandingHits() {
		stack = weapon("engulfing_dream");
		stack.set(EquipmentComponents.CHANNELS.get(), legacy("RANDOM", "PHYSICS", "EROSION"));
		when(random.nextInt(2)).thenReturn(1, 0);
		try (var combat = mockStatic(CombatResources.class); var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(server)).thenReturn(mock(CombatRelations.class));
			hit();
			tick();
			tick();
			verify(random).nextInt(2);
			combat.verify(() -> CombatResources.resolve(target, owner, Map.of(EROSION, 4F)), times(3));
			hit();
			stack = stack.copy();
			tick();
			tick();
			verify(random, times(2)).nextInt(2);
			combat.verify(() -> CombatResources.resolve(target, owner, Map.of(PHYSICS, 4F)));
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
		when(owner.getLookAngle()).thenReturn(new Vec3(0, 0, 1));
		var border = mock(WorldBorder.class);
		when(level.getWorldBorder()).thenReturn(border);
		when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
		when(level.hasChunksAt(any(BlockPos.class), any(BlockPos.class))).thenReturn(true);
		var miss = mock(BlockHitResult.class);
		when(miss.getType()).thenReturn(HitResult.Type.MISS);
		when(level.clip(any())).thenReturn(miss);
		when(target.getBoundingBox()).thenReturn(new AABB(-1, -1, -1, 1, 1, 1));
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(), any())).thenReturn(List.of(target));
	}

	@Test void flightTakesTheFiringStackEvenWhenTheOtherHandHoldsAnotherWeapon() {
		prepareFlight();
		stack = weapon("solemn_lament_white");
		var other = weapon("solemn_lament_black");
		other.set(EquipmentComponents.CHANNELS.get(), legacy("SIMULTANEOUS", "PHYSICS", "THE_SOUL"));
		try (var combat = mockStatic(CombatResources.class); var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(server)).thenReturn(mock(CombatRelations.class));
			Skills.cast(owner, other, Skills.BLACK, 7);
			other.set(EquipmentComponents.CHANNELS.get(), legacy("FIXED", "EROSION"));
			tick();
			combat.verify(() -> CombatResources.resolve(target, owner, Map.of(PHYSICS, 7F, THE_SOUL, 7F)));
		}
	}

	@Test void eachStarDrawsAtLaunchAndSimultaneousStarsUseOnePriorityColor() {
		prepareFlight();
		stack = weapon("in_the_name_of_love_and_hate");
		var key = EquipmentComponents.CHANNELS.get();
		stack.set(key, legacy("RANDOM", "EROSION", "SPIRIT"));
		when(random.nextInt(2)).thenReturn(0, 1, 0);
		try (var combat = mockStatic(CombatResources.class); var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(server)).thenReturn(mock(CombatRelations.class));
			Skills.stars(owner, 6, 0, 0, true);
			verify(random, times(3)).nextInt(2);
			stack.set(key, legacy("SIMULTANEOUS", "SPIRIT", "THE_SOUL", "EROSION"));
			Skills.stars(owner, 6, 0, 0, false);
			tick();
			combat.verify(() -> CombatResources.resolve(target, owner, Map.of(EROSION, 6F)), times(2));
			combat.verify(() -> CombatResources.resolve(target, owner, Map.of(SPIRIT, 6F)));
			combat.verify(() -> CombatResources.resolve(target, owner, Map.of(THE_SOUL, 6F)));
		}
	}
}
