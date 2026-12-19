package org.unitego.egoequipment;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.combat.ResourceBreaks;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

final class Shooting {
	// 魔弹等抬枪与开火片段播完，圣宣的逻辑窗口比原片段提前结束。
	private static final double MAGIC_RAISE = 0.9583 * 20;
	static final double MAGIC_FIRE = 0.4583 * 20;
	private static final double SOLEMN_RAISE = 0.41667 * 20 - 4;
	static final double SINGLE_FIRE = 0.5 * 20;
	static final double DOUBLE_VISUAL = 0.625 * 20;
	private static final double DOUBLE_FIRE = DOUBLE_VISUAL - 3;
	private static final int MAIN_SHOT_TICK = 2;

	private enum Phase { READY, FIRE, LOWER }

	private ServerLevel level;
	private InteractionHand hand;
	private HumanoidArm arm;
	private int slot;
	private ItemStack source;
	private ItemStack other;
	private UUID sourceId;
	private UUID otherId;
	private boolean aimed;
	private boolean magic;
	private ShootingMotion pose;
	private Phase phase = Phase.READY;
	private long readyAt;
	private long nextShot;
	private long secondAt = -1;
	private boolean released;

	record Trigger(int slot, boolean offhand, Item weapon, Optional<UUID> identity, boolean repeat) implements CustomPacketPayload {
		static final Type<Trigger> TYPE = new Type<>(Identifier.parse("ego_equipment:shoot"));
		static final StreamCodec<RegistryFriendlyByteBuf, Trigger> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Trigger::slot, ByteBufCodecs.BOOL, Trigger::offhand,
				ByteBufCodecs.registry(Registries.ITEM), Trigger::weapon,
				ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Trigger::identity,
				ByteBufCodecs.BOOL, Trigger::repeat, Trigger::new);
		@Override public Type<Trigger> type() { return TYPE; }

		static Trigger from(Player player, InteractionHand hand, boolean repeat) {
			var stack = player.getItemInHand(hand);
			return new Trigger(player.getInventory().getSelectedSlot(), hand == OFF_HAND, stack.getItem(),
					Optional.ofNullable(stack.get(EquipmentComponents.SOURCE.get())), repeat);
		}

		void accept(ServerPlayer player) {
			var hand = offhand ? OFF_HAND : MAIN_HAND;
			if (slot != player.getInventory().getSelectedSlot() || attackHand(player) != hand) return;
			var stack = player.getItemInHand(hand);
			if (stack.getItem() == weapon && identity.equals(Optional.ofNullable(stack.get(EquipmentComponents.SOURCE.get())))) {
				attack(player, hand, repeat);
			}
		}
	}

	static InteractionHand aimHand(Player player) {
		var main = player.getMainHandItem();
		if (main.getItem() instanceof Weapons.Weapon weapon && weapon.skill != null && weapon.skill.input() == Skills.Input.AIM) return MAIN_HAND;
		if (Combo.handles(main) || main.getItem() instanceof EgoCrossbowItem) return null;
		return solemn(player.getOffhandItem()) ? OFF_HAND : null;
	}

	static InteractionHand attackHand(Player player) {
		var aim = aimHand(player);
		if (aim == OFF_HAND && player.isUsingItem() && player.getUsedItemHand() == OFF_HAND) return OFF_HAND;
		if (player.getMainHandItem().getItem() instanceof Weapons.Weapon weapon && weapon.skill != null
				&& weapon.skill.input() == Skills.Input.SHOT) return MAIN_HAND;
		return aim;
	}

	private static boolean solemn(ItemStack stack) {
		return stack != null && stack.getItem() instanceof Weapons.Weapon weapon && weapon.skill != null && weapon.skill.dual();
	}

	private static boolean allowed(ServerPlayer player, ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof Weapons.Weapon weapon && weapon.allowed(player, stack)
				&& !player.getCooldowns().isOnCooldown(stack);
	}

	Shooting() {}

	private Shooting(ServerPlayer player, InteractionHand hand, ItemStack stack) {
		level = player.level();
		this.hand = hand;
		arm = player.getMainArm();
		slot = player.getInventory().getSelectedSlot();
		source = stack;
		var skill = ((Weapons.Weapon) stack.getItem()).skill;
		aimed = skill.input() == Skills.Input.AIM;
		magic = skill == Skills.MAGIC;
		var off = player.getOffhandItem();
		other = hand == MAIN_HAND && skill.dual() && solemn(off) && allowed(player, off) ? off : null;
		sourceId = source.get(EquipmentComponents.SOURCE.get());
		if (other != null) otherId = other.get(EquipmentComponents.SOURCE.get());
		if (aimed) {
			double rate = rate(player, hand);
			if (other != null) rate = Math.min(rate, rate(player, OFF_HAND));
			readyAt = level.getGameTime() + duration(magic ? MAGIC_RAISE : SOLEMN_RAISE, rate);
			pose = ShootingMotion.start(player, hand, source, other, rate);
		}
	}

	static InteractionResult aim(Player player, InteractionHand hand, ItemStack stack) {
		if (player.isUsingItem()) return InteractionResult.FAIL;
		if (player instanceof ServerPlayer server) {
			var current = server.getExistingDataOrNull(Combo.SHOOTING);
			if (current != null && current.valid(server)) {
				current.advance(server);
				if (current.phase == Phase.FIRE) return InteractionResult.FAIL;
			}
		}
		player.startUsingItem(hand);
		if (!player.isUsingItem() || player.getUsedItemHand() != hand || player.getUseItem() != stack) return InteractionResult.FAIL;
		if (player instanceof ServerPlayer server) {
			var state = new Shooting(server, hand, stack);
			server.setData(Combo.SHOOTING, state);
			server.setData(Combo.AIM, state.pose);
		}
		return InteractionResult.CONSUME;
	}

	private boolean valid(ServerPlayer player) {
		return level == player.level() && player.isAlive() && !player.isSpectator() && !ResourceBreaks.preventsCombat(player)
				&& arm == player.getMainArm() && slot == player.getInventory().getSelectedSlot()
				&& player.getItemInHand(hand) == source && allowed(player, source)
				&& Objects.equals(sourceId, source.get(EquipmentComponents.SOURCE.get()))
				&& (!aimed || aimHand(player) == hand)
				&& (other == null || player.getOffhandItem() == other && allowed(player, other)
				&& Objects.equals(otherId, other.get(EquipmentComponents.SOURCE.get())));
	}

	private boolean using(ServerPlayer player) {
		return player.isUsingItem() && player.getUsedItemHand() == hand && player.getUseItem() == source;
	}

	static void attack(ServerPlayer player, InteractionHand hand, boolean repeat) {
		var stack = player.getItemInHand(hand);
		if (!(stack.getItem() instanceof Weapons.Weapon weapon) || weapon.skill == null || weapon.skill.input() == Skills.Input.COMBO) return;
		var current = player.getExistingDataOrNull(Combo.SHOOTING);
		if (current != null && !current.valid(player)) {
			current.cancel(player);
			current = null;
		}
		if (weapon.skill.input() == Skills.Input.SHOT) {
			if (hand != MAIN_HAND || player.isUsingItem()) return;
			if (current == null || current.source != stack) {
				if (repeat || current != null && current.phase == Phase.FIRE) return;
				if (current != null) current.cancel(player);
				current = new Shooting(player, hand, stack);
				if (!current.valid(player)) return;
				player.setData(Combo.SHOOTING, current);
			}
		} else if (current == null || current.source != stack || !current.using(player)) return;
		current.advance(player);
		long now = current.level.getGameTime();
		if (current.phase != Phase.READY || current.released || now < current.readyAt || now < current.nextShot) return;
		current.fire(player, now);
	}

	private void fire(ServerPlayer player, long now) {
		nextShot = now + 1;
		if (aimed) {
			double rate = rate(player, hand);
			phase = Phase.FIRE;
			if (magic) {
				readyAt = now + duration(MAGIC_FIRE, rate);
				nextShot = now + Math.max(1, (int) (20 / speed(player, hand)));
			} else if (other == null) {
				readyAt = now + duration(SINGLE_FIRE, rate);
			} else {
				rate = (rate + rate(player, OFF_HAND)) / 2;
				secondAt = now + duration(MAIN_SHOT_TICK, rate);
				readyAt = now + duration(DOUBLE_FIRE, rate);
			}
			pose = pose.fire(now, rate);
			player.setData(Combo.AIM, pose);
		}
		shoot(player, other == null ? source : other);
	}

	private static void shoot(ServerPlayer player, ItemStack stack) {
		((Weapons.Weapon) stack.getItem()).shoot(player, stack);
	}

	static void release(ServerPlayer player, ItemStack stack) {
		var state = player.getExistingDataOrNull(Combo.SHOOTING);
		if (state == null || state.source != stack || state.released) return;
		state.released = true;
		tick(player);
	}

	static void tick(ServerPlayer player) {
		var state = player.getExistingDataOrNull(Combo.SHOOTING);
		if (state == null) return;
		if (!state.valid(player)) state.cancel(player);
		else state.advance(player);
	}

	static void leave(ServerPlayer player, Level level) {
		var state = player.getExistingDataOrNull(Combo.SHOOTING);
		if (state != null && state.level == level) state.cancel(player);
	}

	private void cancel(ServerPlayer player) {
		player.removeData(Combo.SHOOTING);
		if (aimed) player.removeData(Combo.AIM);
		if (aimed && using(player)) player.stopUsingItem();
	}

	private void advance(ServerPlayer player) {
		if (!aimed) return;
		long now = level.getGameTime();
		released |= !using(player);
		if (phase != Phase.LOWER) player.yBodyRot = player.getYRot();
		if (phase == Phase.FIRE) {
			if (secondAt >= 0 && now >= secondAt) {
				secondAt = -1;
				shoot(player, source);
			}
			if (now < readyAt) return;
			phase = Phase.READY;
		}
		if (phase == Phase.READY && released) {
			phase = Phase.LOWER;
			readyAt = now + lowerTicks(magic, other != null);
			pose = pose.lower(now);
			player.setData(Combo.AIM, pose);
		}
		if (phase == Phase.LOWER && (now >= readyAt || player.getLastClientMoveIntent().horizontalDistanceSqr() > 0)) {
			cancel(player);
		}
	}

	static int lowerTicks(boolean magic, boolean paired) {
		if (magic) return 7;
		return paired ? 14 : 16;
	}

	private static long duration(double ticks, double rate) {
		return (long) Math.ceil(ticks / rate);
	}

	private static double rate(ServerPlayer player, InteractionHand hand) {
		var weapon = (Weapons.Weapon) player.getItemInHand(hand).getItem();
		return speed(player, hand) / weapon.speed;
	}

	private static double speed(ServerPlayer player, InteractionHand hand) {
		if (hand == MAIN_HAND) return Math.max(0.05, player.getAttributeValue(Attributes.ATTACK_SPEED));
		// 独立版武器属性挂在主手槽。保留玩家和饰品修饰符，仅替换当前武器的贡献。
		var original = player.getAttribute(Attributes.ATTACK_SPEED);
		var speed = new AttributeInstance(Attributes.ATTACK_SPEED, ignored -> {});
		if (original != null) speed.replaceFrom(original);
		player.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.equals(Attributes.ATTACK_SPEED)) speed.removeModifier(modifier.id());
		});
		player.getOffhandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.equals(Attributes.ATTACK_SPEED)) speed.addTransientModifier(modifier);
		});
		return Math.max(0.05, speed.getValue());
	}
}
