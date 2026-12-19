package org.unitego.egoequipment;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jspecify.annotations.Nullable;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.combat.ResourceBreaks;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;

final class EgoCrossbowItem extends CrossbowItem implements Weapons.EgoWeapon {
	private final double speed;
	private final AttackPattern pattern;
	private final VirtueRequirements requirements;

	EgoCrossbowItem(Properties properties, double speed, AttackPattern pattern, VirtueRequirements requirements) {
		super(properties.component(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY));
		this.speed = speed;
		this.pattern = pattern;
		this.requirements = requirements;
	}

	@Override public AttackPattern pattern() { return pattern; }
	@Override public VirtueRequirements requirements() { return requirements; }

	private boolean canUse(LivingEntity entity, InteractionHand hand, ItemStack stack) {
		if (hand != InteractionHand.MAIN_HAND || stack.getItem() != this || entity.getItemInHand(hand) != stack
				|| !entity.isAlive() || entity.isSpectator() || ResourceBreaks.preventsCombat(entity)) return false;
		return !(entity instanceof Player player) || allowed(player, stack) && !player.getCooldowns().isOnCooldown(stack);
	}

	@Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!canUse(player, hand, player.getItemInHand(hand))) return InteractionResult.FAIL;
		return super.use(level, player, hand);
	}

	@Override public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
		if (!canUse(entity, entity.getUsedItemHand(), stack)) {
			if (entity.getUseItem() == stack) entity.stopUsingItem();
			return;
		}
		super.onUseTick(level, entity, stack, adjustedRemaining(entity, stack, remaining));
	}

	@Override public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
		return canUse(entity, entity.getUsedItemHand(), stack)
				&& super.releaseUsing(stack, level, entity, adjustedRemaining(entity, stack, remaining));
	}

	private int adjustedRemaining(LivingEntity entity, ItemStack stack, int remaining) {
		// Scale elapsed ticks so vanilla still calculates the enchantment-adjusted charge duration.
		var attackSpeed = entity.getAttribute(Attributes.ATTACK_SPEED);
		if (attackSpeed == null) return remaining;
		double rate = Math.max(0.05, attackSpeed.getValue()) / speed;
		int duration = stack.getUseDuration(entity);
		return duration - (int) Math.floor((duration - remaining) * rate);
	}

	@Override public void performShooting(Level level, LivingEntity shooter, InteractionHand hand, ItemStack weapon,
	                                      float power, float uncertainty, @Nullable LivingEntity target) {
		if (canUse(shooter, hand, weapon)) super.performShooting(level, shooter, hand, weapon, power, uncertainty, target);
	}

	@Override protected Projectile createProjectile(Level level, LivingEntity shooter, ItemStack weapon,
	                                                ItemStack ammunition, boolean critical) {
		var projectile = super.createProjectile(level, shooter, weapon, ammunition, critical);
		if (projectile instanceof FireworkRocketEntity rocket) {
			rocket.setData(EquipmentEffects.CROSSBOW_DAMAGE, damage(shooter, weapon));
		}
		return projectile;
	}

	@Override protected void shootProjectile(LivingEntity shooter, Projectile projectile, int index, float power,
	                                         float uncertainty, float angle, @Nullable LivingEntity target) {
		if (projectile instanceof AbstractArrow arrow && power > 0) {
			arrow.setBaseDamage(damage(shooter, shooter.getMainHandItem()) / power);
		}
		super.shootProjectile(shooter, projectile, index, power, uncertainty, angle, target);
	}

	private static float damage(LivingEntity shooter, ItemStack weapon) {
		var damage = shooter.getAttribute(Attributes.ATTACK_DAMAGE);
		double value = damage == null ? Attributes.ATTACK_DAMAGE.value().getDefaultValue() : damage.getValue();
		return EquipmentDamageEvent.apply(shooter, weapon, (float) value);
	}

	static void applyFireworkDamage(FireworkRocketEntity rocket, LivingIncomingDamageEvent event) {
		var damage = rocket.getExistingDataOrNull(EquipmentEffects.CROSSBOW_DAMAGE);
		if (damage == null) return;
		var fireworks = rocket.getItem().get(DataComponents.FIREWORKS);
		if (fireworks == null || fireworks.explosions().isEmpty()) return;
		float fullDamage = 5F + 2 * fireworks.explosions().size();
		event.setAmount(damage * (event.getAmount() / fullDamage));
	}
}
