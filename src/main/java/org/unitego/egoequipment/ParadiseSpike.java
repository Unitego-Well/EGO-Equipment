package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;
import org.unitego.seedoflight.api.hitbox.BoxSize;
import org.unitego.seedoflight.api.hitbox.HitboxGeometry;
import org.unitego.seedoflight.api.transform.LcTransform;
import org.unitego.seedoflight.api.virtual.VirtualSpace;

import java.util.ArrayList;
import java.util.Comparator;

final class ParadiseSpike {
	static final Identifier TRACE = Identifier.parse("ego_equipment:paradise_spike");
	private static final BoxSize SIZE = new BoxSize(2, 2.5, 2);
	private static final ResourceKey<DamageType> SOUL = ResourceKey.create(Registries.DAMAGE_TYPE,
			Identifier.parse("lobecorp:skill_the_soul"));
	private static final ResourceKey<DamageType> COMPENSATION = ResourceKey.create(Registries.DAMAGE_TYPE,
			Identifier.parse("lobecorp:soul_compensation"));

	static boolean handles(ItemStack stack) {
		return stack.getItem() instanceof Weapons.Weapon weapon && weapon.skill == Skills.SPIKE;
	}

	static void fire(ServerPlayer owner, ItemStack stack) {
		var level = owner.level();
		var relations = CombatRelations.get(level.getServer());
		var anchor = anchor(owner, relations);
		if (!level.hasChunkAt(BlockPos.containing(anchor))) return;
		var floor = level.clip(new ClipContext(anchor.add(0, 0.1, 0), new Vec3(anchor.x, level.getMinY(), anchor.z),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
		if (floor.getType() != HitResult.Type.BLOCK) return;

		var ground = floor.getLocation();
		var transform = new LcTransform(ground, new Quaternionf(), new Vec3(1, 1, 1));
		var source = stack.copy();
		VirtualSpace.of(level).spawn(transform, 10, VirtualSpace.whilePresent(level, owner), node -> {
			if (!owner.isAlive()) return false;
			if (node.age() == 8 && level.hasChunkAt(BlockPos.containing(ground))) {
				strike(level, owner, source, ground, relations);
			}
			return true;
		}).track(TRACE, 96);
	}

	private static Vec3 anchor(ServerPlayer owner, CombatRelations relations) {
		var origin = owner.getEyePosition();
		var direction = owner.getLookAngle();
		var end = origin.add(direction.scale(Skills.SPIKE.range()));
		var candidates = owner.level().getEntitiesOfClass(LivingEntity.class, new AABB(origin, end).inflate(2),
				target -> accepts(owner, target, relations));
		if (candidates.isEmpty()) return end;

		// 只查询一次世界，仍按首个有目标的采样点随机选取，不做沿途射线遮挡。
		var choices = new ArrayList<LivingEntity>();
		double distance = origin.distanceTo(end);
		for (int step = 0; step <= 150 && step * 0.2 <= distance; step++) {
			var sample = origin.add(direction.scale(step * 0.2));
			var bounds = new AABB(sample, sample).inflate(2);
			for (var candidate : candidates) {
				if (bounds.intersects(candidate.getBoundingBox())) choices.add(candidate);
			}
			if (!choices.isEmpty()) return choices.get(owner.getRandom().nextInt(choices.size())).position();
		}
		return end;
	}

	private static boolean accepts(ServerPlayer owner, LivingEntity target, CombatRelations relations) {
		return target != owner && target.level() == owner.level() && target.isAlive() && !target.isRemoved()
				&& target.isAttackable() && target.attackable() && !target.isSpectator()
				&& !(target instanceof Player player && player.isCreative())
				&& !owner.isAlliedTo(target) && !relations.allied(owner.getUUID(), target.getUUID())
				&& (!(target instanceof ServerPlayer other) || owner.canHarmPlayer(other));
	}

	private static void strike(ServerLevel level, ServerPlayer owner, ItemStack source, Vec3 ground,
	                           CombatRelations relations) {
		var center = ground.add(0, SIZE.height() / 2, 0);
		level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 32, 0.7, 1.2, 0.7, 0.05);
		var pose = new HitboxGeometry.Pose(SIZE, center, Vec3.ZERO);
		var targets = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, HitboxGeometry.boundingBox(pose),
				target -> accepts(owner, target, relations)));
		targets.sort(Comparator.comparingDouble(target -> target.getBoundingBox().getCenter().distanceToSqr(center)));
		for (var target : targets) {
			if (!owner.isAlive() || owner.level() != level || owner.isRemoved()) return;
			if (!accepts(owner, target, relations) || !HitboxGeometry.intersects(pose, target.getBoundingBox())) continue;
			if (hit(owner, source, target)) {
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 3));
				return;
			}
		}
	}

	private static boolean hit(ServerPlayer owner, ItemStack source, LivingEntity target) {
		float amount = EquipmentDamageEvent.apply(owner, source, 28);
		if (amount <= 0) return false;
		float health = target.getHealth();
		float soul = CombatResources.balance(target, Resource.SOUL);
		float shield = CombatShields.remaining(target, Channel.THE_SOUL);
		var damageType = target.getAttribute(CombatAttributes.MAX_SOUL) == null ? SOUL : COMPENSATION;
		float remainder = AttackPattern.PARADISE.roll(owner, source, amount).resolve(target, owner);
		boolean hurt = remainder > 0 && CombatShields.hurtResolved(owner.level(), target,
				owner.damageSources().source(damageType, owner, owner), remainder);
		float remainingSoul = CombatResources.balance(target, Resource.SOUL);
		if (!hurt && remainingSoul == soul && CombatShields.remaining(target, Channel.THE_SOUL) >= shield) return false;
		if (remainingSoul < soul || target.getHealth() < health) {
			float recovery = owner.getRandom().nextInt(2, 5);
			owner.heal(recovery);
			CombatResources.restore(owner, Resource.SPIRIT, recovery);
		}
		return true;
	}
}
