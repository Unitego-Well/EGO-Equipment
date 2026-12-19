package org.unitego.egoequipment;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

enum AttackPattern {
	NORMAL(Channel.PHYSICS, 1), WHITE(Channel.SPIRIT, 1), BLACK(Channel.EROSION, 1), PALE(Channel.THE_SOUL, 1),
	BURST(Channel.SPIRIT, 3), GRINDER(Channel.PHYSICS, 6), GAZE(Channel.PHYSICS, 9),
	DOUBLE(Channel.EROSION, 2), TRIPLE(Channel.PHYSICS, 3), JUSTITIA(Channel.THE_SOUL, 5),
	CENSORED(Channel.EROSION, 2), GOLD(Channel.PHYSICS, 3), PARADISE(Channel.THE_SOUL, 1), HUNTING(Channel.PHYSICS, 1),
	TEARS(Channel.SPIRIT, 1), DISCORD(Channel.EROSION, 1), MOONLIGHT(Channel.SPIRIT, 1), SMILE(Channel.EROSION, 1),
	STAR(Channel.SPIRIT, 1), LOVE(Channel.PHYSICS, 1), TWILIGHT(Channel.PHYSICS, 1),
	CRIMSON(Channel.PHYSICS, 1), COBALT(Channel.PHYSICS, 1), FROST(Channel.PHYSICS, 1),
	PLEASURE(Channel.EROSION, 1), ADORATION(Channel.PHYSICS, 1), MIMICRY(Channel.PHYSICS, 1);

	private static final List<Channel> COLORS = List.of(Channel.values());
	private final Channel channel;
	private final int count;

	AttackPattern(Channel channel, int count) {
		this.channel = channel;
		this.count = count;
	}

	record Plan(Map<Channel, Float> amounts, List<Float> later) {
		int hits() { return amounts.size() + later.size(); }
		float resolve(LivingEntity target, LivingEntity owner) { return CombatResources.resolve(target, owner, amounts); }
	}

	private static Plan single(Channel color, float amount, int hits) {
		return hits == 0 ? new Plan(Map.of(), List.of()) : new Plan(Map.of(color, amount), Collections.nCopies(hits - 1, amount));
	}

	Plan roll(LivingEntity owner, float base) {
		float ratio = switch (this) {
			case STAR -> CombatResources.fraction(owner, Resource.SPIRIT);
			case CRIMSON, COBALT -> owner.getHealth() / owner.getMaxHealth();
			default -> 0;
		};
		return roll(owner.getRandom(), base, ratio);
	}

	Plan roll(RandomSource random, float base, float ratio) {
		if (base <= 0) return single(channel, 0, 0);
		return switch (this) {
			case LOVE -> single(COLORS.get(random.nextInt(COLORS.size())), base, 1);
			case TWILIGHT -> new Plan(Map.of(Channel.PHYSICS, base, Channel.SPIRIT, base, Channel.EROSION, base, Channel.THE_SOUL, base), List.of());
			case STAR -> {
				int hits = ratio < 0.3F ? 1 : ratio < 0.6F ? 2 : 3;
				float first = random.nextFloat() * 4 + 8;
				var later = new ArrayList<Float>();
				if (hits >= 2) later.add(random.nextFloat() * 2 + 9);
				if (hits == 3) later.add(random.nextFloat() * 5 + 11);
				yield new Plan(Map.of(channel, first), List.copyOf(later));
			}
			case TEARS -> {
				if (random.nextFloat() >= 0.3F) yield single(channel, base, 1);
				float first = 1 + random.nextFloat();
				var later = new ArrayList<Float>();
				for (int hit = 1; hit < 9; hit++) later.add(1 + random.nextFloat());
				later.add(9 + 3 * random.nextFloat());
				yield new Plan(Map.of(channel, first), List.copyOf(later));
			}
			case DISCORD -> random.nextFloat() < 0.1F ? new Plan(Map.of(channel, 2.5F), List.of(2.5F, 2.5F, 2.5F, 9 + random.nextFloat() * 3)) : single(channel, base, 1);
			case MOONLIGHT -> random.nextFloat() < 0.15F ? new Plan(Map.of(Channel.EROSION, 5.5F), List.of(5.5F, 10F)) : single(channel, base, 1);
			case SMILE -> random.nextFloat() < 0.3F ? new Plan(Map.of(channel, 35 + random.nextFloat() * 10), Collections.nCopies(5, 4F)) : single(channel, base, 1);
			case CRIMSON -> single(channel, ratio < 0.5F ? base * 1.5F : base, 1);
			case COBALT -> single(channel, ratio <= 0.5F ? base * 1.5F : base, 1);
			default -> single(channel, base, count);
		};
	}
}
