package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class Skills {
	record Action(int range, int speed, int windup, Channel channel, boolean pierce, boolean throughWalls, boolean dual) {}
	static final Action MAGIC = new Action(60, 3, 1, Channel.EROSION, true, true, false);
	static final Action WHITE = new Action(10, 10, 4, Channel.SPIRIT, false, false, true);
	static final Action BLACK = new Action(10, 10, 4, Channel.EROSION, false, false, true);
	static final Action STAR = new Action(25, 10, 0, Channel.SPIRIT, true, false, false);
	static final Action SPIKE = new Action(30, 30, 0, Channel.THE_SOUL, false, true, false);
	static final Action LOVE = new Action(60, 1, 0, Channel.PHYSICS, false, false, false);
	static final Action DAREDEVIL = new Action(4, 4, 3, Channel.PHYSICS, true, false, false);
	static final Action GUARD = new Action(0, 0, 1, Channel.PHYSICS, false, false, false);
	private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "ego_equipment");
	private static final DeferredHolder<AttachmentType<?>, AttachmentType<ArrayDeque<Flight>>> FLIGHTS = register();

	private static DeferredHolder<AttachmentType<?>, AttachmentType<ArrayDeque<Flight>>> register() {
		return TYPES.register("flights", () -> AttachmentType.builder(() -> new ArrayDeque<Flight>()).build());
	}
	static Action flight(int range, Channel channel) { return new Action(range, 10, 0, channel, false, false, false); }
	static void init(IEventBus bus) {
		TYPES.register(bus);
		Combo.init(bus);
		NeoForge.EVENT_BUS.addListener(Skills::tick);
	}

	static void cast(ServerPlayer actor, ItemStack source, Action action, float damage) {
		if (action == GUARD || !actor.isAlive() || actor.isSpectator() || !(source.getItem() instanceof Weapons.Weapon weapon)
				|| weapon.skill != action || damage <= 0) return;
		var queue = actor.level().getData(FLIGHTS);
		var origin = actor.getEyePosition();
		var direction = actor.getLookAngle().normalize();
		var plan = weapon.pattern.roll(actor, damage);
		queue.add(new Flight(actor.getUUID(), action, plan, source, origin, direction));
	}

	static void stars(ServerPlayer actor, float damage, float yaw, float pitch, boolean spread) {
		var queue = actor.level().getData(FLIGHTS);
		int steps = spread ? 1 : 0;
		for (int index = -steps; index <= steps; index++) {
			var direction = Vec3.directionFromRotation(pitch + index * 22.5F, yaw);
			queue.add(new Flight(actor.getUUID(), LOVE, AttackPattern.LOVE.roll(actor, damage), ItemStack.EMPTY, actor.getEyePosition(), direction));
		}
	}

	private static void tick(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		var queue = level.getExistingDataOrNull(FLIGHTS);
		if (queue == null || queue.isEmpty()) return;
		var relations = CombatRelations.get(level.getServer());
		for (int remaining = queue.size(); remaining > 0; remaining--) {
			var flight = queue.removeFirst();
			if (flight.advance(level, relations)) queue.addLast(flight);
		}
	}

	private record Contact(LivingEntity target, double distance) {}
	static final class Flight {
		private final UUID owner;
		private final Action action;
		private final Vec3 direction;
		private final Map<Channel, Float> damage;
		private final AttackPattern.Plan plan;
		private final ItemStack source;
		private final Set<UUID> struck = new HashSet<>();
		private Vec3 start;
		private double remaining;

		Flight(UUID owner, Action action, float damage, Vec3 origin, Vec3 direction) {
			this(owner, action, new AttackPattern.Plan(Map.of(action.channel, damage), List.of()), ItemStack.EMPTY, origin, direction);
		}

		Flight(UUID owner, Action action, AttackPattern.Plan plan, ItemStack source, Vec3 origin, Vec3 direction) {
			this.owner = owner;
			this.action = action;
			this.plan = plan;
			this.source = source;
			this.damage = plan.amounts();
			this.start = origin;
			this.direction = direction;
			this.remaining = action.range;
		}

		boolean advance(ServerLevel level, CombatRelations relations) {
			if (!(level.getEntity(owner) instanceof ServerPlayer actor) || !actor.isAlive() || actor.isSpectator()) return false;
			double distance = Math.min(remaining, action == LOVE ? 0.6 : action.speed);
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
			double radius = action == SPIKE ? 2 : action == DAREDEVIL ? 0.85 : action == MAGIC ? 0.14 : 0.1;
			var candidates = level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(radius),
					target -> target != actor && target.isAlive() && !target.isSpectator() && !struck.contains(target.getUUID())
							&& (allied(actor, target, relations) ? action == LOVE
							: !(target instanceof ServerPlayer player) || actor.canHarmPlayer(player)));
			var contacts = new ArrayList<Contact>();
			for (var target : candidates) {
				var bounds = target.getBoundingBox().inflate(radius);
				var point = bounds.contains(start) ? start : bounds.clip(start, end).orElse(null);
				if (point != null) contacts.add(new Contact(target, start.distanceToSqr(point)));
			}
			contacts.sort(Comparator.comparingDouble(Contact::distance));
			for (var contact : contacts) {
				var target = contact.target;
				if (!struck.add(target.getUUID())) continue;
				if (action == LOVE && allied(actor, target, relations)) {
					damage.forEach((channel, amount) -> {
						switch (channel) {
							case PHYSICS -> target.heal(amount * 0.25F);
							case EROSION -> target.heal(amount * 0.5F);
							case SPIRIT -> CombatResources.restore(target, Resource.SPIRIT, amount * 0.5F);
							case THE_SOUL -> CombatResources.restore(target, Resource.SOUL, amount * 0.5F);
						}
					});
					continue;
				}
				float amount = CombatResources.resolve(target, damage);
				if (source.getItem() instanceof Weapons.Weapon weapon) EquipmentEffects.contact(actor, target, source, weapon.pattern, plan);
				if (amount > 0) target.hurtServer(level, actor.damageSources().indirectMagic(actor, actor), amount);
				if (action == SPIKE) level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY(), target.getZ(), 18, 0.2, 1, 0.2, 0.1);
				if (!action.pierce) return false;
			}
			level.sendParticles(action == LOVE ? ParticleTypes.HEART : ParticleTypes.END_ROD, end.x, end.y, end.z, 2, 0.05, 0.05, 0.05, 0);
			start = end;
			return remaining > 1e-6;
		}

		private boolean allied(ServerPlayer actor, LivingEntity target, CombatRelations relations) {
			return actor.isAlliedTo(target) || relations.allied(owner, target.getUUID());
		}
	}
}
