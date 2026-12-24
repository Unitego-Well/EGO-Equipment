package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.control.Stun;
import org.unitego.seedoflight.api.virtual.VirtualSpace;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ParadiseSpikeTest {
	private final ServerLevel level = mock(ServerLevel.class);
	private final ServerPlayer owner = mock(ServerPlayer.class);
	private final ItemCooldowns cooldowns = mock(ItemCooldowns.class);
	private final RandomSource random = mock(RandomSource.class);
	private final CombatRelations relations = mock(CombatRelations.class);
	private final List<LivingEntity> targets = new ArrayList<>();
	private final UUID caster = UUID.randomUUID();
	private final Vec3 eye = new Vec3(0, 2, 0);
	private MockedStatic<CombatRelations> ledger;
	private VirtualSpace space;
	private Weapons.Weapon weapon;
	private ItemStack stack;
	private long now = 100;

	@BeforeEach void setup() {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:paradise_lost_weapon"));
		weapon = assertInstanceOf(Weapons.Weapon.class, item);
		stack = new ItemStack(Holder.direct(weapon, DataComponentMap.EMPTY));
		var server = mock(MinecraftServer.class);
		ledger = mockStatic(CombatRelations.class);
		ledger.when(() -> CombatRelations.get(server)).thenReturn(relations);
		when(level.getServer()).thenReturn(server);
		when(server.isSameThread()).thenReturn(true);
		when(level.dimension()).thenReturn(Level.OVERWORLD);
		when(level.getGameTime()).thenAnswer(call -> now);
		when(level.getEntity(caster)).thenReturn(owner);
		when(level.getMinY()).thenReturn(-64);
		when(level.hasChunkAt(any(BlockPos.class))).thenReturn(true);
		var world = new AttachmentHolder() {};
		when(level.getData(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return world.getData(type);
		});
		when(level.getExistingDataOrNull(ArgumentMatchers.<Supplier<AttachmentType<Object>>>any())).thenAnswer(call -> {
			Supplier<AttachmentType<Object>> type = call.getArgument(0);
			return world.getExistingDataOrNull(type);
		});
		space = VirtualSpace.of(level);
		when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class), any())).thenAnswer(call -> {
			AABB bounds = call.getArgument(1);
			Predicate<LivingEntity> filter = call.getArgument(2);
			return targets.stream().filter(target -> bounds.intersects(target.getBoundingBox())).filter(filter).toList();
		});
		when(level.clip(any(ClipContext.class))).thenAnswer(call -> {
			ClipContext clip = call.getArgument(0);
			var from = clip.getFrom();
			assertEquals(new Vec3(from.x, -64, from.z), clip.getTo());
			var floor = new Vec3(from.x, 0.5, from.z);
			return new BlockHitResult(floor, Direction.UP, BlockPos.containing(floor), false);
		});
		var data = new AttachmentHolder() {};
		when(owner.getExistingDataOrNull(Combo.STATE)).thenAnswer(call -> data.getExistingDataOrNull(Combo.STATE));
		when(owner.setData(eq(Combo.STATE), any())).thenAnswer(call -> data.setData(Combo.STATE, call.getArgument(1)));
		when(owner.removeData(Combo.STATE)).thenAnswer(call -> data.removeData(Combo.STATE));
		when(owner.level()).thenReturn(level);
		when(owner.getUUID()).thenReturn(caster);
		when(owner.getInventory()).thenReturn(mock(Inventory.class));
		when(owner.getCooldowns()).thenReturn(cooldowns);
		when(owner.getMainHandItem()).thenReturn(stack);
		when(owner.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(stack);
		when(owner.getMainArm()).thenReturn(HumanoidArm.RIGHT);
		when(owner.isAlive()).thenReturn(true);
		when(owner.isCreative()).thenReturn(true);
		when(owner.getEyePosition()).thenReturn(eye);
		when(owner.getLookAngle()).thenReturn(new Vec3(0, 0, 1));
		when(owner.getRandom()).thenReturn(random);
		when(random.nextInt(2, 5)).thenReturn(4);
		doReturn(EntityType.PLAYER).when(owner).getType();
		var mind = new CompoundTag();
		mind.putFloat("containment:rationality", 7);
		when(owner.getPersistentData()).thenReturn(mind);
		when(owner.getAttribute(CombatAttributes.MAX_RATIONALITY)).thenReturn(mock(AttributeInstance.class));
		when(owner.getAttributeValue(CombatAttributes.MAX_RATIONALITY)).thenReturn(20D);
	}

	@AfterEach void close() {
		ledger.close();
	}

	private LivingEntity enemy(double x, double z) {
		when(owner.damageSources()).thenReturn(mock(DamageSources.class, RETURNS_MOCKS));
		var target = mock(LivingEntity.class);
		when(target.level()).thenReturn(level);
		when(target.getUUID()).thenReturn(UUID.randomUUID());
		when(target.isAlive()).thenReturn(true);
		when(target.isAttackable()).thenReturn(true);
		when(target.attackable()).thenReturn(true);
		when(target.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		when(target.getPersistentData()).thenReturn(new CompoundTag());
		doReturn(EntityType.COW).when(target).getType();
		when(target.getAttribute(CombatAttributes.MAX_SOUL)).thenReturn(mock(AttributeInstance.class));
		when(target.getAttributeValue(CombatAttributes.MAX_SOUL)).thenReturn(100D);
		when(target.getAttributeValue(CombatAttributes.SOUL)).thenReturn(1D);
		when(target.position()).thenReturn(new Vec3(x, 0.5, z));
		when(target.getBoundingBox()).thenReturn(new AABB(x - 0.25, 0.5, z - 0.25, x + 0.25, 2.5, z + 0.25));
		targets.add(target);
		return target;
	}

	private void press() {
		new Combo.Edge(0, true).accept(owner);
	}

	private void ticks(int count) {
		for (int tick = 0; tick < count; tick++) {
			now++;
			NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
			NeoForge.EVENT_BUS.post(new LevelTickEvent.Post(() -> true, level));
		}
	}

	@Test void onlyQualifiedMainHandAttackReplacesMiningAndRepeatsOncePerTick() {
		assertSame(Skills.SPIKE, weapon.skill);
		assertSame(AttackPattern.PARADISE, weapon.pattern);
		assertEquals(24F, weapon.damage);
		assertSame(InteractionResult.PASS, weapon.use(level, owner, InteractionHand.MAIN_HAND));
		assertSame(InteractionResult.PASS, weapon.use(level, owner, InteractionHand.OFF_HAND));
		assertSame(ItemUseAnimation.NONE, weapon.getUseAnimation(stack));
		assertFalse(weapon.releaseUsing(stack, level, owner, 0));
		assertTrue(NeoForge.EVENT_BUS.post(new AttackEntityEvent(owner, owner)).isCanceled());
		assertTrue(NeoForge.EVENT_BUS.post(new LeftClickBlock(owner, BlockPos.ZERO, Direction.UP, LeftClickBlock.Action.START)).isCanceled());
		assertFalse(NeoForge.EVENT_BUS.post(new LeftClickBlock(owner, BlockPos.ZERO, Direction.UP, LeftClickBlock.Action.ABORT)).isCanceled());
		new Combo.Edge(1, true).accept(owner);
		when(owner.isCreative()).thenReturn(false);
		press();
		when(owner.isCreative()).thenReturn(true);
		when(owner.getEffect(Stun.EFFECT)).thenReturn(new MobEffectInstance(Stun.EFFECT, 20, 2));
		press();
		when(owner.getEffect(Stun.EFFECT)).thenReturn(null);
		when(cooldowns.isOnCooldown(stack)).thenReturn(true);
		press();
		assertEquals(0, space.size());
		when(cooldowns.isOnCooldown(stack)).thenReturn(false);
		press();
		press();
		assertEquals(1, space.size());
		ticks(1);
		press();
		new Combo.Edge(0, false).accept(owner);
		assertEquals(2, space.size());
		verify(cooldowns, never()).addCooldown(eq(stack), anyInt());
	}

	@Test void firstOccupiedSampleChoosesRandomFeetThenLocksTheCollisionSurface() {
		var ally = enemy(0, 2);
		when(relations.allied(caster, ally.getUUID())).thenReturn(true);
		enemy(0, 6.30);
		var selected = enemy(1.90, 6.44);
		var feet = new Vec3(1.90, 1.25, 6.44);
		when(selected.position()).thenReturn(feet);
		when(selected.getBoundingBox()).thenReturn(new AABB(1.65, 1.25, 6.19, 2.15, 3.25, 6.69));
		enemy(0, 6.46);
		when(random.nextInt(2)).thenReturn(1);
		press();
		verify(random).nextInt(2);
		verify(level).clip(argThat(clip -> clip.getFrom().equals(feet.add(0, 0.1, 0))));
		assertEquals(1, space.size());
		assertEquals(new Vec3(1.90, 0.5, 6.44), space.find(1).world().position());
		verify(owner, never()).hasLineOfSight(any());
	}

	@Test void emptyRayUsesThirtyBlocksAndRejectsUnloadedOrMissingGround() {
		when(level.hasChunkAt(new BlockPos(0, 2, 30))).thenReturn(false);
		press();
		verify(level, never()).clip(any());
		assertEquals(0, space.size());
		now++;
		when(level.hasChunkAt(new BlockPos(0, 2, 30))).thenReturn(true);
		doReturn(BlockHitResult.miss(Vec3.ZERO, Direction.UP, BlockPos.ZERO)).when(level).clip(any());
		press();
		verify(level).clip(argThat(clip -> clip.getFrom().equals(new Vec3(0, 2.1, 30))));
		assertEquals(0, space.size());
	}

	@Test void eighthTickHitsOnlyTheReplacementAtTheOriginalGroundWithTheLaunchStack() {
		var original = enemy(0, 12);
		stack.set(EquipmentComponents.REINFORCEMENT.get(), 3);
		press();
		stack.set(EquipmentComponents.REINFORCEMENT.get(), 1);
		when(owner.getMainHandItem()).thenReturn(ItemStack.EMPTY);
		ticks(7);
		assertEquals(100F, CombatResources.balance(original, Resource.SOUL));
		targets.clear();
		var outside = enemy(1.25, 12);
		var above = enemy(0, 12);
		when(above.getBoundingBox()).thenReturn(new AABB(-0.2, 3, 11.8, 0.2, 4, 12.2));
		var replacement = enemy(1.24, 12);
		try (var modifiers = mockStatic(EquipmentDamageEvent.class, CALLS_REAL_METHODS)) {
			ticks(1);
			modifiers.verify(() -> EquipmentDamageEvent.apply(eq(owner), argThat(source -> source != stack
					&& source.getOrDefault(EquipmentComponents.REINFORCEMENT.get(), 0) == 3), eq(28F)));
		}
		assertEquals(72F, CombatResources.balance(replacement, Resource.SOUL));
		verify(replacement).addEffect(argThat(effect -> effect.getEffect().equals(MobEffects.SLOWNESS)
				&& effect.getDuration() == 10 && effect.getAmplifier() == 3));
		verify(replacement, never()).hurtServer(any(), any(), anyFloat());
		assertEquals(11F, CombatResources.balance(owner, Resource.SPIRIT));
		ticks(2);
		verify(owner).heal(4F);
		verify(level).clip(any());
		assertEquals(0, space.size());
		for (var untouched : List.of(original, outside, above)) {
			assertEquals(100F, CombatResources.balance(untouched, Resource.SOUL));
			verify(untouched, never()).addEffect(any());
		}
	}

	@Test void rejectedContactYieldsToNextClosestAndAcceptedZeroLossOnlySlows() {
		press();
		var untouched = enemy(0.8, 30);
		var absorbed = enemy(0.4, 30);
		var rejected = enemy(0, 30);
		var sources = mock(DamageSources.class);
		var damage = mock(DamageSource.class);
		when(owner.damageSources()).thenReturn(sources);
		var key = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse("lobecorp:skill_the_soul"));
		when(sources.source(key, owner, owner)).thenReturn(damage);
		when(rejected.getAttribute(CombatAttributes.MAX_SOUL)).thenReturn(null);
		when(absorbed.getAttribute(CombatAttributes.MAX_SOUL)).thenReturn(null);
		when(absorbed.hurtServer(level, damage, 42F)).thenReturn(true);
		ticks(10);
		verify(rejected).hurtServer(level, damage, 42F);
		verify(rejected, never()).addEffect(any());
		verify(absorbed).hurtServer(level, damage, 42F);
		verify(absorbed).addEffect(any());
		assertEquals(100F, CombatResources.balance(untouched, Resource.SOUL));
		verify(owner, never()).heal(anyFloat());
		assertEquals(7F, CombatResources.balance(owner, Resource.SPIRIT));
	}

	@Test void missedWindowAndUnavailableCasterNeverRetryOrHeal() {
		press();
		ticks(8);
		var late = enemy(0, 30);
		ticks(2);
		press();
		ticks(7);
		when(level.getEntity(caster)).thenReturn(null);
		ticks(1);
		assertEquals(0, space.size());
		assertEquals(100F, CombatResources.balance(late, Resource.SOUL));
		verify(owner, never()).heal(anyFloat());
	}

	@Test void exhaustedSoulUsesHealthCompensationAndRecoversOnActualHealthLoss() {
		var target = enemy(0, 10);
		target.getPersistentData().putFloat("containment:soul", 0);
		when(target.getMaxHealth()).thenReturn(50F);
		when(target.getHealth()).thenReturn(20F);
		var damage = mock(DamageSource.class);
		var sources = mock(DamageSources.class);
		when(owner.damageSources()).thenReturn(sources);
		var compensation = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse("lobecorp:soul_compensation"));
		when(sources.source(compensation, owner, owner)).thenReturn(damage);
		when(target.hurtServer(level, damage, 14F)).thenAnswer(call -> {
			when(target.getHealth()).thenReturn(6F);
			return true;
		});
		when(random.nextInt(2, 5)).thenReturn(2);
		press();
		ticks(8);
		verify(target).hurtServer(level, damage, 14F);
		verify(owner).heal(2F);
		assertEquals(9F, CombatResources.balance(owner, Resource.SPIRIT));
	}
}
