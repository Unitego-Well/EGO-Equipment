package org.unitego.egoequipment;

import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.jspecify.annotations.Nullable;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.unitego.egoequipment.EquipmentEffects.CONTINUOUS;

/// 只接管三件武器的周期实例，其他旧模板保留原始数据。
final class PeriodicDamage {
	static final Codec<PeriodicDamage> CODEC = CompoundTag.CODEC.xmap(PeriodicDamage::load, PeriodicDamage::save);
	private static final String BASE = "lobecorp:continuous_damage";
	private static final TagKey<DamageType> CONTINUOUS_TAG = TagKey.create(Registries.DAMAGE_TYPE, Identifier.parse(BASE));
	private static final int INTERVAL = 20;
	private static final int DURATION = 100;
	private static final float DAMAGE = 2;
	private final Map<Kind, Effect> active = new LinkedHashMap<>();
	private final CompoundTag other = new CompoundTag();

	private enum Kind {
		GAZE("lobecorp:equipment/gaze", Channel.PHYSICS),
		PLEASURE("lobecorp:equipment/pleasure", Channel.SPIRIT),
		ADORATION("lobecorp:equipment/adoration", Channel.EROSION);

		final String key;
		final Channel channel;
		final ResourceKey<DamageType> damageType;

		Kind(String key, Channel channel) {
			this.key = key;
			this.channel = channel;
			damageType = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(BASE + "_" + channel.getSerializedName()));
		}
	}

	static void apply(ServerPlayer owner, LivingEntity target, AttackPattern pattern) {
		var kind = switch (pattern) {
			case GAZE -> Kind.GAZE;
			case PLEASURE -> Kind.PLEASURE;
			case ADORATION -> Kind.ADORATION;
			default -> null;
		};
		if (kind == null || !(target.level() instanceof ServerLevel) || !target.isAlive()) return;
		var state = target.getData(CONTINUOUS);
		state.other.remove(kind.key);
		state.active.put(kind, new Effect(kind, owner.getUUID()));
	}

	static void death(LivingDeathEvent event) {
		if (!event.isCanceled() && event.getEntity().level() instanceof ServerLevel) event.getEntity().removeData(CONTINUOUS);
	}

	static void tick(EntityTickEvent.Post event) {
		if (!(event.getEntity() instanceof LivingEntity target) || !(target.level() instanceof ServerLevel level)
				|| target.isRemoved()) return;
		var state = target.getExistingDataOrNull(CONTINUOUS);
		if (state == null) return;
		if (!target.isAlive()) {
			target.removeData(CONTINUOUS);
			return;
		}
		boolean due = false;
		for (var effect : state.active.values()) {
			effect.lifetime--;
			effect.cooldown--;
			due |= effect.cooldown <= 0 || effect.lifetime == 0;
		}
		if (!due) return;

		// 伤害回调可以刷新本键、替换另一键或清空整个附件。
		for (var effect : List.copyOf(state.active.values())) {
			if (state.active.get(effect.kind) != effect) continue;
			if (effect.cooldown <= 0) {
				effect.cooldown = INTERVAL;
				effect.attempts--;
				effect.hurt(level, target);
				if (target.isRemoved() || target.getExistingDataOrNull(CONTINUOUS) != state) return;
				if (!target.isAlive()) {
					target.removeData(CONTINUOUS);
					return;
				}
			}
			if (effect.attempts == 0 || effect.lifetime == 0) state.active.remove(effect.kind, effect);
		}
		if (state.active.isEmpty() && state.other.isEmpty()) target.removeData(CONTINUOUS);
	}

	private static PeriodicDamage load(CompoundTag effects) {
		var state = new PeriodicDamage();
		state.other.merge(effects);
		for (var kind : Kind.values()) {
			var effect = Effect.read(kind, effects.getCompoundOrEmpty(kind.key));
			if (effect == null) continue;
			state.other.remove(kind.key);
			state.active.put(kind, effect);
		}
		return state;
	}

	private CompoundTag save() {
		var effects = other.copy();
		active.forEach((kind, effect) -> effects.put(kind.key, effect.write()));
		return effects;
	}

	private static final class Effect {
		private final Kind kind;
		private final @Nullable UUID source;
		private long lifetime = DURATION;
		private int attempts = DURATION / INTERVAL;
		private int cooldown = INTERVAL;

		Effect(Kind kind, @Nullable UUID source) {
			this.kind = kind;
			this.source = source;
		}

		void hurt(ServerLevel level, LivingEntity target) {
			var actor = source != null && level.getEntity(source) instanceof LivingEntity living ? living : null;
			if (target.isSpectator()) return;
			if (actor != null && (actor.isAlliedTo(target)
					|| CombatRelations.get(level.getServer()).allied(actor.getUUID(), target.getUUID()))) return;
			if (actor instanceof ServerPlayer player && target instanceof ServerPlayer other
					&& !player.canHarmPlayer(other)) return;
			float amount = CombatResources.resolve(target, actor, Map.of(kind.channel, DAMAGE));
			if (amount <= 0 || !target.isAlive()) return;
			var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(kind.damageType);
			var damage = new DamageSource(type, actor, actor) {
				@Override public boolean is(TagKey<DamageType> tag) {
					return tag.equals(CONTINUOUS_TAG) || tag.equals(DamageTypeTags.BYPASSES_COOLDOWN) || super.is(tag);
				}
			};
			CombatShields.hurtResolved(level, target, damage, amount);
		}

		static @Nullable Effect read(Kind kind, CompoundTag entry) {
			if (!"lobecorp:periodic".equals(entry.getStringOr("type", ""))
					|| entry.getFloatOr("damage", 0) != DAMAGE) return null;
			var spec = entry.getCompoundOrEmpty("damage_source");
			var budget = entry.getCompoundOrEmpty("budget");
			var schedule = entry.getCompoundOrEmpty("schedule");
			if (!BASE.equals(spec.getStringOr("damage_type", "")) || !spec.getBooleanOr("bypass_cooldown", false)
					|| !spec.read("channels", Codec.STRING.listOf()).orElse(List.of()).equals(List.of(kind.channel.name()))
					|| !"ATTEMPT".equals(budget.getStringOr("consumption", "")) || schedule.getIntOr("interval", 0) != INTERVAL
					|| !"SHARED".equals(schedule.getStringOr("mode", ""))
					|| !schedule.getListOrEmpty("rules").isEmpty()
					|| !schedule.getCompoundOrEmpty("independent_remaining").isEmpty()) return null;
			var source = spec.read("source", UUIDUtil.CODEC).orElse(null);
			if (source == null && spec.contains("source")) return null;
			var effect = new Effect(kind, source);
			effect.lifetime = entry.getLongOr("lifetime", 0);
			effect.attempts = budget.getIntOr("remaining", 0);
			effect.cooldown = schedule.getIntOr("shared_remaining", -1);
			if (effect.lifetime <= 0 || effect.lifetime > DURATION
					|| effect.attempts <= 0 || effect.attempts > DURATION / INTERVAL
					|| effect.cooldown < 0 || effect.cooldown > INTERVAL) return null;
			return effect;
		}

		CompoundTag write() {
			var spec = new CompoundTag();
			spec.putString("damage_type", BASE);
			spec.store("channels", Codec.STRING.listOf(), List.of(kind.channel.name()));
			if (source != null) spec.store("source", UUIDUtil.CODEC, source);
			spec.putBoolean("bypass_cooldown", true);
			var budget = new CompoundTag();
			budget.putInt("remaining", attempts);
			budget.putString("consumption", "ATTEMPT");
			var schedule = new CompoundTag();
			schedule.putInt("interval", INTERVAL);
			schedule.putString("mode", "SHARED");
			schedule.put("rules", new ListTag());
			schedule.putInt("shared_remaining", cooldown);
			schedule.put("independent_remaining", new CompoundTag());
			var entry = new CompoundTag();
			entry.putString("type", "lobecorp:periodic");
			entry.put("damage_source", spec);
			entry.putFloat("damage", DAMAGE);
			entry.putLong("lifetime", lifetime);
			entry.put("budget", budget);
			entry.put("schedule", schedule);
			return entry;
		}
	}
}
