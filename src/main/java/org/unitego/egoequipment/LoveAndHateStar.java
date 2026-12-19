package org.unitego.egoequipment;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.unitego.seedoflight.api.combat.ResourceBreaks;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/// Old saves may still contain real projectiles. New shots use VirtualSpace.
final class LoveAndHateStar extends Projectile implements ItemSupplier {
	static final float SIZE = 0.5F;
	private static final DeferredRegister.Entities TYPES = DeferredRegister.createEntities("lobecorp");
	static final DeferredHolder<EntityType<?>, EntityType<LoveAndHateStar>> TYPE = TYPES.registerEntityType(
			"love_and_hate_star", LoveAndHateStar::new, MobCategory.MISC,
			builder -> builder.sized(SIZE, SIZE).updateInterval(1));
	private static final List<Channel> LEGACY = List.of(Channel.PHYSICS, Channel.SPIRIT, Channel.EROSION, Channel.THE_SOUL);
	private static final int LIFETIME = 100;
	private ItemStack appearance;
	private final Set<UUID> healed = new HashSet<>();
	private int remainingTicks = LIFETIME;
	private float damage;
	private Channel channel = Channel.PHYSICS;

	LoveAndHateStar(EntityType<? extends LoveAndHateStar> type, Level level) {
		super(type, level);
	}

	static void init(IEventBus bus) {
		TYPES.register(bus);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public ItemStack getItem() {
		if (appearance == null) appearance = new ItemStack(Items.NETHER_STAR);
		return appearance;
	}

	@Override
	public void tick() {
		super.tick();
		var movement = getDeltaMovement();
		if (level() instanceof ServerLevel level) {
			if (remainingTicks-- <= 0 || !(getOwner() instanceof LivingEntity owner) || ResourceBreaks.preventsCombat(owner)) {
				discard();
				return;
			}

			collide(level, owner, movement);
		}

		if (!isRemoved()) {
			setPos(position().add(movement));
		}
	}

	private void collide(ServerLevel level, LivingEntity owner, Vec3 movement) {
		var start = getBoundingBox().getCenter();
		var destination = start.add(movement);
		var block = level.clip(new ClipContext(start, destination, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		boolean blocked = block.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, block);
		var end = blocked ? block.getLocation() : destination;
		var bounds = getBoundingBox().expandTowards(end.subtract(start));
		var hits = new ArrayList<EntityHitResult>();
		for (var target : level.getEntitiesOfClass(LivingEntity.class, bounds, entity -> entity != owner
				&& entity.isAlive() && !entity.isSpectator() && !healed.contains(entity.getUUID()))) {
			var expanded = target.getBoundingBox().inflate(SIZE * 0.5);
			if (expanded.contains(start)) {
				hits.add(new EntityHitResult(target, start));
			} else {
				expanded.clip(start, end).ifPresent(point -> hits.add(new EntityHitResult(target, point)));
			}
		}
		hits.sort(Comparator.comparingDouble(hit -> start.distanceToSqr(hit.getLocation())));
		for (var hit : hits) {
			if (!(hit.getEntity() instanceof LivingEntity target)) {
				continue;
			}

			boolean allied = owner.isAlliedTo(target) || CombatRelations.get(level.getServer())
					.allied(owner.getUUID(), target.getUUID());
			if ((!allied && (!owner.canAttack(target) || owner instanceof ServerPlayer player
					&& target instanceof ServerPlayer other && !player.canHarmPlayer(other))) || EventHooks.onProjectileImpact(this, hit)) {
				continue;
			}

			if (allied) {
				healed.add(target.getUUID());
				recover(target, channel, damage);
				continue;
			}

			float amount = CombatResources.resolve(target, owner, Map.of(channel, damage));
			if (amount > 0) CombatShields.hurtResolved(level, target, damageSources().thrown(this, owner), amount);
			discard();
			return;
		}

		if (blocked) {
			discard();
		}
	}

	static void recover(LivingEntity target, Channel channel, float damage) {
		switch (channel) {
			case PHYSICS -> target.heal(damage * 0.25F);
			case EROSION -> target.heal(damage * 0.5F);
			case SPIRIT -> CombatResources.restore(target, Resource.SPIRIT, damage * 0.5F);
			case THE_SOUL -> CombatResources.restore(target, Resource.SOUL, damage * 0.5F);
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("remaining", remainingTicks);
		output.putFloat("damage", damage);
		output.putInt("channel", LEGACY.indexOf(channel));
		output.store("healed", UUIDUtil.CODEC.listOf(), List.copyOf(healed));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		remainingTicks = input.getIntOr("remaining", LIFETIME);
		damage = input.getFloatOr("damage", 0);
		if (!Float.isFinite(damage) || damage < 0) damage = 0;
		channel = LEGACY.get(Math.clamp(input.getIntOr("channel", 0), 0, LEGACY.size() - 1));
		healed.clear();
		input.read("healed", UUIDUtil.CODEC.listOf()).ifPresent(healed::addAll);
	}
}
