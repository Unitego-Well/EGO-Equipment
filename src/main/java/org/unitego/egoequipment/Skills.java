package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.unitego.seedoflight.api.combat.ResourceBreaks;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;
import org.unitego.seedoflight.api.transform.LcTransform;
import org.unitego.seedoflight.api.virtual.VirtualSpace;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class Skills {
	private static final List<Channel> STAR_PRIORITY = List.of(Channel.THE_SOUL, Channel.EROSION, Channel.SPIRIT, Channel.PHYSICS);
	static final Identifier MAGIC_TRACE = Identifier.parse("ego_equipment:magic_trace");
	static final Identifier STAR_TRACE = Identifier.parse("ego_equipment:star_trace");
	enum Input { SHOT, AIM, COMBO }
	record Action(int range, int speed, Input input, Channel channel, boolean pierce, boolean throughWalls, boolean dual) {}
	static final Action MAGIC = new Action(60, 3, Input.AIM, Channel.EROSION, true, true, false);
	static final Action WHITE = new Action(10, 10, Input.AIM, Channel.SPIRIT, false, false, true);
	static final Action BLACK = new Action(10, 10, Input.AIM, Channel.EROSION, false, false, true);
	static final Action STAR = new Action(25, 10, Input.SHOT, Channel.SPIRIT, true, false, false);
	static final Action SPIKE = new Action(30, 0, Input.COMBO, Channel.THE_SOUL, false, true, false);
	static final Action LOVE = new Action(60, 1, Input.COMBO, Channel.PHYSICS, false, false, false);
	static final Action DAREDEVIL = new Action(4, 0, Input.COMBO, Channel.THE_SOUL, false, false, false);
	static final Action GUARD = new Action(0, 0, Input.COMBO, Channel.PHYSICS, false, false, false);
	static Action flight(int range, Channel channel) { return new Action(range, 10, Input.SHOT, channel, false, false, false); }
	static void init(IEventBus bus) {
		Combo.init(bus);
		LoveAndHateStar.init(bus);
	}

	static void cast(ServerPlayer actor, ItemStack source, Action action, float damage) {
		if (action == GUARD || action == DAREDEVIL || action == SPIKE || !actor.isAlive() || actor.isSpectator() || !(source.getItem() instanceof Weapons.Weapon weapon)
				|| weapon.skill != action || damage <= 0) return;
		var origin = actor.getEyePosition();
		var direction = actor.getLookAngle().normalize();
		var snapshot = source.copy();
		var plan = weapon.pattern.roll(actor, snapshot, damage);
		if (plan.hits() == 0) return;
		launch(actor, new Flight(actor.getUUID(), action, plan, snapshot, origin, direction));
	}

	static void stars(ServerPlayer actor, ItemStack source, boolean spread) {
		var snapshot = source.copy();
		var types = AttackPattern.LOVE.types(snapshot);
		if (types == null) return;
		float damage = Weapons.attackDamage(actor, snapshot);
		if (damage <= 0) return;
		float yaw = actor.getYRot();
		float pitch = actor.getXRot();
		var bounds = actor.getBoundingBox();
		double side = bounds.getXsize() * (actor.getMainArm() == HumanoidArm.LEFT ? 0.5 : -0.5);
		var origin = bounds.getCenter().add(new Vec3(side, 0, 0).yRot(-yaw * Mth.DEG_TO_RAD));
		for (float offset : spread ? List.of(0F, -22.5F, 22.5F) : List.of(0F)) {
			var direction = Vec3.directionFromRotation(pitch + offset, yaw).normalize();
			var colors = types.select(actor.getRandom());
			var color = STAR_PRIORITY.stream().filter(colors::contains).findFirst().orElseThrow();
			var plan = new AttackPattern.Plan(List.of(color), damage, List.of());
			launch(actor, new Flight(actor.getUUID(), LOVE, plan, snapshot.copy(), origin, direction));
		}
	}

	private static void launch(ServerPlayer actor, Flight flight) {
		var level = actor.level();
		var relations = CombatRelations.get(level.getServer());
		var initial = new LcTransform(flight.start, new Quaternionf(), new Vec3(1, 1, 1));
		int lifetime = (int) Math.ceil(flight.remaining / flight.step());
		var object = VirtualSpace.of(level).spawn(initial, lifetime, VirtualSpace.whilePresent(level, actor), node -> {
			if (!flight.advance(level, relations, actor)) return false;
			node.moveTo(flight.start);
			return true;
		});
		if (flight.action == MAGIC) object.track(MAGIC_TRACE, 64);
		if (flight.action == LOVE) object.track(STAR_TRACE, 64);
	}

	private record Contact(LivingEntity target, Vec3 point, double distance) {}
	private record Segment(AttackPattern.Plan plan, Set<UUID> struck) {
		Segment(List<Channel> channels, float amount) {
			this(new AttackPattern.Plan(channels, amount, List.of()), new HashSet<>());
		}
	}

	static final class Flight {
		private final UUID owner;
		private final Action action;
		private final Vec3 direction;
		private final List<Segment> segments = new ArrayList<>();
		private final ItemStack source;
		private final MagicBulletEffect bullet;
		private Vec3 start;
		private double remaining;

		Flight(UUID owner, Action action, float damage, Vec3 origin, Vec3 direction) {
			this(owner, action, new AttackPattern.Plan(List.of(action.channel), damage, List.of()), ItemStack.EMPTY, origin, direction);
		}

		Flight(UUID owner, Action action, AttackPattern.Plan plan, ItemStack source, Vec3 origin, Vec3 direction) {
			this.owner = owner;
			this.action = action;
			segments.add(new Segment(plan.channels(), plan.first()));
			for (float amount : plan.later()) segments.add(new Segment(plan.channels(), amount));
			this.source = source;
			this.start = origin;
			this.direction = direction;
			this.bullet = action == MAGIC ? new MagicBulletEffect(origin, direction) : null;
			this.remaining = action.range;
		}

		private double step() { return action == LOVE ? 0.6 : action.speed; }

		boolean advance(ServerLevel level, CombatRelations relations) {
			return level.getEntity(owner) instanceof ServerPlayer actor && advance(level, relations, actor);
		}

		private boolean advance(ServerLevel level, CombatRelations relations, ServerPlayer actor) {
			if (!actor.isAlive() || actor.isSpectator() || ResourceBreaks.preventsCombat(actor)) return false;
			double distance = Math.min(remaining, step());
			remaining -= distance;
			var end = start.add(direction.scale(distance));
			if (!level.hasChunksAt(BlockPos.containing(start), BlockPos.containing(end)) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(end))) return false;
			if (!action.throughWalls) {
				var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, actor));
				if (hit.getType() != HitResult.Type.MISS) {
					end = hit.getLocation();
					remaining = 0;
				}
			}
			double radius = action == MAGIC ? MagicBulletEffect.RADIUS : action == LOVE ? 0.35 : 0.1;
			var sweep = new AABB(start, end).inflate(radius);
			if (bullet != null) bullet.cutBlocks(level, start, end, sweep);
			// 各段共享本刻路径，分别重查接触、穿透和命中过的目标。
			for (var iterator = segments.iterator(); iterator.hasNext();) {
				if (!advanceSegment(level, relations, actor, iterator.next(), end, sweep, radius)) iterator.remove();
			}
			if (segments.isEmpty()) return false;
			if (action != MAGIC && action != LOVE || remaining <= 1e-6) {
				level.sendParticles(action == LOVE ? ParticleTypes.HEART : ParticleTypes.END_ROD, end.x, end.y, end.z, 2, 0.05, 0.05, 0.05, 0);
			}
			start = end;
			return remaining > 1e-6;
		}

		private boolean accepts(ServerPlayer actor, LivingEntity target, CombatRelations relations) {
			if (target == actor || !target.isAlive() || target.isSpectator()) return false;
			if (action == LOVE && allied(actor, target, relations)) return true;
			if (!target.isAttackable() || !target.attackable() || target instanceof Player player && player.isCreative()) return false;
			if (!Combo.validTarget(actor, target, relations, action == MAGIC)) return false;
			return action != STAR || target instanceof Enemy || target == actor.getLastHurtByMob()
					|| relations.enemies(owner, target.getUUID());
		}

		private boolean advanceSegment(ServerLevel level, CombatRelations relations, ServerPlayer actor,
		                               Segment segment, Vec3 end, AABB sweep, double radius) {
			var candidates = level.getEntitiesOfClass(LivingEntity.class, sweep,
					target -> !segment.struck.contains(target.getUUID()) && accepts(actor, target, relations));
			var contacts = new ArrayList<Contact>();
			for (var target : candidates) {
				// 魔弹用球扫掠方块，实体接触取中心线与实际包围盒的交点。
				var bounds = bullet == null ? target.getBoundingBox().inflate(radius) : target.getBoundingBox();
				var point = bounds.contains(start) ? start : bounds.clip(start, end).orElse(null);
				if (point != null) contacts.add(new Contact(target, point, start.distanceToSqr(point)));
			}
			contacts.sort(Comparator.comparingDouble(Contact::distance));
			for (var contact : contacts) {
				var target = contact.target;
				if (!segment.struck.add(target.getUUID())) continue;
				var plan = segment.plan;
				if (action == LOVE && allied(actor, target, relations)) {
					LoveAndHateStar.recover(target, plan.channels().getFirst(), plan.first());
					continue;
				}
				var cut = bullet == null ? null : MagicBulletCutPayload.entity(level, target, contact.point, direction);
				EquipmentEffects.projectile(actor, target, source, plan, () -> damageSource(level, actor, plan.channels().getFirst()));
				if (cut != null) PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, cut);
				if (!action.pierce) return false;
			}
			return true;
		}

		private DamageSource damageSource(ServerLevel level, ServerPlayer actor, Channel channel) {
			if (source.isEmpty()) return actor.damageSources().indirectMagic(actor, actor);
			var name = (action == LOVE ? "weapon_star_" : "skill_") + channel.getSerializedName();
			var key = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath("lobecorp", name));
			var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key);
			return new DamageSource(type, actor, actor) {
				@Override public ItemStack getWeaponItem() { return source; }
				@Override public boolean is(TagKey<DamageType> tag) {
					return tag.equals(DamageTypeTags.BYPASSES_COOLDOWN) || super.is(tag);
				}
			};
		}

		private boolean allied(ServerPlayer actor, LivingEntity target, CombatRelations relations) {
			return actor.isAlliedTo(target) || relations.allied(owner, target.getUUID());
		}
	}
}
