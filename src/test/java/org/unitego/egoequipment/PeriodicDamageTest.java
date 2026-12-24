package org.unitego.egoequipment;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.unitego.seedoflight.api.combat.CombatAttachments;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.unitego.egoequipment.EquipmentEffects.CONTINUOUS;

class PeriodicDamageTest {
	private static final String ATTACHMENT = "lobecorp:continuous_damage";
	private static final String GAZE = "lobecorp:equipment/gaze";
	private static final String PLEASURE = "lobecorp:equipment/pleasure";
	private static final String ADORATION = "lobecorp:equipment/adoration";
	private final ServerLevel level = mock(ServerLevel.class);
	private final ServerPlayer owner = mock(ServerPlayer.class);
	private final LivingEntity target = mock(LivingEntity.class);
	private final UUID ownerId = UUID.randomUUID();
	private final UUID targetId = UUID.randomUUID();
	private final CombatRelations ledger = mock(CombatRelations.class);
	private final List<Hit> hits = new ArrayList<>();
	private MockedStatic<CombatRelations> relations;
	private Storage data = new Storage();
	private long time;

	private record Hit(DamageSource source, float amount) {}

	private static class Storage extends AttachmentHolder {
		CompoundTag save() {
			var output = TagValueOutput.createWithContext(new ProblemReporter.Collector(), RegistryAccess.EMPTY);
			serializeAttachments(output);
			return output.buildResult();
		}

		void load(CompoundTag saved) {
			deserializeAttachments(TagValueInput.create(new ProblemReporter.Collector(), RegistryAccess.EMPTY, saved));
		}

		CompoundTag effects() {
			return save().getCompoundOrEmpty(ATTACHMENT).getCompoundOrEmpty("effects");
		}
	}

	@BeforeEach void setup() {
		var server = mock(MinecraftServer.class);
		var players = mock(PlayerList.class);
		relations = mockStatic(CombatRelations.class);
		relations.when(() -> CombatRelations.get(server)).thenReturn(ledger);
		when(level.getServer()).thenReturn(server);
		when(server.getPlayerList()).thenReturn(players);
		when(players.getPlayer(ownerId)).thenReturn(owner);
		when(owner.getUUID()).thenReturn(ownerId);
		when(owner.level()).thenReturn(level);
		when(owner.isAlive()).thenReturn(true);
		when(owner.isCreative()).thenReturn(true);
		when(level.getEntity(targetId)).thenReturn(target);
		when(level.getGameTime()).thenAnswer(call -> time);
		var queue = new Storage();
		when(level.getData(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return queue.getData(type);
		});
		when(level.getExistingDataOrNull(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return queue.getExistingDataOrNull(type);
		});
		when(target.getUUID()).thenReturn(targetId);
		when(target.level()).thenReturn(level);
		when(target.isAlive()).thenReturn(true);
		when(target.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		when(target.getPersistentData()).thenReturn(new CompoundTag());
		doReturn(EntityType.COW).when(target).getType();
		when(target.getData(CONTINUOUS)).thenAnswer(call -> data.getData(CONTINUOUS));
		when(target.getExistingDataOrNull(CONTINUOUS)).thenAnswer(call -> data.getExistingDataOrNull(CONTINUOUS));
		when(target.removeData(CONTINUOUS)).thenAnswer(call -> data.removeData(CONTINUOUS));
		when(target.getAttributeValue(CombatAttributes.DAMAGE_TAKEN)).thenReturn(1D);
		when(target.getAttributeValue(CombatAttributes.PHYSICAL)).thenReturn(1D);
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D);
		when(target.getAttributeValue(CombatAttributes.EROSION)).thenReturn(1D);
		when(target.hurtServer(eq(level), any(DamageSource.class), anyFloat())).thenAnswer(call -> {
			hits.add(new Hit(call.getArgument(1), call.getArgument(2)));
			return false;
		});
		var access = mock(RegistryAccess.class);
		Registry<DamageType> types = mock();
		when(level.registryAccess()).thenReturn(access);
		when(access.lookupOrThrow(Registries.DAMAGE_TYPE)).thenReturn(types);
		for (var name : List.of("player_skill_physics", "continuous_damage_physics",
				"continuous_damage_spirit", "continuous_damage_erosion")) {
			var key = damageType(name);
			Holder.Reference<DamageType> holder = mock();
			when(holder.is(key)).thenReturn(true);
			when(holder.value()).thenReturn(new DamageType(name, 0));
			when(types.getOrThrow(key)).thenReturn(holder);
		}
	}

	@AfterEach void close() { relations.close(); }

	private static ResourceKey<DamageType> damageType(String name) {
		return ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath("lobecorp", name));
	}

	private LivingIncomingDamageEvent incoming(String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_weapon"));
		var weapon = assertInstanceOf(Weapons.Weapon.class, item);
		var stack = new ItemStack(Holder.direct(weapon, DataComponentMap.EMPTY));
		when(owner.getMainHandItem()).thenReturn(stack);
		var source = mock(DamageSource.class);
		when(source.is(DamageTypes.PLAYER_ATTACK)).thenReturn(true);
		when(source.getDirectEntity()).thenReturn(owner);
		when(source.getEntity()).thenReturn(owner);
		return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(target, new DamageContainer(source, 3)));
	}

	private void attack(String name) {
		var event = incoming(name);
		assertFalse(event.isCanceled());
		NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(target, event.getContainer()));
		NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(target, event.getContainer()));
	}

	private void ticks(int count) {
		for (int tick = 0; tick < count; tick++) NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(target));
	}

	private void levelTick(long now) {
		time = now;
		NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
	}

	private void checkHit(int index, String color, float amount, LivingEntity source) {
		var hit = hits.get(index);
		assertEquals(amount, hit.amount);
		assertTrue(hit.source.is(damageType("continuous_damage_" + color)));
		assertTrue(hit.source.is(DamageTypeTags.BYPASSES_COOLDOWN));
		assertTrue(hit.source.is(TagKey.create(Registries.DAMAGE_TYPE, Identifier.parse(ATTACHMENT))));
		assertSame(source, hit.source.getEntity());
		assertSame(source, hit.source.getDirectEntity());
	}

	@Test void threeWeaponsCoexistAndOnlyTheReappliedKeyRestartsWithItsNewOwner() {
		attack("gaze");
		attack("pleasure");
		attack("adoration");
		verify(target).addEffect(argThat(effect -> effect.getDuration() == 100));
		assertEquals(Set.of(GAZE, PLEASURE, ADORATION), data.effects().keySet());
		ticks(19);
		assertTrue(hits.isEmpty());
		var replacement = UUID.randomUUID();
		when(owner.getUUID()).thenReturn(replacement);
		when(level.getEntity(replacement)).thenReturn(owner);
		attack("gaze");
		var gaze = data.effects().getCompoundOrEmpty(GAZE);
		assertEquals(100, gaze.getLongOr("lifetime", -1));
		assertEquals(20, gaze.getCompoundOrEmpty("schedule").getIntOr("shared_remaining", -1));
		assertEquals(5, gaze.getCompoundOrEmpty("budget").getIntOr("remaining", -1));
		assertEquals(replacement, gaze.getCompoundOrEmpty("damage_source").read("source", UUIDUtil.CODEC).orElseThrow());
		ticks(1);
		assertEquals(2, hits.size());
		checkHit(0, "spirit", 1, null);
		checkHit(1, "erosion", 2, null);
		ticks(18);
		assertEquals(2, hits.size());
		ticks(1);
		checkHit(2, "physics", 2, owner);
		var saved = data.save();
		data = new Storage();
		data.load(saved);
		assertEquals(saved, data.save());
		ticks(61);
		assertEquals(14, hits.size());
		assertEquals(Set.of(GAZE), data.effects().keySet());
		ticks(19);
		assertEquals(15, hits.size());
		checkHit(14, "physics", 2, owner);
		assertFalse(data.hasData(CONTINUOUS));
	}

	@Test void restoredLifetimeAndAttemptBudgetCanExpireIndependently() {
		attack("gaze");
		attack("adoration");
		var saved = data.save();
		var effects = saved.getCompoundOrEmpty(ATTACHMENT).getCompoundOrEmpty("effects");
		effects.getCompoundOrEmpty(GAZE).putLong("lifetime", 19);
		effects.getCompoundOrEmpty(ADORATION).getCompoundOrEmpty("budget").putInt("remaining", 1);
		data = new Storage();
		data.load(saved);
		ticks(19);
		assertTrue(hits.isEmpty());
		assertEquals(Set.of(ADORATION), data.effects().keySet());
		ticks(1);
		assertEquals(1, hits.size());
		checkHit(0, "erosion", 2, null);
		assertFalse(data.hasData(CONTINUOUS));
	}

	@Test void legacyAttachmentPausesOnUnloadAndResolvesTheReturningSourceOnTheLastTick() throws Exception {
		var old = TagParser.parseCompoundFully("""
				{'lobecorp:continuous_damage':{effects:{
				  'lobecorp:equipment/pleasure':{
				    type:'lobecorp:periodic',damage:2f,lifetime:23L,
				    damage_source:{damage_type:'lobecorp:continuous_damage',channels:['SPIRIT'],bypass_cooldown:1b},
				    budget:{remaining:2,consumption:'ATTEMPT'},
				    schedule:{interval:20,mode:'SHARED',rules:[],shared_remaining:3,independent_remaining:{}}
				  },
				  'example:other':{type:'lobecorp:action_triggered',custom:9},
				  'lobecorp:equipment/gaze':{type:'lobecorp:periodic',damage:2f}
				}}}
				""");
		var entries = old.getCompoundOrEmpty(ATTACHMENT).getCompoundOrEmpty("effects");
		entries.getCompoundOrEmpty(PLEASURE).getCompoundOrEmpty("damage_source").store("source", UUIDUtil.CODEC, ownerId);
		data.load(old);
		assertEquals(old, data.save());
		ticks(2);
		var before = data.save();
		NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(target, level));
		levelTick(90000);
		assertEquals(before, data.save());
		data = new Storage();
		data.load(before);
		assertTrue(hits.isEmpty());
		ticks(1);
		checkHit(0, "spirit", 1, null);
		var remaining = data.effects().getCompoundOrEmpty(PLEASURE);
		assertEquals(20, remaining.getLongOr("lifetime", -1));
		assertEquals(1, remaining.getCompoundOrEmpty("budget").getIntOr("remaining", -1));
		assertEquals(20, remaining.getCompoundOrEmpty("schedule").getIntOr("shared_remaining", -1));
		assertEquals(ownerId, remaining.getCompoundOrEmpty("damage_source").read("source", UUIDUtil.CODEC).orElseThrow());
		var returned = mock(ServerPlayer.class);
		when(returned.getUUID()).thenReturn(ownerId);
		when(returned.level()).thenReturn(level);
		when(returned.isAlive()).thenReturn(true);
		var state = new CompoundTag();
		state.putString("panic_type", "lobecorp:atrophied");
		when(returned.getExistingDataOrNull(CombatAttachments.BREAK)).thenReturn(state);
		when(returned.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(returned.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
		when(returned.getExistingDataOrNull(CombatAttachments.RESOURCES))
				.thenReturn(new CombatAttachments.Balances(-1, 20, 20, 20));
		when(level.getEntity(ownerId)).thenReturn(returned);
		ticks(19);
		assertEquals(1, hits.size());
		ticks(1);
		checkHit(1, "spirit", 0.8F, returned);
		entries.remove(PLEASURE);
		assertEquals(entries, data.effects());
	}

	@Test void canceledOrFullyAbsorbedGazeDoesNotStartEitherDamageSequence() {
		var canceled = incoming("gaze");
		canceled.setCanceled(true);
		levelTick(1);
		assertFalse(data.hasData(CONTINUOUS));
		var absorbed = incoming("gaze");
		absorbed.setAmount(0);
		NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(target, absorbed.getContainer()));
		levelTick(2);
		var shield = new CompoundTag();
		shield.putFloat("amount", 3);
		shield.putFloat("maximum", 3);
		var pools = new CompoundTag();
		pools.put("physics", shield);
		var effect = CombatShields.effect(Channel.PHYSICS);
		when(target.hasEffect(effect)).thenReturn(true);
		when(target.getExistingDataOrNull(CombatAttachments.SHIELDS)).thenReturn(pools);
		when(target.getData(CombatAttachments.SHIELDS)).thenReturn(pools);
		var blocked = incoming("gaze");
		assertEquals(0, blocked.getAmount());
		verify(target, never()).removeEffect(effect);
		NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(target, blocked.getContainer()));
		verify(target).removeEffect(effect);
		NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(target, blocked.getContainer()));
		levelTick(3);
		assertFalse(data.hasData(CONTINUOUS));
		assertTrue(hits.isEmpty());
	}

	@Test void alliedTargetRejectsTheFirstStrikeBeforeChannelResolution() {
		when(ledger.allied(ownerId, targetId)).thenReturn(true);
		assertTrue(incoming("gaze").isCanceled());
		verify(target, never()).getAttributeValue(CombatAttributes.PHYSICAL);
		assertFalse(data.hasData(CONTINUOUS));
	}

	@Test void gazeKeepsEightStackBoundFollowUpsSeparateFromTheTargetClock() {
		attack("gaze");
		for (int tick = 1; tick <= 8; tick++) {
			levelTick(tick);
			assertEquals(tick, hits.size());
			assertEquals(3, hits.getLast().amount);
			assertTrue(hits.getLast().source.is(damageType("player_skill_physics")));
		}
		levelTick(500);
		assertEquals(8, hits.size());
		attack("gaze");
		when(owner.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		levelTick(501);
		ticks(19);
		assertEquals(8, hits.size());
		ticks(1);
		checkHit(8, "physics", 2, null);
	}

	@Test void attemptedTicksConsumeBudgetEvenWhenAlliedAndSpiritDamageUsesTheCurrentDefense() {
		attack("pleasure");
		when(level.getEntity(ownerId)).thenReturn(owner);
		when(ledger.allied(ownerId, targetId)).thenReturn(true);
		ticks(20);
		assertTrue(hits.isEmpty());
		assertEquals(4, data.effects().getCompoundOrEmpty(PLEASURE).getCompoundOrEmpty("budget").getIntOr("remaining", -1));
		when(ledger.allied(ownerId, targetId)).thenReturn(false);
		when(target.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(target.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
		when(target.getAttributeValue(CombatAttributes.SPIRIT_DEFENSE)).thenReturn(0.5D);
		ticks(20);
		assertEquals(18.5F, target.getPersistentData().getFloatOr("containment:rationality", -1));
		assertTrue(hits.isEmpty());
	}

	@Test void replacementDuringFinalDamageSurvivesOldCleanupAndCancelledDeath() {
		attack("gaze");
		ticks(99);
		assertEquals(4, hits.size());
		doAnswer(call -> {
			attack("gaze");
			return true;
		}).when(target).hurtServer(eq(level), any(DamageSource.class), anyFloat());
		ticks(1);
		var fresh = data.effects().getCompoundOrEmpty(GAZE);
		assertEquals(100, fresh.getLongOr("lifetime", -1));
		assertEquals(5, fresh.getCompoundOrEmpty("budget").getIntOr("remaining", -1));
		var source = hits.getFirst().source;
		var cancelled = new LivingDeathEvent(target, source);
		cancelled.setCanceled(true);
		NeoForge.EVENT_BUS.post(cancelled);
		assertTrue(data.hasData(CONTINUOUS));
		NeoForge.EVENT_BUS.post(new LivingDeathEvent(target, source));
		assertFalse(data.hasData(CONTINUOUS));
	}

	@Test void lethalFirstEffectClearsTheAttachmentAndStopsTheOtherDueEffect() {
		attack("gaze");
		attack("adoration");
		doAnswer(call -> {
			when(target.isAlive()).thenReturn(false);
			return true;
		}).when(target).hurtServer(eq(level), any(DamageSource.class), anyFloat());
		ticks(20);
		verify(target, times(1)).hurtServer(eq(level), any(DamageSource.class), eq(2F));
		assertFalse(data.hasData(CONTINUOUS));
	}
}
