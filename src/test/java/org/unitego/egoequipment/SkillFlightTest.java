package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.unitego.seedoflight.api.combat.CombatAttachments;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SkillFlightTest {
	private final ServerLevel level = mock(ServerLevel.class);
	private final ServerPlayer actor = mock(ServerPlayer.class);
	private final CombatRelations relations = mock(CombatRelations.class);
	private final DamageSource damage = mock(DamageSource.class);
	private final UUID owner = UUID.randomUUID();
	private final Vec3 forward = new Vec3(0, 0, 1);

	@BeforeEach void setup() {
		var sources = mock(DamageSources.class);
		var border = mock(WorldBorder.class);
		when(level.dimension()).thenReturn(Level.OVERWORLD);
		when(level.getEntity(owner)).thenReturn(actor);
		when(actor.level()).thenReturn(level);
		when(actor.getUUID()).thenReturn(owner);
		when(actor.isAlive()).thenReturn(true);
		when(actor.damageSources()).thenReturn(sources);
		when(sources.indirectMagic(actor, actor)).thenReturn(damage);
		when(level.getWorldBorder()).thenReturn(border);
		when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
		when(level.hasChunksAt(any(BlockPos.class), any(BlockPos.class))).thenReturn(true);
	}

	private LivingEntity target(double distance) {
		return target(distance, mock(LivingEntity.class));
	}

	private LivingEntity target(double distance, LivingEntity entity) {
		when(entity.hurtServer(eq(level), eq(damage), anyFloat())).thenAnswer(call -> {
			var container = new DamageContainer(damage, call.<Float>getArgument(2));
			if (NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(entity, container)).isCanceled()) return false;
			NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(entity, container));
			return true;
		});
		when(entity.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		when(entity.isAlive()).thenReturn(true);
		when(entity.isAttackable()).thenReturn(true);
		when(entity.attackable()).thenReturn(true);
		when(entity.level()).thenReturn(level);
		when(entity.getUUID()).thenReturn(UUID.randomUUID());
		when(entity.position()).thenReturn(new Vec3(0, -1, distance + 0.5));
		when(entity.getBoundingBox()).thenReturn(new AABB(-0.4, -1, distance, 0.4, 1, distance + 1));
		when(entity.getPersistentData()).thenReturn(new CompoundTag());
		doReturn(EntityType.COW).when(entity).getType();
		when(entity.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(entity.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
		when(entity.getAttributeValue(CombatAttributes.PHYSICAL)).thenReturn(1D);
		when(entity.getAttributeValue(CombatAttributes.EROSION)).thenReturn(1D);
		return entity;
	}

	private void candidates(LivingEntity... ordered) {
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(), any())).thenAnswer(call -> {
			Predicate<LivingEntity> filter = call.getArgument(2);
			return List.of(ordered).stream().filter(filter).toList();
		});
	}

	@Test void oldWeaponStarRetainsItsChannelAndHealedAllies() {
		var type = LoveAndHateStar.TYPE.get();
		assertSame(type, BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse("lobecorp:love_and_hate_star")));
		var problems = new ProblemReporter.Collector();
		var data = TagValueOutput.createWithContext(problems, RegistryAccess.EMPTY);
		data.putInt("remaining", 17);
		data.putInt("channel", 3);
		data.putFloat("damage", 6.5F);
		data.store("healed", UUIDUtil.CODEC.listOf(), List.of(owner));
		var star = new LoveAndHateStar(type, level);
		star.readAdditionalSaveData(TagValueInput.create(problems, RegistryAccess.EMPTY, data.buildResult()));
		var saved = TagValueOutput.createWithContext(problems, RegistryAccess.EMPTY);
		star.addAdditionalSaveData(saved);
		var result = saved.buildResult();
		assertEquals(17, result.getIntOr("remaining", -1));
		assertEquals(3, result.getIntOr("channel", -1));
		assertEquals(6.5F, result.getFloatOr("damage", -1));
		assertEquals(List.of(owner), result.read("healed", UUIDUtil.CODEC.listOf()).orElseThrow());
	}

	@Test void weaponStarGrazesAlliesOnceAndStopsOnAnEnemy() {
		var ally = target(0.4);
		var enemy = target(1.9);
		when(ally.getBoundingBox()).thenReturn(new AABB(0.3, 0, 0.4, 1, 1, 1));
		when(relations.allied(owner, ally.getUUID())).thenReturn(true);
		candidates(enemy, ally);
		var miss = mock(BlockHitResult.class);
		when(miss.getType()).thenReturn(HitResult.Type.MISS);
		when(level.clip(any())).thenReturn(miss);
		var flight = new Skills.Flight(owner, Skills.LOVE, 8, Vec3.ZERO, forward);
		assertTrue(flight.advance(level, relations));
		assertTrue(flight.advance(level, relations));
		assertFalse(flight.advance(level, relations));
		verify(ally).heal(2F);
		verify(enemy).hurtServer(level, damage, 8);
	}

	@Test void normalFlightStopsAtFirstNonAlliedContactAndHonorsWalls() {
		var distant = target(7);
		var nearer = target(3);
		var ally = target(1);
		when(relations.allied(owner, ally.getUUID())).thenReturn(true);
		candidates(distant, nearer, ally);
		var wall = mock(BlockHitResult.class);
		when(wall.getType()).thenReturn(HitResult.Type.BLOCK);
		when(wall.getLocation()).thenReturn(new Vec3(0, 0, 5));
		when(level.clip(any())).thenReturn(wall);
		var flight = new Skills.Flight(owner, Skills.flight(10, Channel.PHYSICS), 6, Vec3.ZERO, forward);
		assertFalse(flight.advance(level, relations));
		verify(nearer).hurtServer(level, damage, 6);
		verify(distant, never()).hurtServer(any(), any(), anyFloat());
		verify(ally, never()).hurtServer(any(), any(), anyFloat());
	}

	@Test void magicPiercesAnAllyOnceWithTheOriginalAmount() {
		var crossing = target(2.8);
		when(actor.isAlliedTo(crossing)).thenReturn(true);
		when(relations.allied(owner, crossing.getUUID())).thenReturn(true);
		when(level.getGameTime()).thenReturn(120L);
		when(crossing.getId()).thenReturn(37);
		crossing.yBodyRot = 90;
		candidates(crossing);
		var flight = new Skills.Flight(owner, Skills.MAGIC, 13, Vec3.ZERO, forward);
		try (var packets = mockStatic(PacketDistributor.class)) {
			assertTrue(flight.advance(level, relations));
			assertTrue(flight.advance(level, relations));
			var sent = ArgumentCaptor.forClass(MagicBulletCutPayload.class);
			packets.verify(() -> PacketDistributor.sendToPlayersTrackingEntityAndSelf(eq(crossing), sent.capture()));
			packets.verifyNoMoreInteractions();
			var cut = sent.getValue();
			assertSame(Level.OVERWORLD, cut.dimension());
			assertEquals(37, cut.entityId());
			assertEquals(0, cut.origin().distanceTo(new Vec3(-0.5, 1, 0)), 1e-6);
			assertEquals(0, cut.axis().distanceTo(new Vec3(1, 0, 0)), 1e-6);
			assertEquals(180, cut.expiresAt());
		}
		verify(crossing).hurtServer(level, damage, 13);
		verify(actor, never()).getMainHandItem();
		verify(level, never()).clip(any());
		assertEquals(7, crossing.getPersistentData().getFloatOr("containment:rationality", -1));
	}

	@Test void soundOfAStarFiltersNeutralsAndEachPiercingSegmentRemembersItsOwnHits() {
		var neutral = target(1);
		var ally = target(2);
		var attacker = target(3);
		var hostile = target(4, mock(LivingEntity.class, withSettings().extraInterfaces(Enemy.class)));
		var enemy = target(9.8);
		when(actor.getLastHurtByMob()).thenReturn(attacker);
		when(relations.allied(owner, ally.getUUID())).thenReturn(true);
		when(relations.enemies(owner, ally.getUUID())).thenReturn(true);
		when(relations.enemies(owner, enemy.getUUID())).thenReturn(true);
		candidates(neutral, ally, attacker, hostile, enemy);
		var miss = mock(BlockHitResult.class);
		when(miss.getType()).thenReturn(HitResult.Type.MISS);
		when(level.clip(any())).thenReturn(miss);
		var plan = new AttackPattern.Plan(List.of(Channel.SPIRIT), 8, List.of(9F, 11F));
		var flight = new Skills.Flight(owner, Skills.STAR, plan, ItemStack.EMPTY, Vec3.ZERO, forward);
		try (var combat = mockStatic(CombatResources.class, RETURNS_MOCKS)) {
			assertTrue(flight.advance(level, relations));
			assertTrue(flight.advance(level, relations));
			for (var victim : List.of(attacker, hostile, enemy)) {
				for (float value : List.of(8F, 9F, 11F)) {
					combat.verify(() -> CombatResources.prepare(victim, actor, Map.of(Channel.SPIRIT, value)));
				}
			}
			combat.verifyNoMoreInteractions();
		}
	}

	@Test void magicUsesTheCasterAtImpactForBothHealthAndMind() {
		var enemy = target(2.8);
		candidates(enemy);
		var flight = new Skills.Flight(owner, Skills.MAGIC, 10, Vec3.ZERO, forward);
		var state = new CompoundTag();
		state.putString("panic_type", "lobecorp:atrophied");
		when(actor.getExistingDataOrNull(CombatAttachments.BREAK)).thenReturn(state);
		when(actor.getExistingDataOrNull(CombatAttachments.RESOURCES)).thenReturn(new CombatAttachments.Balances(-1, 20, 20, 20));
		when(actor.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(actor.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
		var taken = new AttributeInstance(CombatAttributes.DAMAGE_TAKEN, ignored -> {});
		taken.setBaseValue(1.5);
		when(enemy.getAttribute(CombatAttributes.DAMAGE_TAKEN)).thenReturn(taken);
		when(enemy.getAttributeValue(CombatAttributes.EROSION_DEFENSE)).thenReturn(3D);
		when(level.dimension()).thenReturn(Level.OVERWORLD);
		try (var packets = mockStatic(PacketDistributor.class)) {
			assertTrue(flight.advance(level, relations));
		}
		verify(enemy).hurtServer(level, damage, 9);
		assertEquals(11, enemy.getPersistentData().getFloatOr("containment:rationality", -1));
	}

	@Test void magicSweepsBlockShapesOnceAcrossStepsAndKeepsTheBlockLocalAxis() {
		var solid = new BlockPos(0, 0, 3);
		var slab = new BlockPos(0, 0, 1);
		when(level.dimension()).thenReturn(Level.NETHER);
		when(level.getGameTime()).thenReturn(90L);
		when(level.hasChunkAt(solid)).thenReturn(true);
		when(level.hasChunkAt(slab)).thenReturn(true);
		when(level.getBlockState(solid)).thenReturn(Blocks.STONE.defaultBlockState());
		when(level.getBlockState(slab)).thenReturn(Blocks.OAK_SLAB.defaultBlockState());
		var flight = new Skills.Flight(owner, Skills.MAGIC, 13, new Vec3(0.25, 0.75, 0.25), forward);
		try (var packets = mockStatic(PacketDistributor.class)) {
			assertTrue(flight.advance(level, relations));
			assertTrue(flight.advance(level, relations));
			var cut = new MagicBulletCutPayload(Level.NETHER, solid, 0, new Vec3(0.25, 0.75, 0.5), forward, 150);
			packets.verify(() -> PacketDistributor.sendToPlayersNear(level, null, 0.5, 0.5, 3.5, 96, cut));
			packets.verifyNoMoreInteractions();
		}
		verify(level, never()).clip(any());
	}

	@Test void magicBroadPhaseGrazeDoesNotCutOrDamageAnEntityOffAxis() {
		var graze = target(1);
		when(graze.getBoundingBox()).thenReturn(new AABB(0.1, -1, 1, 1, 1, 2));
		candidates(graze);
		var flight = new Skills.Flight(owner, Skills.MAGIC, 13, Vec3.ZERO, forward);
		try (var packets = mockStatic(PacketDistributor.class)) {
			assertTrue(flight.advance(level, relations));
			packets.verifyNoInteractions();
		}
		verify(graze, never()).hurtServer(any(), any(), anyFloat());
	}

	@Test void unloadedPathsAndMissingCastersStopWithoutQueryingEntities() {
		when(level.hasChunksAt(any(BlockPos.class), any(BlockPos.class))).thenReturn(false);
		var flight = new Skills.Flight(owner, Skills.MAGIC, 7, Vec3.ZERO, forward);
		assertFalse(flight.advance(level, relations));
		when(level.getEntity(owner)).thenReturn(null);
		assertFalse(flight.advance(level, relations));
		verify(level, never()).getEntitiesOfClass(eq(LivingEntity.class), any(), any());
	}
}
