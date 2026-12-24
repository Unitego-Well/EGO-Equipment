package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import java.util.Optional;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.unitego.seedoflight.api.combat.CombatAttachments;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.combat.EntitySkillCooldownClock;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.control.Stun;
import org.unitego.seedoflight.api.transform.LcTransform;
import org.unitego.seedoflight.api.virtual.VirtualSpace;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.unitego.egoequipment.WeaponSkillEvent.Phase.*;

class MeleeControlTest {
	private final ServerLevel level = mock(ServerLevel.class);
	private final ServerPlayer player = mock(ServerPlayer.class);
	private final Inventory inventory = mock(Inventory.class);
	private final ItemCooldowns cooldowns = mock(ItemCooldowns.class);
	private final AttachmentHolder data = new AttachmentHolder() {};
	private final RandomSource random = mock(RandomSource.class);
	private final WeaponClips clips = new WeaponClips();
	private final AttributeInstance speed = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
	private long now = 100;
	private ItemStack stack = ItemStack.EMPTY;

	@BeforeAll static void bindTestComponents() {
		Items.SHIELD.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.BLOCKS_ATTACKS,
				new BlocksAttacks(0.25F, 1, List.of(new BlocksAttacks.DamageReduction(90, Optional.empty(), 0, 1)),
						new BlocksAttacks.ItemDamageFunction(3, 1, 1), Optional.empty(), Optional.empty(), Optional.empty())).build());
	}

	@AfterAll static void releaseTestComponents() {
		Items.SHIELD.builtInRegistryHolder().bindComponents(null);
	}

	@BeforeEach void setup() {
		bind(Combo.STATE);
		bind(Combo.VISUAL);
		bind(CombatAttachments.SKILL_COOLDOWNS);
		var server = mock(MinecraftServer.class);
		var managers = mock(ReloadableServerResources.class);
		when(level.getServer()).thenReturn(server);
		when(server.getServerResources()).thenReturn(new MinecraftServer.ReloadableResources(null, managers));
		when(managers.getListener(WeaponClips.KEY)).thenReturn(clips);
		when(level.getGameTime()).thenAnswer(call -> now);
		var attachments = new AttachmentHolder() {};
		when(level.getData(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return attachments.getData(type);
		});
		when(level.getExistingDataOrNull(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return attachments.getExistingDataOrNull(type);
		});
		when(player.level()).thenReturn(level);
		when(player.getRandom()).thenReturn(random);
		when(player.getInventory()).thenReturn(inventory);
		when(player.getCooldowns()).thenReturn(cooldowns);
		when(player.getMainHandItem()).thenAnswer(call -> stack);
		when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenAnswer(call -> stack);
		when(player.getMainArm()).thenReturn(HumanoidArm.RIGHT);
		when(player.getCurrentSwingDuration()).thenReturn(6);
		when(player.isAlive()).thenReturn(true);
		when(player.isCreative()).thenReturn(true);
		when(player.getLastClientMoveIntent()).thenReturn(Vec3.ZERO);
		when(player.getLastClientInput()).thenReturn(Input.EMPTY);
		when(player.getAttribute(Attributes.MOVEMENT_SPEED)).thenReturn(speed);
		when(player.getEyePosition()).thenReturn(Vec3.ZERO);
		when(player.getBoundingBox()).thenReturn(new AABB(0, 0, 0, 1, 2, 1));
		when(player.position()).thenReturn(Vec3.ZERO);
		when(player.getDeltaMovement()).thenReturn(Vec3.ZERO);
		when(player.getScale()).thenReturn(1F);
		speed.setBaseValue(0.2);
		speed.addTransientModifier(new AttributeModifier(Identifier.parse("test:bonus"), 0.1, AttributeModifier.Operation.ADD_VALUE));
	}

	private <T> void bind(Supplier<AttachmentType<T>> type) {
		when(player.getExistingDataOrNull(type)).thenAnswer(call -> data.getExistingDataOrNull(type));
		when(player.setData(eq(type), any())).thenAnswer(call -> data.setData(type, call.getArgument(1)));
		when(player.removeData(type)).thenAnswer(call -> data.removeData(type));
	}

	private Weapons.Weapon equip(String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_weapon"));
		var weapon = assertInstanceOf(Weapons.Weapon.class, item);
		stack = new ItemStack(Holder.direct(weapon, DataComponentMap.EMPTY));
		when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenReturn(weapon.speed);
		return weapon;
	}

	private void tick(long time) {
		now = time;
		NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
	}

	private void edge(long time, boolean press) {
		now = time;
		new Combo.Edge(0, press).accept(player);
	}

	private void click(long time) {
		edge(time, true);
		edge(time, false);
	}

	private void halfSpeed() {
		assertEquals(0.15, speed.getValue(), 1e-9);
		assertTrue(speed.hasModifier(Identifier.parse("lobecorp:melee_movement")));
	}

	private void cleared() {
		assertEquals(0.3, speed.getValue(), 1e-9);
		assertFalse(data.hasData(Combo.VISUAL));
		assertFalse(data.hasData(Combo.STATE));
	}

	private WeaponMotion visual() {
		var visual = data.getExistingDataOrNull(Combo.VISUAL);
		assertNotNull(visual);
		return visual;
	}

	private DamageSource playerAttack() {
		var source = mock(DamageSource.class);
		when(source.getEntity()).thenReturn(player);
		when(source.getDirectEntity()).thenReturn(player);
		when(source.is(DamageTypes.PLAYER_ATTACK)).thenReturn(true);
		return source;
	}

	private float melee(LivingEntity target, DamageSource source, float amount) {
		var event = NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(target, new DamageContainer(source, amount)));
		assertFalse(event.isCanceled());
		return event.getAmount();
	}

	@Test void nativeWeaponAndOrdinaryAttackEachApplyTheIncomingMultiplierOnce() {
		var target = mock(LivingEntity.class);
		when(target.isAlive()).thenReturn(true);
		var taken = new AttributeInstance(CombatAttributes.DAMAGE_TAKEN, ignored -> {});
		taken.setBaseValue(0.5);
		when(target.getAttribute(CombatAttributes.DAMAGE_TAKEN)).thenReturn(taken);
		when(target.getAttributeValue(CombatAttributes.DAMAGE_TAKEN)).thenAnswer(call -> taken.getValue());
		var source = playerAttack();
		assertEquals(4, melee(target, source, 8));
		when(target.getAttributeValue(CombatAttributes.PHYSICAL)).thenReturn(2D);
		when(target.getAttributeValue(CombatAttributes.PHYSICAL_DEFENSE)).thenReturn(1D);
		equip("detonating_baton");
		try (var relations = mockStatic(CombatRelations.class)) {
			var server = level.getServer();
			relations.when(() -> CombatRelations.get(server)).thenReturn(mock(CombatRelations.class));
			assertEquals(7, melee(target, source, 8));
		}
		when(target.hurtServer(level, source, 7)).thenAnswer(call -> {
			assertEquals(7, melee(target, source, 7));
			return true;
		});
		assertTrue(CombatShields.hurtResolved(level, target, source, 7));
	}

	@Test void delayedMeleeUsesTheRawPlanAndTheMultiplierAtEachHit() {
		equip("engulfing_dream");
		var server = mock(MinecraftServer.class);
		var players = mock(PlayerList.class);
		var owner = UUID.randomUUID();
		var victim = UUID.randomUUID();
		var target = mock(LivingEntity.class);
		var balances = new CompoundTag();
		var taken = new AttributeInstance(CombatAttributes.DAMAGE_TAKEN, ignored -> {});
		taken.setBaseValue(0.5);
		when(level.getServer()).thenReturn(server);
		when(server.getPlayerList()).thenReturn(players);
		when(player.getUUID()).thenReturn(owner);
		when(players.getPlayer(owner)).thenReturn(player);
		when(level.getEntity(victim)).thenReturn(target);
		when(target.getUUID()).thenReturn(victim);
		when(target.isAlive()).thenReturn(true);
		doReturn(EntityType.COW).when(target).getType();
		when(target.level()).thenReturn(level);
		var access = mock(RegistryAccess.class);
		Registry<DamageType> types = mock();
		Holder.Reference<DamageType> repeated = mock();
		when(repeated.value()).thenReturn(new DamageType("player_skill_physics", 0));
		when(level.registryAccess()).thenReturn(access);
		when(access.lookupOrThrow(Registries.DAMAGE_TYPE)).thenReturn(types);
		when(types.getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse("lobecorp:player_skill_physics")))).thenReturn(repeated);
		when(target.getPersistentData()).thenReturn(balances);
		when(target.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		when(target.getAttribute(CombatAttributes.DAMAGE_TAKEN)).thenReturn(taken);
		when(target.getAttributeValue(CombatAttributes.DAMAGE_TAKEN)).thenAnswer(call -> taken.getValue());
		when(target.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(target.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
		when(target.getAttributeValue(CombatAttributes.SPIRIT)).thenReturn(1D);
		try (var relations = mockStatic(CombatRelations.class)) {
			var ledger = mock(CombatRelations.class);
			relations.when(() -> CombatRelations.get(server)).thenReturn(ledger);
			var event = NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(target, new DamageContainer(playerAttack(), 4)));
			assertFalse(event.isCanceled());
			assertEquals(0, event.getAmount());
			NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(target, event.getContainer()));
			NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(target, event.getContainer()));
			assertEquals(18, balances.getFloatOr("containment:rationality", -1));
			taken.setBaseValue(1.5);
			now++;
			NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
			assertEquals(12, balances.getFloatOr("containment:rationality", -1));
			taken.setBaseValue(1);
			now++;
			NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
			assertEquals(8, balances.getFloatOr("containment:rationality", -1));
		}
	}

	@Test void goldRushRollsOnceOnAcceptedAttackEvenWithoutDamage() {
		equip("gold_rush");
		var target = mock(LivingEntity.class);
		when(random.nextFloat()).thenReturn(0.1F, 0.099F);
		var canceled = new AttackEntityEvent(player, target);
		canceled.setCanceled(true);
		NeoForge.EVENT_BUS.post(canceled);
		new Combo.Miss(0).accept(player);
		verify(random, never()).nextFloat();
		assertFalse(NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, target)).isCanceled());
		verify(player, never()).addEffect(any(MobEffectInstance.class));
		assertFalse(NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, target)).isCanceled());
		verify(random, times(2)).nextFloat();
		verify(player).addEffect(argThat(effect -> effect.getDuration() == 240
				&& effect.getEffect().is(Identifier.parse("lobecorp:ego_gold_rush_power"))));
		verify(player).addEffect(argThat(effect -> effect.getDuration() == 2400
				&& effect.getEffect().is(Identifier.parse("lobecorp:ego_gold_rush_cost"))));
	}

	@Test void nativeHitsAndMissesUseOnlyTheOriginalMeleeDefinitions() {
		var crossbows = Set.of("screaming_wedge_weapon", "faint_aroma_weapon", "hypocrisy_weapon");
		int melee = 0;
		for (var item : BuiltInRegistries.ITEM) {
			if (!(item instanceof Weapons.EgoWeapon)) continue;
			var name = BuiltInRegistries.ITEM.getKey(item).getPath();
			assertEquals(crossbows.contains(name), item instanceof EgoCrossbowItem, name);
			var skill = item instanceof Weapons.Weapon weapon ? weapon.skill : null;
			stack = new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
			// 只检查原版近战的消费，射击阶段由 ShootingTest 覆盖。
			when(player.isUsingItem()).thenReturn(skill != null);
			var attack = NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, player));
			assertEquals(skill != null, attack.isCanceled(), name);
			when(player.isUsingItem()).thenReturn(false);
			if (skill == null && !crossbows.contains(name)) {
				melee++;
				halfSpeed();
				tick(now + 5);
				new Combo.Miss(0).accept(player);
				tick(now + 5);
				halfSpeed();
				tick(now + 1);
			} else new Combo.Miss(0).accept(player);
			cleared();
		}
		assertEquals(42, melee);
	}

	@Test void swingValidatesSlotSourceQualificationAndCombatState() {
		equip("justitia");
		new Combo.Miss(1).accept(player);
		cleared();
		new Combo.Miss(0).accept(player);
		halfSpeed();
		equip("justitia");
		tick(101);
		cleared();
		new Combo.Miss(0).accept(player);
		when(player.isCreative()).thenReturn(false);
		tick(102);
		assertTrue(NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, player)).isCanceled());
		new Combo.Miss(0).accept(player);
		cleared();
		equip("penitence");
		when(player.getCurrentSwingDuration()).thenReturn(0);
		new Combo.Miss(0).accept(player);
		halfSpeed();
		tick(103);
		cleared();
		when(player.isSpectator()).thenReturn(true);
		new Combo.Miss(0).accept(player);
		cleared();
	}

	@Test void chargedReleaseKeepsItsOriginalRateAndFreesMovementBeforeTheContinuationExpires() {
		var weapon = equip("mimicry");
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenReturn(weapon.speed * 2);
			edge(100, true);
			halfSpeed();
			assertTrue(visual().charging());
			assertEquals(2, visual().speed());
			when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenReturn(weapon.speed);
			edge(105, false);
			assertEquals(Combo.Motion.HEAVY, visual().action().orElseThrow());
			assertEquals(2, visual().speed());
			tick(106);
			halfSpeed();
			tick(107);
			assertFalse(data.hasData(Combo.VISUAL));
			assertEquals(0.3, speed.getValue(), 1e-9);
			edge(113, true);
			assertEquals(Combo.Motion.SECOND, visual().action().orElseThrow());
			assertEquals(1, visual().speed());
			halfSpeed();
			edge(119, true);
			edge(119, false);
			tick(123);
			assertEquals(Combo.Motion.THIRD, visual().action().orElseThrow());
			assertEquals(123, visual().started());
			tick(133);
			cleared();
		}
	}

	@Test void earlyReleaseBufferAndMovingRecoveryExpireAtTheirExclusiveDeadlines() {
		equip("mimicry");
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			edge(100, true);
			edge(109, false);
			assertEquals(Combo.Motion.LIGHT, visual().action().orElseThrow());
			edge(114, true);
			edge(114, false);
			when(player.getLastClientMoveIntent()).thenReturn(new Vec3(1, 0, 0));
			tick(119);
			assertFalse(data.hasData(Combo.VISUAL));
			tick(124);
			cleared();
			edge(124, true);
			assertTrue(visual().charging());
			tick(324);
			edge(324, false);
			cleared();
		}
	}

	@Test void guardAndStaffTakeBothInputsBeforeChestOrStoneInteraction() {
		var game = mock(Minecraft.class);
		game.level = mock(ClientLevel.class);
		var local = mock(LocalPlayer.class);
		var mapping = mock(KeyMapping.class);
		when(local.getMainHandItem()).thenAnswer(call -> stack);
		when(local.getInventory()).thenReturn(inventory);
		game.hitResult = new BlockHitResult(Vec3.ZERO, Direction.UP, BlockPos.ZERO, false);
		try (var client = mockStatic(Minecraft.class); var packets = mockStatic(ClientPacketDistributor.class)) {
			client.when(Minecraft::getInstance).thenReturn(game);
			for (var name : List.of("mimicry", "in_the_name_of_love_and_hate")) {
				for (var block : List.of(Blocks.CHEST, Blocks.STONE)) {
					equip(name);
					game.player = local;
					game.gameMode = mock(MultiPlayerGameMode.class);
					when(game.level.getBlockState(BlockPos.ZERO)).thenReturn(block.defaultBlockState());
					try {
						var attack = new InputEvent.InteractionKeyMappingTriggered(0, mapping, InteractionHand.MAIN_HAND);
						EquipmentRenderers.attack(attack);
						assertTrue(attack.isCanceled());
						assertFalse(attack.shouldSwingHand());
						verify(game.gameMode).stopDestroyBlock();
						packets.verify(() -> ClientPacketDistributor.sendToServer(new Combo.Edge(0, true)));
						packets.clearInvocations();
						var use = new InputEvent.InteractionKeyMappingTriggered(1, mapping, InteractionHand.MAIN_HAND);
						EquipmentRenderers.attack(use);
						assertTrue(use.isCanceled());
						assertFalse(use.shouldSwingHand());
						verify(game.gameMode).useItem(local, InteractionHand.MAIN_HAND);
						verifyNoMoreInteractions(game.gameMode);
					} finally {
						game.player = null;
						EquipmentRenderers.release(new ClientTickEvent.Post());
					}
				}
			}
		}
	}

	@Test void comboWeaponsConsumeBlockAttacksButAllowAbortingMining() {
		for (var name : List.of("mimicry", "in_the_name_of_love_and_hate", "life_for_a_daredevil")) {
			equip(name);
			assertTrue(Combo.handlesUse(stack));
			assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.LeftClickBlock(player, BlockPos.ZERO,
					Direction.UP, PlayerInteractEvent.LeftClickBlock.Action.START)).isCanceled());
			assertFalse(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.LeftClickBlock(player, BlockPos.ZERO,
					Direction.UP, PlayerInteractEvent.LeftClickBlock.Action.ABORT)).isCanceled());
		}
		equip("penitence");
		assertFalse(Combo.handlesUse(stack));
		assertFalse(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.LeftClickBlock(player, BlockPos.ZERO,
				Direction.UP, PlayerInteractEvent.LeftClickBlock.Action.START)).isCanceled());
	}

	@Test void everyGuardTickHalvesFrontalDamageAndAllowsCounterWithoutRefundingDefense() {
		var weapon = equip("mimicry");
		var group = Identifier.parse("lobecorp:item/mimicry_weapon/skill/lobecorp/equipment/mimicry_weapon/guard");
		var source = mock(DamageSource.class);
		when(source.getSourcePosition()).thenReturn(new Vec3(0, 1, 2));
		when(player.getAttributeValue(CombatAttributes.DAMAGE_TAKEN)).thenReturn(1D);
		when(player.isUsingItem()).thenReturn(true);
		when(player.getUseItem()).thenReturn(stack);
		try (var geo = mockStatic(GeoItem.class)) {
			for (int age : List.of(0, 9, 10, 19, 20)) {
				EntitySkillCooldownClock.set(player, group, 0);
				assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
				now += age;
				assertEquals(age < 20 ? 4F : 8F, melee(player, source, 8));
				assertEquals(60, EntitySkillCooldownClock.remaining(player, group));
				edge(now, true);
				if (age < 20) assertEquals(Combo.Motion.COUNTER, visual().action().orElseThrow());
				else {
					tick(now);
					cleared();
				}
				NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(player, level));
			}
			verify(cooldowns, never()).removeCooldown(any());
		}
	}

	@Test void piercingArrowsShieldBypassAndRearHitsCannotArmTheCounter() {
		var weapon = equip("mimicry");
		var source = mock(DamageSource.class);
		var arrow = mock(AbstractArrow.class);
		when(arrow.getPierceLevel()).thenReturn((byte) 1);
		when(source.getDirectEntity()).thenReturn(arrow);
		when(source.getSourcePosition()).thenReturn(new Vec3(0, 0, 2));
		when(player.getAttributeValue(CombatAttributes.DAMAGE_TAKEN)).thenReturn(1D);
		when(player.isUsingItem()).thenReturn(true);
		when(player.getUseItem()).thenReturn(stack);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertEquals(8F, melee(player, source, 8));
			when(arrow.getPierceLevel()).thenReturn((byte) 0);
			when(source.is(DamageTypeTags.BYPASSES_SHIELD)).thenReturn(true);
			assertEquals(8F, melee(player, source, 8));
			when(source.is(DamageTypeTags.BYPASSES_SHIELD)).thenReturn(false);
			when(source.getSourcePosition()).thenReturn(new Vec3(0, 0, -1));
			assertEquals(8F, melee(player, source, 8));
			edge(111, true);
			assertEquals(Combo.Motion.PUSH, visual().action().orElseThrow());
		}
	}

	@Test void guardReleaseAndPushUseTheSameModifierWithoutStoppingTheNewMotion() {
		var weapon = equip("mimicry");
		var group = ComboSkills.cooldownKey(stack, ComboSkills.MIMICRY.secondary);
		when(player.isUsingItem()).thenReturn(true);
		when(player.getUseItem()).thenAnswer(call -> stack);
		doAnswer(call -> {
			weapon.onStopUsing(stack, player, 12);
			return null;
		}).when(player).stopUsingItem();
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			edge(100, true);
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertTrue(visual().action().isEmpty());
			assertEquals(60, EntitySkillCooldownClock.remaining(player, group));
			verify(cooldowns, never()).addCooldown(eq(stack), anyInt());
			halfSpeed();
			player.stopUsingItem();
			cleared();
			equip("mimicry");
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			EntitySkillCooldownClock.set(player, group, 0);
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			edge(108, true);
			assertEquals(Combo.Motion.PUSH, visual().action().orElseThrow());
			halfSpeed();
			tick(115);
			cleared();
		}
	}

	@Test void staffReadsTheTurnAndChangedAttackAttributeOnTheFiringTick() {
		equip("in_the_name_of_love_and_hate");
		when(level.getServer().isSameThread()).thenReturn(true);
		var attack = new AttributeInstance(Attributes.ATTACK_DAMAGE, ignored -> {});
		attack.setBaseValue(7);
		when(player.getAttribute(Attributes.ATTACK_DAMAGE)).thenReturn(attack);
		var fired = new ArrayList<Float>();
		Consumer<EquipmentDamageEvent> observe = event -> {
			if (event.wearer() == player) fired.add(event.amount());
		};
		try (var geo = mockStatic(GeoItem.class); var relations = mockStatic(CombatRelations.class)) {
			edge(100, true);
			tick(107);
			var space = VirtualSpace.of(level);
			assertEquals(0, space.size());
			when(player.getYRot()).thenReturn(90F);
			attack.setBaseValue(11);
			NeoForge.EVENT_BUS.addListener(observe);
			try {
				tick(108);
			} finally {
				NeoForge.EVENT_BUS.unregister(observe);
			}
			assertEquals(List.of(11F), fired);
			assertEquals(1, space.size());
			assertEquals(0, space.find(1).world().position().distanceTo(new Vec3(0.5, 1, 0)), 1e-6);
		}
	}

	@Test void staffCanChainAtRecoveryButTheReturnKeepsItsFullSoftRecovery() {
		equip("in_the_name_of_love_and_hate");
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class); var skills = mockStatic(Skills.class)) {
			edge(100, true);
			tick(107);
			skills.verifyNoInteractions();
			tick(108);
			skills.verify(() -> Skills.stars(player, stack, false));
			edge(110, true);
			tick(113);
			assertEquals(Combo.Motion.STAFF, visual().action().orElseThrow());
			tick(114);
			assertEquals(Combo.Motion.RETURN, visual().action().orElseThrow());
			assertEquals(114, visual().started());
			when(player.getLastClientMoveIntent()).thenReturn(new Vec3(1, 0, 0));
			tick(126);
			skills.verify(() -> Skills.stars(player, stack, false), times(2));
			tick(134);
			halfSpeed();
			tick(135);
			cleared();
			when(player.getLastClientMoveIntent()).thenReturn(Vec3.ZERO);
			edge(140, true);
			tick(157);
			halfSpeed();
			tick(158);
			assertEquals(0.3, speed.getValue(), 1e-9);
			edge(167, true);
			assertEquals(Combo.Motion.RETURN, visual().action().orElseThrow());
		}
	}

	@Test void staffRecoveryBlendsTheLastPoseAndGripUntilTheRoundedDeadline() {
		var weapon = equip("in_the_name_of_love_and_hate");
		when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenReturn(weapon.speed * 1.5);
		try (var geo = mockStatic(GeoItem.class); var skills = mockStatic(Skills.class)) {
			edge(100, true);
			var track = visual();
			now = 110;
			var last = track.frame(player, 0);
			assertEquals(track.sample(10 * track.speed()), last);
			now = 111;
			var middle = track.frame(player, 0.5F);
			var halfRotation = last.pose().rotationAngles("right_arm").scale(0.5);
			assertEquals(0, halfRotation.distanceTo(middle.pose().rotationAngles("right_arm")), 1e-8);
			assertEquals(LcTransform.identity().interpolate(last.grip(), 0.5), middle.grip());
			now = 113;
			assertNull(track.frame(player, 0));
			tick(113);
			assertFalse(data.hasData(Combo.VISUAL));
			tick(123);
			cleared();
			verify(player, times(1)).removeData(Combo.VISUAL);
		}
	}

	@Test void serverReloadOnlyMovesTheNextStrikesHitbox() {
		equip("mimicry");
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			edge(100, true);
			edge(101, false);
			var before = visual().sweep(6, LcTransform.identity()).bounds();
			WeaponMotionTest.reload(clips, WeaponMotionTest.override("light_attack_1"));
			tick(107);
			verify(level).getEntitiesOfClass(LivingEntity.class, before);
			tick(111);
			tick(118);
			cleared();
			edge(119, true);
			edge(120, false);
			var after = visual().sweep(6, LcTransform.identity(), clips.current()).bounds();
			assertFalse(before.intersects(after));
			tick(126);
			verify(level).getEntitiesOfClass(LivingEntity.class, after);
		}
	}

	@Test void daredevilPinsRootTravelAndBothWindowsUntilTheNextStage() {
		equip("life_for_a_daredevil");
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			click(100);
			tick(107);
			click(107);
			WeaponMotionTest.reload(clips, WeaponMotionTest.bladeOverride("attack2"));
			tick(118);
			click(118);
			var third = visual();
			var snapshot = clips.current();
			var root = LcTransform.identity();
			var opening = third.sweep(6, root, snapshot).bounds();
			assertFalse(opening.intersects(third.sweep(6, root).bounds()));
			tick(127);
			verify(level).getEntitiesOfClass(LivingEntity.class, opening);
			tick(130);
			WeaponMotionTest.reload(clips, WeaponMotionTest.bladeOverride("attack3"));
			tick(136);
			var second = third.sweep(16, root, snapshot).bounds();
			assertFalse(second.intersects(third.sweep(16, root, clips.current()).bounds()));
			var start = snapshot.daredevil().sample("attack2", HumanoidArm.RIGHT, 0.75).pose().get("root").position();
			var end = snapshot.daredevil().sample("attack2", HumanoidArm.RIGHT, 0.8).pose().get("root").position();
			var delta = end.subtract(start);
			assertTrue(delta.horizontalDistanceSqr() > 0);
			clearInvocations(player, level);
			tick(137);
			verify(player).setDeltaMovement(delta.x, 0, delta.z);
			verify(level).getEntitiesOfClass(LivingEntity.class, second);
			tick(139);
			click(139);
			var fourth = visual();
			assertEquals(Combo.Motion.BLADE_FOURTH, fourth.action().orElseThrow());
			var next = fourth.sweep(9, root, clips.current()).bounds();
			assertFalse(next.intersects(fourth.sweep(9, root, snapshot).bounds()));
			clearInvocations(level);
			tick(151);
			verify(level).getEntitiesOfClass(LivingEntity.class, next);
		}
	}

	@Test void sharedGroupSurvivesReplacementAndBlocksThePrimaryUntilItExpires() {
		var weapon = equip("mimicry");
		var group = Identifier.parse("example:shared");
		var skills = ComboSkills.MIMICRY.defaults.copyTag();
		var entries = skills.getListOrEmpty("innate");
		entries.getCompoundOrEmpty(0).putString("cooldown_group", group.toString());
		entries.getCompoundOrEmpty(1).putString("cooldown_group", group.toString());
		stack.set(EquipmentComponents.SKILLS.get(), CustomData.of(skills));
		when(player.isUsingItem()).thenReturn(true);
		when(player.getUseItem()).thenAnswer(call -> stack);
		try (var geo = mockStatic(GeoItem.class)) {
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			edge(101, true);
			assertTrue(visual().action().isEmpty());
			assertEquals(60, EntitySkillCooldownClock.remaining(player, group));
			equip("mimicry");
			entries.getCompoundOrEmpty(1).putInt("revision", 7);
			stack.set(EquipmentComponents.SKILLS.get(), CustomData.of(skills));
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			edge(102, true);
			cleared();
			EntitySkillCooldownClock.set(player, group, 0);
			edge(103, true);
			assertTrue(visual().charging());
			stack.set(EquipmentComponents.SKILLS.get(), ComboSkills.MIMICRY.defaults);
			tick(104);
			cleared();
		}
	}

	@Test void staffUsesTheActualRegularTriggerAndScalesItsConfiguredCooldownOnce() {
		var weapon = equip("in_the_name_of_love_and_hate");
		var skills = ComboSkills.STAFF.defaults.copyTag();
		var alternate = skills.getListOrEmpty("innate").getCompoundOrEmpty(1).copy();
		alternate.putString("id", "example:alternate");
		alternate.putString("cooldown_group", "example:alternate_group");
		var parameters = new CompoundTag();
		parameters.putInt("windup", 0);
		parameters.putInt("duration", -1);
		parameters.putInt("recovery", 0);
		parameters.putInt("cooldown", 31);
		alternate.put("parameters", parameters);
		var trigger = new CompoundTag();
		trigger.putString("operation", "ATTACK");
		trigger.putString("gesture", "PRESS");
		var timing = new CompoundTag();
		timing.putBoolean("immediate", true);
		timing.putInt("long_press", 0);
		timing.putInt("repeat", 0);
		timing.putInt("buffer", 5);
		trigger.put("timing", timing);
		trigger.putInt("first_tick", 0);
		trigger.putInt("last_tick", Integer.MAX_VALUE);
		trigger.putFloat("minimum_pitch", -90);
		trigger.putFloat("maximum_pitch", 90);
		trigger.putBoolean("sneaking", true);
		alternate.getListOrEmpty("triggers").add(trigger);
		skills.getListOrEmpty("regular").add(alternate);
		stack.set(EquipmentComponents.SKILLS.get(), CustomData.of(skills));
		var group = Identifier.parse("example:alternate_group");
		var multiplier = new AttributeInstance(CombatAttributes.SKILL_COOLDOWN_MULTIPLIER, ignored -> {});
		multiplier.setBaseValue(0.5);
		when(player.getAttribute(CombatAttributes.SKILL_COOLDOWN_MULTIPLIER)).thenReturn(multiplier);
		try (var geo = mockStatic(GeoItem.class)) {
			click(100);
			assertEquals(Combo.Motion.STAFF, visual().action().orElseThrow());
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertFalse(data.hasData(CombatAttachments.SKILL_COOLDOWNS));
			NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(player, level));
			when(player.isShiftKeyDown()).thenReturn(true);
			click(101);
			assertEquals(Combo.Motion.SPECIAL, visual().action().orElseThrow());
			assertEquals(16, EntitySkillCooldownClock.remaining(player, group));
			assertEquals(0, EntitySkillCooldownClock.remaining(player, ComboSkills.cooldownKey(stack, ComboSkills.STAFF.secondary)));
		}
	}

	@Test void skillVetoFailedUseAndComponentChangesLeaveTheCooldownUntouched() {
		var weapon = equip("mimicry");
		assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
		cleared();
		var staff = equip("in_the_name_of_love_and_hate");
		Consumer<WeaponSkillEvent.Cast> veto = event -> {
			if (event.use().player() != player) return;
			if (event.use().skill().equals(ComboSkills.STAFF.secondary)) event.setCanceled(true);
			else stack.set(EquipmentComponents.SKILLS.get(), CustomData.of(new CompoundTag()));
		};
		NeoForge.EVENT_BUS.addListener(veto);
		try {
			assertSame(InteractionResult.FAIL, staff.use(level, player, InteractionHand.MAIN_HAND));
			click(101);
			assertSame(InteractionResult.FAIL, staff.use(level, player, InteractionHand.MAIN_HAND));
			assertFalse(data.hasData(CombatAttachments.SKILL_COOLDOWNS));
			verify(cooldowns, never()).addCooldown(eq(stack), anyInt());
			cleared();
		} finally {
			NeoForge.EVENT_BUS.unregister(veto);
		}
	}

	@Test void specialFiresAtFrame121AndMovementEndsRecoveryAtFrame159() {
		var weapon = equip("in_the_name_of_love_and_hate");
		try (var geo = mockStatic(GeoItem.class); var skills = mockStatic(Skills.class)) {
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertEquals(200, EntitySkillCooldownClock.remaining(player, ComboSkills.cooldownKey(stack, ComboSkills.STAFF.secondary)));
			verify(cooldowns, never()).addCooldown(eq(stack), anyInt());
			assertFalse(weapon.releaseUsing(stack, level, player, 0));
			when(player.getLastClientMoveIntent()).thenReturn(new Vec3(1, 0, 0));
			tick(150);
			skills.verifyNoInteractions();
			tick(151);
			tick(166);
			skills.verify(() -> Skills.stars(player, stack, true));
			halfSpeed();
			tick(167);
			cleared();
		}
	}

	@Test void daredevilCompletesAllFiveStagesThroughPressAndServerTickIncludingEmptySwings() {
		var weapon = equip("life_for_a_daredevil");
		var sequence = List.of(Combo.Motion.BLADE, Combo.Motion.BLADE_SECOND, Combo.Motion.BLADE_THIRD,
				Combo.Motion.BLADE_FOURTH, Combo.Motion.BLADE_FIFTH);
		var events = new ArrayList<WeaponSkillEvent>();
		Consumer<WeaponSkillEvent> observe = event -> {
			if (event.use().player() == player) events.add(event);
		};
		NeoForge.EVENT_BUS.addListener(observe);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			long[] recovery = {107, 118, 139, 155, 170};
			click(100);
			for (int stage = 0; stage < sequence.size(); stage++) {
				assertEquals(sequence.get(stage), visual().action().orElseThrow());
				assertFalse(visual().charging());
				assertFalse(weapon.onDroppedByPlayer(stack, player));
				halfSpeed();
				for (long time = now + 1; time < recovery[stage]; time++) tick(time);
				assertEquals(sequence.get(stage), visual().action().orElseThrow());
				assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
				tick(recovery[stage]);
				assertTrue(weapon.onDroppedByPlayer(stack, player));
				if (stage < 4) click(recovery[stage]);
			}
			tick(173);
			halfSpeed();
			tick(174);
			cleared();
			assertEquals(20, events.size());
			for (int stage = 0; stage < 5; stage++) {
				var block = events.subList(stage * 4, stage * 4 + 4);
				assertEquals(List.of(STARTED, ACTIVATED, RECOVERY_STARTED, COMPLETED),
						block.stream().map(WeaponSkillEvent::phase).toList());
				var use = block.getFirst().use();
				assertEquals(stage, use.stage());
				assertEquals(Identifier.parse("lobecorp:equipment/life_for_a_daredevil"), use.skill());
				assertSame(stack, use.source());
				for (var event : block) assertSame(use, event.use());
			}
			verify(cooldowns, never()).addCooldown(eq(stack), anyInt());
			assertFalse(data.hasData(CombatAttachments.SKILL_COOLDOWNS));
			click(175);
			assertEquals(Combo.Motion.BLADE, visual().action().orElseThrow());
		} finally {
			NeoForge.EVENT_BUS.unregister(observe);
		}
	}

	@Test void daredevilHonorsInputBufferMovementAndExclusiveContinuationDeadlines() {
		equip("life_for_a_daredevil");
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			click(100);
			click(102);
			tick(107);
			assertEquals(Combo.Motion.BLADE, visual().action().orElseThrow());
			when(player.getLastClientMoveIntent()).thenReturn(new Vec3(0, 0, 1));
			tick(108);
			assertFalse(data.hasData(Combo.VISUAL));
			assertEquals(0.3, speed.getValue(), 1e-9);
			click(117);
			assertEquals(Combo.Motion.BLADE_SECOND, visual().action().orElseThrow());
			click(124);
			tick(128);
			assertEquals(Combo.Motion.BLADE_THIRD, visual().action().orElseThrow());
			tick(149);
			assertFalse(data.hasData(Combo.VISUAL));
			click(159);
			assertEquals(Combo.Motion.BLADE, visual().action().orElseThrow());
			tick(166);
			tick(176);
			cleared();
		}
	}

	@Test void daredevilScalesFadeAndRecoveryIndependentlyAndRefreshesOnlyAnExistingHold() {
		var weapon = equip("life_for_a_daredevil");
		when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenReturn(weapon.speed * 2);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			edge(100, true);
			assertEquals(0, visual().animationTime(1));
			tick(103);
			assertEquals(Combo.Motion.BLADE, visual().action().orElseThrow());
			tick(104);
			assertEquals(Combo.Motion.BLADE_SECOND, visual().action().orElseThrow());
			assertEquals(0, visual().animationTime(2));
			edge(105, false);
			tick(110);
			assertTrue(weapon.onDroppedByPlayer(stack, player));
			tick(111);
			halfSpeed();
			tick(112);
			assertFalse(data.hasData(Combo.VISUAL));
			tick(122);
			cleared();
			new Combo.Hold(0).accept(player);
			cleared();
			when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenReturn(weapon.speed * 0.1);
			edge(130, true);
			tick(165);
			new Combo.Hold(0).accept(player);
			tick(200);
			assertEquals(Combo.Motion.BLADE_SECOND, visual().action().orElseThrow());
			tick(310);
			assertEquals(Combo.Motion.BLADE_SECOND, visual().action().orElseThrow());
			tick(350);
			assertFalse(data.hasData(Combo.VISUAL));
		}
	}

	@Test void daredevilSpecialConsumesThePressWithIndependentCooldownAndCantBeReleasedAsAProjectile() {
		var weapon = equip("life_for_a_daredevil");
		var key = Identifier.parse("lobecorp:item/life_for_a_daredevil_weapon/skill/lobecorp/equipment/life_for_a_daredevil_special");
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class); var skills = mockStatic(Skills.class)) {
			assertSame(InteractionResult.PASS, weapon.use(level, player, InteractionHand.OFF_HAND));
			assertSame(InteractionResult.CONSUME, weapon.use(level, player, InteractionHand.MAIN_HAND));
			verify(player, never()).startUsingItem(any());
			assertFalse(weapon.releaseUsing(stack, level, player, 0));
			assertEquals(40, EntitySkillCooldownClock.remaining(player, key));
			assertEquals(Combo.Motion.BLADE_SPECIAL, visual().action().orElseThrow());
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			tick(142);
			assertFalse(weapon.onDroppedByPlayer(stack, player));
			tick(143);
			assertTrue(weapon.onDroppedByPlayer(stack, player));
			tick(144);
			cleared();
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			cleared();
			click(145);
			assertEquals(Combo.Motion.BLADE, visual().action().orElseThrow());
			verify(cooldowns, never()).addCooldown(eq(stack), anyInt());
			skills.verifyNoInteractions();
		}
	}

	@Test void daredevilCastVetoPreservesRecoveryAndStunCancelsOnlyTheAcceptedSkill() {
		var weapon = equip("life_for_a_daredevil");
		var events = new ArrayList<WeaponSkillEvent>();
		Consumer<WeaponSkillEvent> observe = event -> {
			if (event.use().player() == player) events.add(event);
		};
		Consumer<WeaponSkillEvent.Cast> veto = event -> {
			if (event.use().player() == player && event.use().skill().equals(Daredevil.SECONDARY)) event.setCanceled(true);
		};
		NeoForge.EVENT_BUS.addListener(observe);
		NeoForge.EVENT_BUS.addListener(veto);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertFalse(data.hasData(CombatAttachments.SKILL_COOLDOWNS));
			assertTrue(events.isEmpty());
			cleared();
			click(100);
			tick(107);
			var recovering = visual();
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertSame(recovering, visual());
			click(108);
			assertEquals(Combo.Motion.BLADE_SECOND, visual().action().orElseThrow());
			var stun = mock(MobEffectInstance.class);
			when(stun.getAmplifier()).thenReturn(2);
			when(player.getEffect(Stun.EFFECT)).thenReturn(stun);
			tick(109);
			edge(110, true);
			new Combo.Hold(0).accept(player);
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertTrue(weapon.onDroppedByPlayer(stack, player));
			cleared();
			assertEquals(List.of(STARTED, ACTIVATED, RECOVERY_STARTED, COMPLETED, STARTED, CANCELLED),
					events.stream().map(WeaponSkillEvent::phase).toList());
		} finally {
			NeoForge.EVENT_BUS.unregister(veto);
			NeoForge.EVENT_BUS.unregister(observe);
		}
	}

	@Test void daredevilRestoresOnlyALockedSlotAndCancelsOnLostSourceOrWorldExit() {
		var weapon = equip("life_for_a_daredevil");
		player.connection = mock(ServerGamePacketListenerImpl.class);
		try (var geo = mockStatic(GeoItem.class)) {
			new Combo.Edge(1, true).accept(player);
			cleared();
			click(100);
			when(inventory.getItem(0)).thenReturn(stack);
			when(inventory.getSelectedSlot()).thenReturn(1, 0);
			tick(101);
			verify(inventory).setSelectedSlot(0);
			verify(player.connection).send(new ClientboundSetHeldSlotPacket(0));
			halfSpeed();
			equip("life_for_a_daredevil");
			tick(102);
			cleared();
			assertSame(InteractionResult.CONSUME, weapon.use(level, player, InteractionHand.MAIN_HAND));
			NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(player, level));
			cleared();
			assertEquals(40, EntitySkillCooldownClock.remaining(player, ComboSkills.cooldownKey(stack, Daredevil.SECONDARY)));
			assertSame(InteractionResult.FAIL, weapon.use(level, player, InteractionHand.MAIN_HAND));
			cleared();
			click(103);
			when(player.getMainArm()).thenReturn(HumanoidArm.LEFT);
			tick(104);
			cleared();
			click(105);
			when(player.isCreative()).thenReturn(false);
			tick(106);
			cleared();
			when(player.isCreative()).thenReturn(true);
			stack.set(EquipmentComponents.SKILLS.get(), CustomData.of(new CompoundTag()));
			click(107);
			cleared();
		}
	}

	private LivingEntity bladeTarget() {
		when(player.damageSources()).thenReturn(mock(DamageSources.class, RETURNS_MOCKS));
		var target = mock(LivingEntity.class);
		when(target.getUUID()).thenReturn(UUID.randomUUID());
		when(target.level()).thenReturn(level);
		when(target.isAlive()).thenReturn(true);
		when(target.isAttackable()).thenReturn(true);
		when(target.attackable()).thenReturn(true);
		when(target.getBoundingBox()).thenReturn(new AABB(-5, -5, -5, 5, 5, 5));
		when(target.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		when(target.getPersistentData()).thenReturn(new CompoundTag());
		doReturn(EntityType.COW).when(target).getType();
		when(target.getAttributeValue(CombatAttributes.SOUL)).thenReturn(1D);
		when(target.getAttribute(CombatAttributes.MAX_SOUL)).thenReturn(mock(AttributeInstance.class));
		when(target.getAttributeValue(CombatAttributes.MAX_SOUL)).thenReturn(100D);
		when(player.hasLineOfSight(target)).thenReturn(true);
		return target;
	}

	@Test void daredevilCountsLiveAndLegacyReinforcementOnlyOnce() {
		equip("life_for_a_daredevil");
		var modifier = new AttributeModifier(Identifier.parse("lobecorp:equipment.ego_reinforcement"), 2,
				AttributeModifier.Operation.ADD_VALUE);
		var attack = new AttributeInstance(Attributes.ATTACK_DAMAGE, ignored -> {});
		attack.setBaseValue(9);
		attack.addTransientModifier(modifier);
		when(player.getAttribute(Attributes.ATTACK_DAMAGE)).thenReturn(attack);
		stack.set(EquipmentComponents.REINFORCEMENT.get(), 2);
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY.withModifierAdded(
				Attributes.ATTACK_DAMAGE, modifier, EquipmentSlotGroup.MAINHAND));
		var target = bladeTarget();
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(target));
		var friends = mock(CombatRelations.class);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(level.getServer())).thenReturn(friends);
			click(100);
			tick(107);
			assertEquals(89F, CombatResources.balance(target, Resource.SOUL));
			attack.removeModifier(modifier.id());
			click(107);
			tick(118);
			assertEquals(78F, CombatResources.balance(target, Resource.SOUL));
			stack.remove(EquipmentComponents.REINFORCEMENT.get());
			when(player.getAttribute(Attributes.ATTACK_DAMAGE)).thenReturn(null);
			click(118);
			tick(127);
			assertEquals(68F, CombatResources.balance(target, Resource.SOUL));
		}
	}

	@Test void daredevilThirdStrikeCountsSoulLossOncePerWindowAndSkipsTheGap() {
		equip("life_for_a_daredevil");
		stack.set(EquipmentComponents.REINFORCEMENT.get(), 1);
		var target = bladeTarget();
		var ally = bladeTarget();
		var friends = mock(CombatRelations.class);
		when(friends.allied(player.getUUID(), ally.getUUID())).thenReturn(true);
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(ally, target));
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(level.getServer())).thenReturn(friends);
			click(100);
			tick(107);
			click(107);
			tick(118);
			click(118);
			assertEquals(82F, CombatResources.balance(target, Resource.SOUL));
			tick(126);
			assertEquals(82F, CombatResources.balance(target, Resource.SOUL));
			tick(127);
			assertEquals(73F, CombatResources.balance(target, Resource.SOUL));
			tick(128);
			tick(130);
			tick(136);
			assertEquals(73F, CombatResources.balance(target, Resource.SOUL));
			assertFalse(stack.onDroppedByPlayer(player));
			tick(137);
			tick(139);
			assertTrue(stack.onDroppedByPlayer(player));
			assertEquals(64F, CombatResources.balance(target, Resource.SOUL));
			assertEquals(100F, CombatResources.balance(ally, Resource.SOUL));
			verify(target, never()).hurtServer(any(), any(), anyFloat());
		}
	}

	@Test void daredevilSpecialUsesTenAndThreeIndependentSuccessfulContactsEvenAtHighSpeed() {
		var weapon = equip("life_for_a_daredevil");
		when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenReturn(weapon.speed * 40);
		var targets = new ArrayList<LivingEntity>();
		for (int index = 0; index < 11; index++) targets.add(bladeTarget());
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(targets);
		var friends = mock(CombatRelations.class);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(level.getServer())).thenReturn(friends);
			assertSame(InteractionResult.CONSUME, weapon.use(level, player, InteractionHand.MAIN_HAND));
			tick(101);
			assertEquals(100F, CombatResources.balance(targets.getFirst(), Resource.SOUL));
			tick(102);
			tick(102);
			for (int index = 0; index < targets.size(); index++) {
				float expected = index < 3 ? 84 : index < 10 ? 92 : 100;
				assertEquals(expected, CombatResources.balance(targets.get(index), Resource.SOUL));
			}
		}
	}

	@Test void daredevilRetriesARejectedHealthHitAndThenStopsForThatTarget() {
		equip("life_for_a_daredevil");
		var target = bladeTarget();
		when(target.getAttribute(CombatAttributes.MAX_SOUL)).thenReturn(null);
		var sources = mock(DamageSources.class);
		var damage = mock(DamageSource.class);
		when(player.damageSources()).thenReturn(sources);
		when(sources.source(Daredevil.SOUL_COMPENSATION, player, player)).thenReturn(damage);
		when(target.hurtServer(level, damage, 12F)).thenReturn(false, true);
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(target));
		var friends = mock(CombatRelations.class);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(level.getServer())).thenReturn(friends);
			click(100);
			tick(104);
			verify(target, never()).hurtServer(any(), any(), anyFloat());
			tick(105);
			tick(106);
			tick(107);
			verify(target, times(2)).hurtServer(level, damage, 12F);
		}
	}

	@Test void daredevilApproachConsumesOnlyTheBufferedForwardPressAtItsOriginalYaw() {
		equip("life_for_a_daredevil");
		var target = bladeTarget();
		var offAxis = bladeTarget();
		when(target.position()).thenReturn(new Vec3(0, 0, 2.5));
		when(offAxis.position()).thenReturn(new Vec3(2, 0, 0));
		when(player.onGround()).thenReturn(true);
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(target, offAxis));
		var friends = mock(CombatRelations.class);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(level.getServer())).thenReturn(friends);
			click(100);
			when(player.getLastClientInput()).thenReturn(new Input(true, false, false, false, false, false, false));
			edge(104, true);
			packets.verifyNoInteractions();
			when(player.getYRot()).thenReturn(-90F);
			when(player.getLastClientInput()).thenReturn(Input.EMPTY);
			tick(107);
			tick(118);
			packets.verify(() -> PacketDistributor.sendToPlayer(player, new Daredevil.Approach(0, new Vec3(0, 0, 1.1))));
			packets.verify(() -> PacketDistributor.sendToPlayer(eq(player), any(Daredevil.Approach.class)), times(1));
		}
	}

	@Test void daredevilSpecialOnlyHitsDuringTheOriginalTwoWindows() {
		var weapon = equip("life_for_a_daredevil");
		var target = bladeTarget();
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(target));
		var friends = mock(CombatRelations.class);
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			relations.when(() -> CombatRelations.get(level.getServer())).thenReturn(friends);
			assertSame(InteractionResult.CONSUME, weapon.use(level, player, InteractionHand.MAIN_HAND));
			tick(116);
			assertEquals(100F, CombatResources.balance(target, Resource.SOUL));
			tick(117);
			assertEquals(92F, CombatResources.balance(target, Resource.SOUL));
			tick(126);
			tick(128);
			assertEquals(92F, CombatResources.balance(target, Resource.SOUL));
			tick(129);
			tick(140);
			assertEquals(84F, CombatResources.balance(target, Resource.SOUL));
			tick(143);
			assertTrue(weapon.onDroppedByPlayer(stack, player));
		}
	}

	@Test void interruptionsDiscardTheChargeAndLateReleaseCannotRecreateIt() {
		equip("mimicry");
		try (var geo = mockStatic(GeoItem.class)) {
			edge(100, true);
			when(inventory.getSelectedSlot()).thenReturn(1);
			tick(101);
			cleared();
			when(inventory.getSelectedSlot()).thenReturn(0);
			edge(102, true);
			when(player.getMainArm()).thenReturn(HumanoidArm.LEFT);
			tick(103);
			cleared();
			edge(104, true);
			NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(player, level));
			edge(105, false);
			cleared();
			edge(106, true);
			var stun = mock(MobEffectInstance.class);
			when(stun.getAmplifier()).thenReturn(2);
			when(player.getEffect(Stun.EFFECT)).thenReturn(stun);
			tick(107);
			edge(108, true);
			cleared();
			when(player.getEffect(Stun.EFFECT)).thenReturn(null);
			edge(109, false);
			cleared();
			edge(110, true);
			halfSpeed();
			when(player.isAlive()).thenReturn(false);
			tick(111);
			cleared();
		}
	}
}
