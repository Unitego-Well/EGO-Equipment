package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.control.Stun;
import org.unitego.seedoflight.api.transform.LcTransform;

import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MeleeControlTest {
	private final ServerLevel level = mock(ServerLevel.class);
	private final ServerPlayer player = mock(ServerPlayer.class);
	private final Inventory inventory = mock(Inventory.class);
	private final ItemCooldowns cooldowns = mock(ItemCooldowns.class);
	private final AttachmentHolder data = new AttachmentHolder() {};
	private final WeaponClips clips = new WeaponClips();
	private final AttributeInstance speed = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
	private long now = 100;
	private ItemStack stack = ItemStack.EMPTY;

	@BeforeEach void setup() {
		bind(Combo.STATE);
		bind(Combo.VISUAL);
		var server = mock(MinecraftServer.class);
		var managers = mock(ReloadableServerResources.class);
		when(level.getServer()).thenReturn(server);
		when(server.getServerResources()).thenReturn(new MinecraftServer.ReloadableResources(null, managers));
		when(managers.getListener(WeaponClips.KEY)).thenReturn(clips);
		when(level.getGameTime()).thenAnswer(call -> now);
		when(player.level()).thenReturn(level);
		when(player.getInventory()).thenReturn(inventory);
		when(player.getCooldowns()).thenReturn(cooldowns);
		when(player.getMainHandItem()).thenAnswer(call -> stack);
		when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenAnswer(call -> stack);
		when(player.getMainArm()).thenReturn(HumanoidArm.RIGHT);
		when(player.getCurrentSwingDuration()).thenReturn(6);
		when(player.isAlive()).thenReturn(true);
		when(player.isCreative()).thenReturn(true);
		when(player.getLastClientMoveIntent()).thenReturn(Vec3.ZERO);
		when(player.getAttribute(Attributes.MOVEMENT_SPEED)).thenReturn(speed);
		when(player.getEyePosition()).thenReturn(Vec3.ZERO);
		when(player.getBoundingBox()).thenReturn(new AABB(0, 0, 0, 1, 2, 1));
		when(player.position()).thenReturn(Vec3.ZERO);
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

	@Test void nativeHitsAndMissesUseOnlyTheOriginalMeleeDefinitions() {
		var crossbows = Set.of("screaming_wedge_weapon", "faint_aroma_weapon", "hypocrisy_weapon");
		int melee = 0;
		for (var item : BuiltInRegistries.ITEM) {
			if (!(item instanceof Weapons.EgoWeapon)) continue;
			var name = BuiltInRegistries.ITEM.getKey(item).getPath();
			assertEquals(crossbows.contains(name), item instanceof EgoCrossbowItem, name);
			var skill = item instanceof Weapons.Weapon weapon ? weapon.skill : null;
			stack = new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
			var attack = NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, player));
			assertEquals(skill == Skills.GUARD || skill == Skills.LOVE, attack.isCanceled(), name);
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

	@Test void guardReleaseAndPushUseTheSameModifierWithoutStoppingTheNewMotion() {
		var weapon = equip("mimicry");
		when(player.isUsingItem()).thenReturn(true);
		when(player.getUseItem()).thenReturn(stack);
		doAnswer(call -> {
			weapon.onStopUsing(stack, player, 12);
			return null;
		}).when(player).stopUsingItem();
		try (var geo = mockStatic(GeoItem.class); var packets = mockStatic(PacketDistributor.class);
		     var relations = mockStatic(CombatRelations.class)) {
			edge(100, true);
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			assertTrue(visual().action().isEmpty());
			verify(cooldowns).addCooldown(stack, 60);
			halfSpeed();
			player.stopUsingItem();
			cleared();
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			edge(108, true);
			assertEquals(Combo.Motion.PUSH, visual().action().orElseThrow());
			halfSpeed();
			tick(115);
			cleared();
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
			skills.verify(() -> Skills.stars(player, 6.5F, 0, 0, false));
			edge(110, true);
			tick(113);
			assertEquals(Combo.Motion.STAFF, visual().action().orElseThrow());
			tick(114);
			assertEquals(Combo.Motion.RETURN, visual().action().orElseThrow());
			assertEquals(114, visual().started());
			when(player.getLastClientMoveIntent()).thenReturn(new Vec3(1, 0, 0));
			tick(126);
			skills.verify(() -> Skills.stars(player, 6.5F, 0, 0, false), times(2));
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

	@Test void specialFiresAtFrame121AndMovementEndsRecoveryAtFrame159() {
		var weapon = equip("in_the_name_of_love_and_hate");
		try (var geo = mockStatic(GeoItem.class); var skills = mockStatic(Skills.class)) {
			assertSame(InteractionResult.SUCCESS, weapon.use(level, player, InteractionHand.MAIN_HAND));
			verify(cooldowns).addCooldown(stack, 200);
			when(player.getLastClientMoveIntent()).thenReturn(new Vec3(1, 0, 0));
			tick(150);
			skills.verifyNoInteractions();
			tick(151);
			tick(166);
			skills.verify(() -> Skills.stars(player, 6.5F, 0, 0, true));
			halfSpeed();
			tick(167);
			cleared();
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
