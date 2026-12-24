package org.unitego.egoequipment;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.unitego.seedoflight.api.combat.CombatHit;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

enum AttackPattern {
	NORMAL(Channel.PHYSICS, 1), WHITE(Channel.SPIRIT, 1), BLACK(Channel.EROSION, 1), PALE(Channel.THE_SOUL, 1),
	BURST(Channel.SPIRIT, 3), GRINDER(Channel.PHYSICS, 6), GAZE(Channel.PHYSICS, 9),
	DOUBLE(Channel.EROSION, 2), TRIPLE(Channel.PHYSICS, 3), JUSTITIA(Channel.THE_SOUL, 5),
	CENSORED(Channel.EROSION, 2), GOLD(Channel.PHYSICS, 3), PARADISE(Channel.THE_SOUL, 1), HUNTING(Channel.PHYSICS, 1),
	TEARS(Channel.SPIRIT, 1), DISCORD(Channel.EROSION, 1), MOONLIGHT(Channel.SPIRIT, 1), SMILE(Channel.EROSION, 1),
	STAR(Channel.SPIRIT, 1), LOVE(WeaponDamageTypes.Selection.RANDOM), TWILIGHT(WeaponDamageTypes.Selection.SIMULTANEOUS),
	CRIMSON(Channel.PHYSICS, 1), COBALT(Channel.PHYSICS, 1), FROST(Channel.SPIRIT, 1),
	PLEASURE(Channel.EROSION, 1), ADORATION(Channel.PHYSICS, 1), MIMICRY(Channel.PHYSICS, 1);

	private final WeaponDamageTypes defaults;
	final CustomData component;
	private final int count;

	AttackPattern(Channel channel, int count) {
		this(new WeaponDamageTypes(List.of(channel), WeaponDamageTypes.Selection.FIXED), count);
	}

	AttackPattern(WeaponDamageTypes.Selection selection) {
		this(new WeaponDamageTypes(List.of(Channel.PHYSICS, Channel.SPIRIT, Channel.EROSION, Channel.THE_SOUL), selection), 1);
	}

	AttackPattern(WeaponDamageTypes defaults, int count) {
		this.defaults = defaults;
		this.component = defaults.encode();
		this.count = count;
	}

	WeaponDamageTypes types(ItemStack stack) {
		var type = EquipmentComponents.CHANNELS.get();
		var data = stack.get(type);
		// 早期独立栈沿用武器定义，显式移除组件的栈失去使用资格。
		if (data == null) return stack.hasNonDefault(type) ? null : defaults;
		return data == component ? defaults : WeaponDamageTypes.decode(data);
	}

	record Plan(List<Channel> channels, float first, List<Float> later) {
		static final Plan EMPTY = new Plan(List.of(), 0, List.of());

		Plan {
			channels = List.copyOf(channels);
			later = List.copyOf(later);
		}

		int hits() { return channels.size() * (1 + later.size()); }
		Map<Channel, Float> amounts() { return amounts(channels, first); }
		CombatHit prepare(LivingEntity target, LivingEntity owner) { return CombatResources.prepare(target, owner, amounts()); }

		static Map<Channel, Float> amounts(List<Channel> channels, float amount) {
			if (channels.size() == 1) return Map.of(channels.getFirst(), amount);
			var result = new LinkedHashMap<Channel, Float>();
			for (var channel : channels) result.put(channel, amount);
			return Collections.unmodifiableMap(result);
		}
	}

	Plan roll(LivingEntity owner, float base) {
		return roll(owner, owner.getMainHandItem(), base);
	}

	boolean indiscriminate(float ratio) {
		return this == CRIMSON && ratio < 0.5F || this == COBALT && ratio <= 0.5F;
	}

	Plan roll(LivingEntity owner, ItemStack stack, float base) {
		float ratio = switch (this) {
			case STAR -> CombatResources.fraction(owner, Resource.SPIRIT);
			case CRIMSON, COBALT -> owner.getHealth() / owner.getMaxHealth();
			default -> 0;
		};
		return roll(owner.getRandom(), base, ratio, types(stack));
	}

	Plan roll(RandomSource random, float base, float ratio) {
		return roll(random, base, ratio, defaults);
	}

	private Plan roll(RandomSource random, float base, float ratio, WeaponDamageTypes types) {
		if (base <= 0 || types == null) return Plan.EMPTY;
		var channels = types.select(random);
		return switch (this) {
			case STAR -> {
				int hits = ratio < 0.3F ? 1 : ratio < 0.6F ? 2 : 3;
				float first = random.nextFloat() * 4 + 8;
				var later = new ArrayList<Float>();
				if (hits >= 2) later.add(random.nextFloat() * 2 + 9);
				if (hits == 3) later.add(random.nextFloat() * 5 + 11);
				yield new Plan(channels, first, later);
			}
			case TEARS -> {
				if (random.nextFloat() >= 0.3F) yield new Plan(channels, base, List.of());
				float first = 1 + random.nextFloat();
				var later = new ArrayList<Float>();
				for (int hit = 1; hit < 9; hit++) later.add(1 + random.nextFloat());
				later.add(9 + 3 * random.nextFloat());
				yield new Plan(channels, first, later);
			}
			case DISCORD -> random.nextFloat() < 0.1F
					? new Plan(channels, 2.5F, List.of(2.5F, 2.5F, 2.5F, 9 + random.nextFloat() * 3)) : new Plan(channels, base, List.of());
			case MOONLIGHT -> random.nextFloat() < 0.15F
					? new Plan(List.of(Channel.EROSION), 5.5F, List.of(5.5F, 10F)) : new Plan(channels, base, List.of());
			case SMILE -> random.nextFloat() < 0.3F
					? new Plan(channels, 35 + random.nextFloat() * 10, Collections.nCopies(5, 4F)) : new Plan(channels, base, List.of());
			case CRIMSON, COBALT -> new Plan(channels, indiscriminate(ratio) ? base * 1.5F : base, List.of());
			default -> new Plan(channels, base, Collections.nCopies(count - 1, base));
		};
	}
}
