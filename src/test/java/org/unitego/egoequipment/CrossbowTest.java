package org.unitego.egoequipment;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;
import org.unitego.seedoflight.api.virtue.VirtueType;

import java.util.List;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CrossbowTest {
	private final ServerLevel level = mock(ServerLevel.class);
	private final Player player = mock(Player.class);
	private final ItemCooldowns cooldowns = mock(ItemCooldowns.class);
	private final AttributeInstance prudence = new AttributeInstance(VirtueType.PRUDENCE.attribute(), ignored -> {});
	private final AttributeInstance damage = new AttributeInstance(Attributes.ATTACK_DAMAGE, ignored -> {});
	private final AttributeInstance speed = new AttributeInstance(Attributes.ATTACK_SPEED, ignored -> {});
	private ItemStack weapon;
	private ItemStack ammo = ItemStack.EMPTY;

	@BeforeEach void setup() {
		when(level.getRandom()).thenReturn(RandomSource.create(1));
		when(player.level()).thenReturn(level);
		when(player.getCooldowns()).thenReturn(cooldowns);
		when(player.isAlive()).thenReturn(true);
		when(player.getAttribute(VirtueType.PRUDENCE.attribute())).thenReturn(prudence);
		when(player.getAttribute(Attributes.ATTACK_DAMAGE)).thenReturn(damage);
		when(player.getAttribute(Attributes.ATTACK_SPEED)).thenReturn(speed);
		when(player.getMainHandItem()).thenAnswer(call -> weapon);
		when(player.getItemInHand(MAIN_HAND)).thenAnswer(call -> weapon);
		when(player.getUsedItemHand()).thenReturn(MAIN_HAND);
		when(player.getUseItem()).thenAnswer(call -> weapon);
		when(player.getProjectile(any())).thenAnswer(call -> ammo);
		when(player.getUpVector(1F)).thenReturn(new Vec3(0, 1, 0));
		when(player.getViewVector(1F)).thenReturn(new Vec3(0, 0, 1));
		prudence.setBaseValue(45);
		speed.setBaseValue(2);
	}

	private EgoCrossbowItem equip(String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_weapon"));
		weapon = new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
		return assertInstanceOf(EgoCrossbowItem.class, item);
	}

	private static ItemStack ammunition(Item item) {
		var components = DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build();
		return new ItemStack(Holder.direct(item, components), 2);
	}

	@Test void registeredCrossbowsRequireTheirOwnPrudenceAndUseVanillaAmmoRules() {
		var rockets = ammunition(Items.FIREWORK_ROCKET);
		for (var name : List.of("screaming_wedge", "faint_aroma", "hypocrisy")) {
			var bow = equip(name);
			assertEquals(name.equals("hypocrisy") ? AttackPattern.NORMAL : AttackPattern.WHITE, bow.pattern());
			assertEquals(ItemUseAnimation.CROSSBOW, weapon.getUseAnimation());
			assertTrue(weapon.useOnRelease());
			assertTrue(bow.getSupportedHeldProjectiles(weapon).test(rockets));
			assertFalse(bow.getAllSupportedProjectiles(weapon).test(rockets));
			int minimum = name.equals("screaming_wedge") ? 30 : 45;
			prudence.setBaseValue(minimum - 1);
			ammo = ammunition(Items.ARROW);
			assertSame(InteractionResult.FAIL, weapon.use(level, player, MAIN_HAND));
			assertTrue(NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, player)).isCanceled());
			prudence.setBaseValue(minimum);
			assertSame(InteractionResult.FAIL, weapon.use(level, player, OFF_HAND));
			ammo = ItemStack.EMPTY;
			assertSame(InteractionResult.FAIL, weapon.use(level, player, MAIN_HAND));
			ammo = ammunition(Items.ARROW);
			assertSame(InteractionResult.CONSUME, weapon.use(level, player, MAIN_HAND));
		}
		verify(player, times(3)).startUsingItem(MAIN_HAND);
	}

	@Test void fullChargeDrawsOneArrowAndShootingUsesCurrentAttackDamageOnce() {
		var bow = equip("screaming_wedge");
		ammo = ammunition(Items.ARROW);
		assertSame(InteractionResult.CONSUME, weapon.use(level, player, MAIN_HAND));
		int ready = weapon.getUseDuration(player) - CrossbowItem.getChargeDuration(weapon, player);
		weapon.onUseTick(level, player, ready + 1);
		assertFalse(bow.releaseUsing(weapon, level, player, ready + 1));
		assertFalse(CrossbowItem.isCharged(weapon));
		assertEquals(2, ammo.getCount());
		weapon.onUseTick(level, player, ready);
		weapon.onUseTick(level, player, ready - 1);
		assertTrue(bow.releaseUsing(weapon, level, player, ready));
		assertTrue(weapon.get(DataComponents.CHARGED_PROJECTILES).contains(Items.ARROW));
		assertEquals(1, ammo.getCount());
		weapon.set(EquipmentComponents.REINFORCEMENT.get(), 2);
		damage.setBaseValue(15);
		ammo = ItemStack.EMPTY;
		try (var arrows = mockConstruction(Arrow.class)) {
			assertSame(InteractionResult.CONSUME, weapon.use(level, player, MAIN_HAND));
			assertFalse(CrossbowItem.isCharged(weapon));
			assertSame(InteractionResult.FAIL, weapon.use(level, player, MAIN_HAND));
			assertEquals(1, arrows.constructed().size());
			var arrow = arrows.constructed().getFirst();
			verify(arrow).setBaseDamage(15F / 3.15F);
			verify(arrow).shoot(0, 0, 1, 3.15F, 1F);
			verify(level).addFreshEntity(arrow);
		}
	}

	@Test void chargeAndShotRecheckTheHeldStackAndLegacyRequirementsBeforeConsumingAmmo() {
		var bow = equip("faint_aroma");
		ammo = ammunition(Items.ARROW);
		assertSame(InteractionResult.CONSUME, weapon.use(level, player, MAIN_HAND));
		prudence.setBaseValue(44);
		weapon.onUseTick(level, player, 0);
		verify(player).stopUsingItem();
		assertEquals(2, ammo.getCount());
		assertFalse(CrossbowItem.isCharged(weapon));
		prudence.setBaseValue(45);
		var stale = weapon.copy();
		stale.onUseTick(level, player, 0);
		assertFalse(CrossbowItem.isCharged(stale));
		speed.setBaseValue(4);
		assertSame(InteractionResult.CONSUME, weapon.use(level, player, MAIN_HAND));
		int duration = weapon.getUseDuration(player);
		weapon.onUseTick(level, player, duration - 12);
		assertFalse(CrossbowItem.isCharged(weapon));
		weapon.onUseTick(level, player, duration - 13);
		assertTrue(bow.releaseUsing(weapon, level, player, duration - 13));
		assertEquals(1, ammo.getCount());
		var loaded = weapon.get(DataComponents.CHARGED_PROJECTILES);
		var override = VirtueRequirements.fromLegacy(0, 4, 0, 0, 0);
		var encoded = VirtueRequirements.CODEC.encodeStart(NbtOps.INSTANCE, override).getOrThrow();
		weapon.set(EquipmentComponents.REQUIREMENTS.get(), CustomData.of(encoded.asCompound().orElseThrow()));
		assertSame(InteractionResult.FAIL, weapon.use(level, player, MAIN_HAND));
		bow.performShooting(level, player, MAIN_HAND, weapon, 3.15F, 1, null);
		assertSame(loaded, weapon.get(DataComponents.CHARGED_PROJECTILES));
		when(player.isCreative()).thenReturn(true);
		when(cooldowns.isOnCooldown(weapon)).thenReturn(true);
		assertSame(InteractionResult.FAIL, weapon.use(level, player, MAIN_HAND));
		when(cooldowns.isOnCooldown(weapon)).thenReturn(false);
		bow.performShooting(level, player, OFF_HAND, weapon, 3.15F, 1, null);
		assertSame(loaded, weapon.get(DataComponents.CHARGED_PROJECTILES));
		assertTrue(bow.allowed(player, weapon));
	}

	@Test void fireworkKeepsTheShotDamageAndVanillaBlastFalloffAfterSwitchingWeapons() {
		equip("hypocrisy");
		ammo = ammunition(Items.FIREWORK_ROCKET);
		ammo.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(FireworkExplosion.DEFAULT, FireworkExplosion.DEFAULT)));
		assertSame(InteractionResult.CONSUME, weapon.use(level, player, MAIN_HAND));
		weapon.onUseTick(level, player, 0);
		assertEquals(1, ammo.getCount());
		assertTrue(weapon.get(DataComponents.CHARGED_PROJECTILES).contains(Items.FIREWORK_ROCKET));
		damage.setBaseValue(18);
		try (var rockets = mockConstruction(FireworkRocketEntity.class)) {
			assertSame(InteractionResult.CONSUME, weapon.use(level, player, MAIN_HAND));
			assertSame(ChargedProjectiles.EMPTY, weapon.get(DataComponents.CHARGED_PROJECTILES));
			var rocket = rockets.constructed().getFirst();
			verify(rocket).shoot(0, 0, 1, 1.6F, 1F);
			verify(rocket).setData(EquipmentEffects.CROSSBOW_DAMAGE, 18F);
			verify(level).addFreshEntity(rocket);
			weapon = ItemStack.EMPTY;
			damage.setBaseValue(1);
			when(rocket.getItem()).thenReturn(ammo);
			when(rocket.getExistingDataOrNull(EquipmentEffects.CROSSBOW_DAMAGE)).thenReturn(18F);
			assertEquals(9F, fireworkDamage(rocket, 4.5F));
			assertEquals(18F, fireworkDamage(rocket, 9F));
			assertEquals(4.5F, fireworkDamage(mock(FireworkRocketEntity.class), 4.5F));
		}
	}

	private float fireworkDamage(FireworkRocketEntity rocket, float amount) {
		var source = mock(DamageSource.class);
		when(source.getDirectEntity()).thenReturn(rocket);
		when(source.is(DamageTypes.FIREWORKS)).thenReturn(true);
		var target = mock(LivingEntity.class);
		when(target.getAttributeValue(CombatAttributes.DAMAGE_TAKEN)).thenReturn(1D);
		return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(target, new DamageContainer(source, amount))).getAmount();
	}
}
