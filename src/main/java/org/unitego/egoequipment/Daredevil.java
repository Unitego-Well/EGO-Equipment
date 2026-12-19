package org.unitego.egoequipment;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.combat.ResourceDamageEvent.Resource;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.List;

/// 时间均为原动画刻。每个窗口独立限制成功命中的目标数。
enum Daredevil {
	OPENING("attack", 0, new Window(4, 6, 5, 5)),
	SECOND("attack1", 1, new Window(6, 8, 5, 5)),
	THIRD("attack2", 2, new Window(6, 9, 10, 5), new Window(16, 18, 10, 5)),
	FOURTH("attack3", 3, new Window(9, 13, 5, 5)),
	FIFTH("attack4", 4, new Window(6, 12, 5, 5)),
	SPECIAL("special_attack", 0, new Window(14, 23, 10, 10), new Window(26, 37, 5, 3));

	static final Identifier PRIMARY = Identifier.parse("lobecorp:equipment/life_for_a_daredevil");
	static final Identifier SECONDARY = Identifier.parse("lobecorp:equipment/life_for_a_daredevil_special");
	private static final Identifier REINFORCEMENT_MODIFIER = Identifier.parse("lobecorp:equipment.ego_reinforcement");
	static final ResourceKey<DamageType> SOUL_COMPENSATION = ResourceKey.create(Registries.DAMAGE_TYPE,
			Identifier.parse("lobecorp:soul_compensation"));
	static final int HOLD_TIMEOUT = 40;
	static final int CONTINUATION = 10;
	static final int COOLDOWN = 40;
	final String clip;
	final int stage;
	final List<Window> windows;

	record Window(int begin, int end, int samples, int maximum) {
		boolean crossed(double previous, double current) {
			return current >= begin && previous < end;
		}
	}

	Daredevil(String clip, int stage, Window... windows) {
		this.clip = clip;
		this.stage = stage;
		this.windows = List.of(windows);
	}

	Identifier skill() { return this == SPECIAL ? SECONDARY : PRIMARY; }

	// ConfiguredSkill 将同一武器的相同技能映射到同一冷却，换栈也不能重置。
	Identifier cooldown(ItemStack stack) {
		var skill = skill();
		var scope = BuiltInRegistries.ITEM.getKey(stack.getItem());
		var fallback = Identifier.fromNamespaceAndPath(scope.getNamespace(),
				"item/" + scope.getPath() + "/skill/" + skill.getNamespace() + "/" + skill.getPath());
		var entries = stack.get(EquipmentComponents.SKILLS.get());
		if (entries == null) return fallback;
		var tag = entries.copyTag();
		var slot = this == SPECIAL ? "lobecorp:secondary" : "lobecorp:primary";
		for (var group : List.of("innate", "regular")) {
			var list = tag.getListOrEmpty(group);
			for (int index = 0; index < list.size(); index++) {
				var entry = list.getCompoundOrEmpty(index);
				if (!slot.equals(entry.getStringOr("id", ""))) continue;
				if (!skill.toString().equals(entry.getStringOr("logic", ""))) return null;
				return entry.contains("cooldown_group") ? Identifier.tryParse(entry.getStringOr("cooldown_group", "")) : fallback;
			}
		}
		return null;
	}

	int fade(double speed) { return (int) Math.ceil((this == OPENING ? 1 : 3) / speed); }

	int activation(double speed) {
		if (this == SPECIAL) return (int) Math.ceil(1 / speed);
		return Math.max(1, fade(speed) + (int) Math.ceil(windows.getFirst().begin / speed) - 1);
	}

	int recoveryStart(double speed) {
		if (this == SPECIAL) return activation(speed) + fade(speed) + (int) Math.ceil(40 / speed) - 1;
		return fade(speed) + (int) Math.ceil(windows.getLast().end / speed);
	}

	int duration(double speed) {
		return recoveryStart(speed) + (int) Math.ceil((this == SPECIAL ? 1 : 4) / speed);
	}

	record Approach(int slot, Vec3 movement) implements CustomPacketPayload {
		static final Type<Approach> TYPE = new Type<>(Identifier.parse("ego_equipment:daredevil_approach"));
		static final StreamCodec<RegistryFriendlyByteBuf, Approach> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Approach::slot, Vec3.STREAM_CODEC, Approach::movement, Approach::new);
		@Override public Type<Approach> type() { return TYPE; }

		void apply(Player player) {
			if (player.isAlive() && !player.isPassenger() && !player.isSpectator()
					&& player.getInventory().getSelectedSlot() == slot && Combo.daredevil(player.getMainHandItem())) {
				player.move(MoverType.SELF, movement);
			}
		}
	}

	static boolean accepts(ServerPlayer player, LivingEntity target) {
		return target.level() == player.level() && target.isAttackable() && target.attackable()
				&& !(target instanceof Player other && other.isCreative());
	}

	static void approach(ServerPlayer player, Vec3 forward) {
		if (!player.onGround() || player.isPassenger()) return;
		var level = player.level();
		var relations = CombatRelations.get(level.getServer());
		double bestDot = Math.cos(Math.toRadians(45));
		double bestGap = 0;
		Vec3 direction = null;
		for (var target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(3))) {
			if (!Combo.validTarget(player, target, relations) || !accepts(player, target) || target.getVehicle() == player) continue;
			var offset = target.position().subtract(player.position()).multiply(1, 0, 1);
			double distance = offset.length();
			double gap = distance - (player.getBbWidth() + target.getBbWidth()) * 0.5;
			if (distance > 3 || gap <= 0.05) continue;
			double dot = offset.dot(forward) / distance;
			if (dot < bestDot || !player.hasLineOfSight(target)) continue;
			bestDot = dot;
			bestGap = gap;
			direction = offset.normalize();
		}
		if (direction == null) return;
		double reference = Math.max(1e-4, player.getAttributeValue(Attributes.MOVEMENT_SPEED));
		double ratio = Math.clamp(player.getDeltaMovement().horizontalDistance() / reference, 1, 2.5);
		double travel = Math.min(bestGap - 0.05, 1.1 * ratio);
		if (travel > 1e-4) PacketDistributor.sendToPlayer(player,
				new Approach(player.getInventory().getSelectedSlot(), direction.scale(travel)));
	}

	private static int reinforcement(ItemStack source) {
		var rank = source.get(EquipmentComponents.REINFORCEMENT.get());
		if (rank != null) return rank;
		// 旧栈可能只保存了攻击修饰器。
		var modifiers = source.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		for (var entry : modifiers.modifiers()) {
			if (entry.matches(Attributes.ATTACK_DAMAGE, REINFORCEMENT_MODIFIER)) return (int) entry.modifier().amount();
		}
		return 0;
	}

	static boolean hit(ServerPlayer player, ItemStack source, LivingEntity target) {
		var weapon = (Weapons.Weapon) source.getItem();
		var attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
		float base = attack == null ? weapon.damage : (float) attack.getValue();
		if (attack == null || !attack.hasModifier(REINFORCEMENT_MODIFIER)) base += reinforcement(source);
		float amount = EquipmentDamageEvent.apply(player, source, base);
		if (amount <= 0) return false;
		var plan = weapon.pattern.roll(player, source, amount);
		float soul = CombatResources.balance(target, Resource.SOUL);
		float shield = CombatShields.remaining(target, Channel.THE_SOUL);
		float health = plan.resolve(target, player);
		boolean hurt = health > 0 && CombatShields.hurtResolved(player.level(), target,
				player.damageSources().source(SOUL_COMPENSATION, player, player), health);
		return hurt || CombatResources.balance(target, Resource.SOUL) != soul
				|| CombatShields.remaining(target, Channel.THE_SOUL) < shield;
	}
}
