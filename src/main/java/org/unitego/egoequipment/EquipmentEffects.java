package org.unitego.egoequipment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.unitego.seedoflight.api.combat.ResourceBreaks;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE;

final class EquipmentEffects {
	private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, "lobecorp");
	private static final DeferredRegister<AttachmentType<?>> DATA = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "lobecorp");
	static final DeferredHolder<AttachmentType<?>, AttachmentType<Float>> CROSSBOW_DAMAGE = DATA.register("ego_crossbow_damage",
			() -> AttachmentType.builder(() -> 0F).serialize(Codec.FLOAT.fieldOf("damage")).build());
	private static final DeferredHolder<AttachmentType<?>, AttachmentType<Daily>> DAILY = DATA.register("ego_equipment",
			() -> AttachmentType.builder(() -> new Daily(-1, 0)).serialize(Daily.CODEC.fieldOf("equipment")).build());
	private static final DeferredHolder<AttachmentType<?>, AttachmentType<EquipmentEffects>> QUEUE = DATA.register("ego_followups",
			() -> AttachmentType.builder(EquipmentEffects::new).build());
	private static final ResourceKey<DamageType> REPEAT = ResourceKey.create(Registries.DAMAGE_TYPE, id("player_skill_physics"));
	private static final ResourceKey<DamageType> PERIODIC = ResourceKey.create(Registries.DAMAGE_TYPE, id("continuous_damage"));
	private static final DeferredHolder<MobEffect, MobEffect> FROST = effect("frost_slow", false, value -> value
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, id("ego_frost"), -0.3, ADD_MULTIPLIED_TOTAL));
	private static final DeferredHolder<MobEffect, MobEffect> HUNTING = effect("red_eyes_hunting", true, value -> value
			.addAttributeModifier(Attributes.ATTACK_SPEED, id("ego_red_eyes_hunting"), 0.3, ADD_MULTIPLIED_TOTAL)
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, id("ego_red_eyes_hunting"), 0.25, ADD_MULTIPLIED_TOTAL));
	private static final DeferredHolder<MobEffect, MobEffect> POWER = effect("gold_rush_power", true, value -> value
			.addAttributeModifier(Attributes.ATTACK_DAMAGE, id("ego_gold_rush"), 5, ADD_VALUE));
	private static final DeferredHolder<MobEffect, MobEffect> COST = effect("gold_rush_cost", false, value -> value
			.addAttributeModifier(Attributes.BLOCK_BREAK_SPEED, id("ego_gold_rush_cost"), -0.5, ADD_MULTIPLIED_TOTAL)
			.addAttributeModifier(Attributes.ATTACK_KNOCKBACK, id("ego_gold_rush_cost"), -0.5, ADD_MULTIPLIED_TOTAL));
	private static final DeferredHolder<MobEffect, MobEffect> SMILE = effect("smile_reward", true, value -> value
			.addAttributeModifier(Attributes.MAX_HEALTH, id("ego_smile"), 3, ADD_VALUE)
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, id("ego_smile"), 0.003, ADD_VALUE)
			.addAttributeModifier(Attributes.ATTACK_SPEED, id("ego_smile"), 0.03, ADD_VALUE)
			.addAttributeModifier(NeoForgeMod.SWIM_SPEED, id("ego_smile"), 0.03, ADD_VALUE));
	private final ArrayDeque<Chain> chains = new ArrayDeque<>();
	private final Map<Key, Chain> repeating = new HashMap<>();

	private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("lobecorp", path); }
	private static DeferredHolder<MobEffect, MobEffect> effect(String name, boolean beneficial, UnaryOperator<MobEffect> setup) {
		var category = beneficial ? MobEffectCategory.BENEFICIAL : MobEffectCategory.HARMFUL;
		return EFFECTS.register("ego_" + name, () -> setup.apply(new MobEffect(category, 0xCC4354) {}));
	}

	static void init(IEventBus bus) {
		effect("red_eyes_speed", true, value -> value.addAttributeModifier(Attributes.MOVEMENT_SPEED, id("ego_red_eyes"), 0.0025, ADD_VALUE));
		effect("fragments_spirit", true, value -> value.addAttributeModifier(CombatAttributes.MAX_RATIONALITY, id("ego_fragments"), 0.4, ADD_MULTIPLIED_TOTAL));
		EFFECTS.register(bus);
		DATA.register(bus);
		NeoForge.EVENT_BUS.addListener(EquipmentEffects::tick);
		NeoForge.EVENT_BUS.addListener(EquipmentEffects::hurt);
		NeoForge.EVENT_BUS.addListener(EquipmentEffects::daily);
		NeoForge.EVENT_BUS.addListener((ResourceDamageEvent.Loss event) -> {
			if (event.target().isAlive() && holding(event.target(), AttackPattern.CENSORED)) {
				CombatResources.restore(event.target(), event.resource(), event.amount() * 0.4F);
			}
		});
	}

	record Daily(long day, int kills) {
		static final Codec<Daily> CODEC = RecordCodecBuilder.create(fields -> fields.group(
				Codec.LONG.optionalFieldOf("smile_day", -1L).forGetter(Daily::day),
				Codec.INT.optionalFieldOf("smile_kills", 0).forGetter(Daily::kills)
		).apply(fields, Daily::new));
		Daily killed(long now) { return new Daily(now, now == day ? Math.min(kills, 254) + 1 : 1); }
	}

	private static boolean holding(LivingEntity entity, AttackPattern pattern) {
		return entity.getMainHandItem().getItem() instanceof Weapons.Weapon weapon && weapon.pattern == pattern;
	}

	private static void daily(PlayerTickEvent.Post event) {
		if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
		var state = player.getExistingDataOrNull(DAILY);
		if (state != null && state.day != player.level().getOverworldClockTime() / 24000) {
			player.removeData(DAILY);
			player.removeEffect(SMILE);
		}
	}

	private static void hurt(LivingDamageEvent.Post event) {
		var target = event.getEntity();
		if (!(target.level() instanceof ServerLevel level) || event.getHealthDamage() <= 0) return;
		if (target.isAlive() && holding(target, AttackPattern.CENSORED)) target.heal(event.getHealthDamage() * 0.4F);
		if (!target.isAlive() && event.getSource().getEntity() instanceof ServerPlayer player && holding(player, AttackPattern.SMILE)
				&& (event.getSource().getDirectEntity() == player || event.getSource().is(REPEAT))) {
			var state = player.getData(DAILY).killed(level.getOverworldClockTime() / 24000);
			player.setData(DAILY, state);
			player.addEffect(new MobEffectInstance(SMILE, -1, state.kills - 1, false, false, false));
		}
	}

	static void contact(ServerPlayer owner, LivingEntity target, ItemStack stack, AttackPattern pattern, AttackPattern.Plan plan) {
		if (plan.hits() == 0 || !target.isAlive()) return;
		var level = owner.level();
		if (!plan.later().isEmpty()) {
			level.getData(QUEUE).chains.add(new Chain(owner.getUUID(), target.getUUID(), stack, plan.amounts().keySet().iterator().next(),
					plan.later(), level.getGameTime() + 1, null));
		}
		switch (pattern) {
			case FROST, ADORATION -> target.addEffect(new MobEffectInstance(FROST, pattern == AttackPattern.FROST ? 60 : 100, 0, false, false, false));
			case GOLD -> {
				if (owner.getRandom().nextFloat() < 0.1F) {
					owner.addEffect(new MobEffectInstance(POWER, 240));
					owner.addEffect(new MobEffectInstance(COST, 2400));
				}
			}
			case HUNTING -> {
				var effect = owner.getEffect(HUNTING);
				if (effect != null && effect.getDuration() < 100) owner.addEffect(new MobEffectInstance(HUNTING,
						Math.min(100, effect.getDuration() + 10), effect.getAmplifier()));
			}
			case PARADISE -> {
				float amount = owner.getRandom().nextInt(2, 5);
				owner.heal(amount);
				CombatResources.restore(owner, ResourceDamageEvent.Resource.SPIRIT, amount);
			}
			default -> {}
		}
		Channel timed = switch (pattern) {
			case GAZE -> Channel.PHYSICS;
			case PLEASURE -> Channel.SPIRIT;
			case ADORATION -> Channel.EROSION;
			default -> null;
		};
		if (timed == null) return;
		var state = level.getData(QUEUE);
		var key = new Key(target.getUUID(), pattern);
		var chain = new Chain(owner.getUUID(), target.getUUID(), ItemStack.EMPTY, timed, Collections.nCopies(5, 2F), level.getGameTime() + 20, key);
		state.repeating.put(key, chain);
		state.chains.add(chain);
	}

	private record Key(UUID target, AttackPattern pattern) {}
	private static final class Chain {
		private final UUID owner;
		private final UUID target;
		private final ItemStack source;
		private final Channel channel;
		private final List<Float> amounts;
		private final Key key;
		private long next;
		private int index;

		Chain(UUID owner, UUID target, ItemStack source, Channel channel, List<Float> amounts, long next, Key key) {
			this.owner = owner;
			this.target = target;
			this.source = source;
			this.channel = channel;
			this.amounts = amounts;
			this.next = next;
			this.key = key;
		}

		boolean tick(ServerLevel level) {
			if (level.getGameTime() < next) return true;
			var actor = level.getServer().getPlayerList().getPlayer(owner);
			if (actor == null || actor.level() != level || !actor.isAlive() || actor.isSpectator() || ResourceBreaks.preventsCombat(actor)
					|| key == null && (actor.getMainHandItem() != source || source.isEmpty())
					|| !(level.getEntity(target) instanceof LivingEntity victim) || !victim.isAlive() || victim.isSpectator()
					|| actor.isAlliedTo(victim) || CombatRelations.get(level.getServer()).allied(owner, target)
					|| victim instanceof ServerPlayer other && !actor.canHarmPlayer(other)) return false;
			float amount = CombatResources.resolve(victim, actor, Map.of(channel, amounts.get(index++)));
			if (amount > 0) {
				var damage = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key == null ? REPEAT : PERIODIC);
				CombatShields.hurtResolved(level, victim, new DamageSource(damage, actor, actor), amount);
			}
			next += key == null ? 1 : 20;
			return index < amounts.size() && victim.isAlive();
		}
	}

	private static void tick(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		var state = level.getExistingDataOrNull(QUEUE);
		if (state == null) return;
		for (int pending = state.chains.size(); pending > 0; pending--) {
			var chain = state.chains.removeFirst();
			if (chain.key != null && state.repeating.get(chain.key) != chain) continue;
			if (chain.tick(level)) state.chains.addLast(chain);
			else if (chain.key != null) state.repeating.remove(chain.key, chain);
		}
	}
}
