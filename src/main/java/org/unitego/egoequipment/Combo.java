package org.unitego.egoequipment;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.joml.Quaternionf;
import org.unitego.seedoflight.api.combat.ResourceBreaks;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.EntitySkillCooldownClock;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.hitbox.HitboxSweep;
import org.unitego.seedoflight.api.transform.LcTransform;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

final class Combo {
	static final AttributeModifier MOVEMENT = new AttributeModifier(Identifier.parse("lobecorp:melee_movement"),
			-0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	static final int CHARGE_TICKS = 10;
	static final int GUARD_TICKS = 20;
	static final int PRESS_TIMEOUT = 200;
	static final int BUFFER_TICKS = 5;
	private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "ego_equipment");
	static final DeferredHolder<AttachmentType<?>, AttachmentType<Combo>> STATE = TYPES.register("combo", () -> AttachmentType.builder(Combo::new).build());
	static final DeferredHolder<AttachmentType<?>, AttachmentType<Shooting>> SHOOTING = TYPES.register("shooting",
			() -> AttachmentType.builder(Shooting::new).build());
	static final DeferredHolder<AttachmentType<?>, AttachmentType<ShootingMotion>> AIM = TYPES.register("shooting_motion", ShootingMotion::type);
	static final DeferredHolder<AttachmentType<?>, AttachmentType<WeaponMotion>> VISUAL = TYPES.register("weapon_motion", WeaponMotion::type);
	private final Map<UUID, Contact> struck = new HashMap<>();
	private ItemStack source;
	private CustomData installedSkills;
	private ComboSkills.Binding binding;
	private ComboSkills.Binding pending;
	private long castAt;
	private HumanoidArm arm;
	private ServerLevel level;
	private int slot;
	private long swingUntil;
	private long pressed = -1;
	private long lastPress = -1;
	private long started;
	private long guardUntil;
	private boolean counter;
	private Motion motion;
	private WeaponClips.Library clips;
	private boolean recovering;
	private boolean held;
	private long bufferedUntil;
	private Motion continuation;
	private long recoveryUntil;
	private long continueUntil;
	private boolean fired;
	private boolean displayed;
	private float yaw;
	private float pitch;
	private float amount;
	private double rate;
	private WeaponSkillEvent.Use use;
	private Daredevil.Window window;
	private boolean casting;
	private boolean activated;
	private long lastAdvance;
	private long heldAt;
	private Vec3 bufferedForward;
	private boolean rootMoving;

	record Miss(int slot) implements CustomPacketPayload {
		static final Type<Miss> TYPE = new Type<>(Identifier.parse("ego_equipment:melee_miss"));
		static final StreamCodec<RegistryFriendlyByteBuf, Miss> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Miss::slot, Miss::new);
		@Override public Type<Miss> type() { return TYPE; }

		void accept(ServerPlayer player) {
			var stack = player.getMainHandItem();
			if (slot == player.getInventory().getSelectedSlot() && stack.getItem() instanceof Weapons.Weapon weapon
					&& weapon.nativeMelee && weapon.allowed(player, stack)) swing(player);
		}
	}

	record Edge(int slot, boolean press) implements CustomPacketPayload {
		static final Type<Edge> TYPE = new Type<>(Identifier.parse("ego_equipment:combo"));
		static final StreamCodec<RegistryFriendlyByteBuf, Edge> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Edge::slot, ByteBufCodecs.BOOL, Edge::press, Edge::new);
		@Override public Type<Edge> type() { return TYPE; }

		void accept(ServerPlayer player) {
			var stack = player.getMainHandItem();
			if (slot != player.getInventory().getSelectedSlot() || !handles(stack) || !canAct(player)
					|| !((Weapons.Weapon) stack.getItem()).allowed(player, stack)) return;
			if (press && daredevil(stack) && player.getCooldowns().isOnCooldown(stack)) return;
			var current = press ? state(player) : player.getExistingDataOrNull(STATE);
			if (current != null && current.source == stack && current.bound(player)) current.input(player, press);
		}
	}

	record Hold(int slot) implements CustomPacketPayload {
		static final Type<Hold> TYPE = new Type<>(Identifier.parse("ego_equipment:combo_hold"));
		static final StreamCodec<RegistryFriendlyByteBuf, Hold> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Hold::slot, Hold::new);
		@Override public Type<Hold> type() { return TYPE; }

		void accept(ServerPlayer player) {
			var current = player.getExistingDataOrNull(STATE);
			if (current == null || !current.held || current.slot != slot || !daredevil(current.source)
					|| !current.bound(player) || !canAct(player)) return;
			long now = current.level.getGameTime();
			if (now - current.heldAt <= Daredevil.HOLD_TIMEOUT) current.heldAt = now;
		}
	}

	enum Motion {
		LIGHT(7 / 1.2, 11 / 1.2, 10, 1), SECOND(7 / 1.2, 10, 10, 1), THIRD(5, 10, 10, 1), HEAVY(0, 2.5, 2.5, 2),
		PUSH(0, 1, 20 / 3.0, 0.25F), COUNTER(13 / 1.8, 10, 10, 2.5F), FOLLOW(10, 15, 15, 1),
		STAFF(11, 14, 18, 1), RETURN(5, 12, 21, 1), SPECIAL(29 / 2.4, 60 / 2.4, 180 / 2.4, 1),
		BLADE(Daredevil.OPENING), BLADE_SECOND(Daredevil.SECOND), BLADE_THIRD(Daredevil.THIRD),
		BLADE_FOURTH(Daredevil.FOURTH), BLADE_FIFTH(Daredevil.FIFTH), BLADE_SPECIAL(Daredevil.SPECIAL);
		final double begin;
		final double end;
		final double length;
		final float power;
		final Daredevil blade;

		Motion(double begin, double end, double length, float power) {
			this.begin = begin;
			this.end = end;
			this.length = length;
			this.power = power;
			this.blade = null;
		}

		Motion(Daredevil blade) {
			this.blade = blade;
			begin = blade.windows.getFirst().begin();
			end = blade.windows.getLast().end();
			length = blade.duration(1);
			power = 1;
		}

		Motion next() {
			return switch (this) {
				case LIGHT, HEAVY -> SECOND;
				case SECOND, FOLLOW -> THIRD;
				case COUNTER -> FOLLOW;
				case STAFF -> RETURN;
				case BLADE -> BLADE_SECOND;
				case BLADE_SECOND -> BLADE_THIRD;
				case BLADE_THIRD -> BLADE_FOURTH;
				case BLADE_FOURTH -> BLADE_FIFTH;
				default -> null;
			};
		}

		boolean ordinaryRecovery(double elapsed) {
			return this == STAFF && elapsed >= end || this == SPECIAL && elapsed >= 159 / 2.4;
		}

		long duration(double speed) {
			if (blade != null) return blade.duration(speed);
			// The first staff strike starts its four-tick fade after the final sweep.
			if (this == STAFF) return (long) Math.ceil(end / speed) + (long) Math.ceil((length - end) / speed);
			return (long) Math.ceil(length / speed);
		}
	}

	record Contact(int count, long tick) {
		boolean accepts(Motion action, long now, double speed) {
			return action == Motion.SPECIAL && count < 5 && now - tick >= Math.max(1, (int) (2 / speed));
		}
	}

	static void init(IEventBus bus) {
		TYPES.register(bus);
		bus.addListener((RegisterPayloadHandlersEvent event) -> {
			var registrar = event.registrar("1");
			registrar.playToClient(Slash.TYPE, Slash.CODEC);
			registrar.playToClient(Daredevil.Approach.TYPE, Daredevil.Approach.CODEC);
			registrar.playToClient(MagicBulletCutPayload.TYPE, MagicBulletCutPayload.CODEC);
			registrar.playToServer(Edge.TYPE, Edge.CODEC, (edge, context) -> {
				if (context.player() instanceof ServerPlayer player) edge.accept(player);
			});
			registrar.playToServer(Hold.TYPE, Hold.CODEC, (hold, context) -> {
				if (context.player() instanceof ServerPlayer player) hold.accept(player);
			});
			registrar.playToServer(Miss.TYPE, Miss.CODEC, (miss, context) -> {
				if (context.player() instanceof ServerPlayer player) miss.accept(player);
			});
			registrar.playToServer(Shooting.Trigger.TYPE, Shooting.Trigger.CODEC, (trigger, context) -> {
				if (context.player() instanceof ServerPlayer player) trigger.accept(player);
			});
		});
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (AttackEntityEvent event) -> {
			var player = event.getEntity();
			var hand = Shooting.attackHand(player);
			if (hand != null && !player.isSpectator()) {
				event.setCanceled(true);
				if (player instanceof ServerPlayer actor) Shooting.attack(actor, hand, false);
				return;
			}
			var stack = player.getMainHandItem();
			if (!(stack.getItem() instanceof Weapons.EgoWeapon weapon)) return;
			if (handles(stack) || !weapon.allowed(player, stack)) event.setCanceled(true);
			else if (!event.isCanceled() && weapon instanceof Weapons.Weapon melee && melee.nativeMelee && player instanceof ServerPlayer actor) {
				if (melee.pattern == AttackPattern.GOLD && canAct(actor)) EquipmentEffects.goldRush(actor);
				swing(actor);
			}
		});
		NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock event) -> {
			var player = event.getEntity();
			if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.ABORT || player.isSpectator()) return;
			var stack = player.getMainHandItem();
			var hand = Shooting.attackHand(player);
			if (hand != null || handles(stack)) event.setCanceled(true);
			if (hand != null && event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START
					&& player instanceof ServerPlayer actor) Shooting.attack(actor, hand, false);
		});
		NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event) -> {
			if (!(event.getEntity() instanceof ServerPlayer player)) return;
			Shooting.tick(player);
			var combo = player.getExistingDataOrNull(STATE);
			if (combo == null) return;
			if (!canAct(player) || !combo.checkSource(player)) clear(player);
			else combo.advance(player);
		});
		NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) -> {
			if (!(event.getEntity() instanceof ServerPlayer player)) return;
			Shooting.leave(player, event.getLevel());
			var combo = player.getExistingDataOrNull(STATE);
			if (combo != null && combo.level == event.getLevel()) clear(player);
		});
	}

	private static boolean canAct(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !ResourceBreaks.preventsCombat(player);
	}

	private static void swing(ServerPlayer player) {
		if (!canAct(player)) return;
		var combo = state(player);
		combo.swingUntil = combo.level.getGameTime() + Math.max(1, player.getCurrentSwingDuration());
		slow(player, true);
	}

	private static void slow(ServerPlayer player, boolean active) {
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null || speed.hasModifier(MOVEMENT.id()) == active) return;
		if (active) speed.addTransientModifier(MOVEMENT);
		else speed.removeModifier(MOVEMENT.id());
	}

	private static void clear(ServerPlayer player) {
		var state = player.removeData(STATE);
		if (state == null) return;
		if (player.getExistingDataOrNull(VISUAL) != null) player.removeData(VISUAL);
		slow(player, false);
		if (state.guardUntil > 0 && player.getUseItem() == state.source) player.stopUsingItem();
		if (state.use != null) {
			state.stopRoot(player);
			state.notifySkill(WeaponSkillEvent.Phase.CANCELLED);
		}
	}

	static boolean handles(ItemStack stack) {
		return handlesUse(stack) || ParadiseSpike.handles(stack);
	}

	static boolean handlesUse(ItemStack stack) {
		return stack.getItem() instanceof Weapons.Weapon weapon && ComboSkills.of(weapon.skill) != null;
	}

	static boolean daredevil(ItemStack stack) {
		return stack.getItem() instanceof Weapons.Weapon weapon && weapon.skill == Skills.DAREDEVIL;
	}

	static boolean locksWeapon(Player player, ItemStack stack) {
		var combo = player.getExistingDataOrNull(STATE);
		return combo != null && combo.source == stack && combo.use != null && !combo.recovering;
	}

	private boolean checkSource(ServerPlayer player) {
		var inventory = player.getInventory();
		if (use != null && !recovering && level == player.level() && arm == player.getMainArm()
				&& inventory.getSelectedSlot() != slot && inventory.getItem(slot) == source && !source.isEmpty()
				&& ((Weapons.Weapon) source.getItem()).allowed(player, source)) {
			inventory.setSelectedSlot(slot);
			player.connection.send(new ClientboundSetHeldSlotPacket(slot));
		}
		return bound(player);
	}

	private boolean bound(ServerPlayer player) {
		return level == player.level() && arm == player.getMainArm() && source == player.getMainHandItem()
				&& slot == player.getInventory().getSelectedSlot() && !source.isEmpty()
				&& (!handlesUse(source) || installedSkills == source.get(EquipmentComponents.SKILLS.get()))
				&& source.getItem() instanceof Weapons.Weapon weapon && weapon.allowed(player, source);
	}

	private static Combo state(ServerPlayer player) {
		var state = player.getExistingDataOrNull(STATE);
		if (state != null && state.bound(player)) return state;
		if (state != null) clear(player);
		var next = new Combo();
		next.source = player.getMainHandItem();
		if (handlesUse(next.source)) next.installedSkills = next.source.get(EquipmentComponents.SKILLS.get());
		next.arm = player.getMainArm();
		next.slot = player.getInventory().getSelectedSlot();
		next.level = player.level();
		player.setData(STATE, next);
		return next;
	}

	private void guard(ServerPlayer player) {
		motion = null;
		continuation = null;
		held = false;
		recovering = false;
		bufferedUntil = 0;
		pressed = -1;
		counter = false;
		guardUntil = level.getGameTime() + GUARD_TICKS;
		slow(player, true);
		WeaponMotion.start(player, Optional.empty(), 1, false);
	}

	static void stopGuard(ServerPlayer player, ItemStack stack) {
		var state = player.getExistingDataOrNull(STATE);
		if (state == null || state.source != stack || state.guardUntil == 0) return;
		state.guardUntil = 0;
		clear(player);
	}

	static void block(ServerPlayer player, LivingIncomingDamageEvent event) {
		var state = player.getExistingDataOrNull(STATE);
		if (state == null || state.guardUntil == 0 || !state.bound(player) || !canAct(player)
				|| !player.isUsingItem() || player.getUseItem() != state.source) return;
		long remaining = state.guardUntil - state.level.getGameTime();
		var source = event.getSource();
		if (remaining <= 0 || remaining > GUARD_TICKS || event.isCanceled() || event.getAmount() <= 0
				|| source.is(DamageTypeTags.BYPASSES_SHIELD)
				|| source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getPierceLevel() > 0) return;
		var position = source.getSourcePosition();
		if (position == null) return;
		var direction = position.subtract(player.position()).multiply(1, 0, 1).normalize();
		double dot = Vec3.directionFromRotation(0, player.getYHeadRot()).dot(direction);
		var shield = Items.SHIELD.getDefaultInstance().get(DataComponents.BLOCKS_ATTACKS);
		if (shield == null || shield.resolveBlockedDamage(source, event.getAmount(), Math.acos(Mth.clamp(dot, -1.0, 1.0))) <= 0) return;
		state.counter = true;
		event.setAmount(event.getAmount() * 0.5F);
	}

	static boolean use(ServerPlayer player) {
		var stack = player.getMainHandItem();
		if (!handlesUse(stack) || !canAct(player)) return false;
		var current = state(player);
		return current.source == stack && current.bound(player) && current.press(player, ComboSkills.Input.USE);
	}

	private double attackRate(ServerPlayer player) {
		var weapon = (Weapons.Weapon) source.getItem();
		return Math.max(0.05, player.getAttributeValue(Attributes.ATTACK_SPEED) / weapon.speed);
	}

	private void input(ServerPlayer player, boolean press) {
		long now = level.getGameTime();
		if (ParadiseSpike.handles(source)) {
			if (press && lastPress != now && !player.getCooldowns().isOnCooldown(source)) {
				lastPress = now;
				ParadiseSpike.fire(player, source);
			}
			return;
		}
		if (casting) return;
		if (press) {
			if (lastPress == now || pressed >= 0 || daredevil(source) && held) return;
			lastPress = now;
			press(player, ComboSkills.Input.ATTACK);
		} else if (daredevil(source)) {
			held = false;
		} else if (pressed >= 0) {
			// 松开只控制已起手的蓄力，不复查或重复登记该次冷却。
			if (now - pressed >= PRESS_TIMEOUT) clear(player);
			else begin(player, (now - pressed) * rate >= CHARGE_TICKS ? Motion.HEAVY : Motion.LIGHT);
		} else if (held && motion != Motion.COUNTER) {
			held = false;
			bufferedUntil = now + pending.buffer();
		}
	}

	private ComboSkills.Active active(long now) {
		if (binding == null || motion == null && pressed < 0 && guardUntil == 0) return null;
		String window = recovering ? "RECOVERY" : use != null && !activated ? "WINDUP" : "ACTIVE";
		return new ComboSkills.Active(binding.entry(), window, now - castAt);
	}

	private boolean press(ServerPlayer player, ComboSkills.Input input) {
		if (casting) return false;
		var family = ComboSkills.of(((Weapons.Weapon) source.getItem()).skill);
		long now = level.getGameTime();
		var selected = family.resolve(source, player, input, active(now));
		if (selected == null) return reject(player);
		if (selected.logic().equals(family.secondary)) {
			if (family == ComboSkills.MIMICRY) {
				if (guardUntil > now) return false;
				return cast(player, selected, null, null);
			}
			if (motion != null && !recovering) return false;
			return cast(player, selected, family == ComboSkills.STAFF ? Motion.SPECIAL : Motion.BLADE_SPECIAL, null);
		}
		if (pressed >= 0) return false;
		if (guardUntil != 0) {
			if (guardUntil <= now || !player.isUsingItem() || player.getUseItem() != source) return false;
			return cast(player, selected, counter ? Motion.COUNTER : Motion.PUSH, null);
		}
		boolean blade = family == ComboSkills.BLADE;
		boolean attack = input == ComboSkills.Input.ATTACK;
		var forward = blade && attack && player.getLastClientInput().forward()
				? Vec3.directionFromRotation(0, player.getYRot()) : null;
		if (blade && attack) {
			held = true;
			heldAt = now;
		}
		if (motion != null && !recovering) {
			if (blade && now < bufferedUntil) return true;
			pending = selected;
			if (blade || motion == Motion.STAFF) {
				bufferedUntil = now + selected.buffer();
				bufferedForward = forward;
			} else if (motion.next() != null) held = true;
			return true;
		}
		var next = motion == null ? continuation : motion.next();
		if (motion == null && now >= continueUntil) next = null;
		if (next == null) {
			next = switch (family) {
				case BLADE -> Motion.BLADE;
				case STAFF -> Motion.STAFF;
				case MIMICRY -> attack ? null : Motion.LIGHT;
			};
		}
		if (cast(player, selected, next, forward)) return true;
		if (blade) held = false;
		return false;
	}

	private boolean reject(ServerPlayer player) {
		if (player.getExistingDataOrNull(STATE) == this && motion == null && continuation == null
				&& guardUntil == 0 && pressed < 0) clear(player);
		return false;
	}

	private boolean ready(ServerPlayer player, ComboSkills.Binding selected) {
		if (player.getExistingDataOrNull(STATE) != this) return false;
		if (!bound(player) || !canAct(player)) {
			clear(player);
			return false;
		}
		return !player.getCooldowns().isOnCooldown(source) && EntitySkillCooldownClock.remaining(player, selected.group()) == 0;
	}

	private boolean cast(ServerPlayer player, ComboSkills.Binding selected, Motion next, Vec3 forward) {
		if (casting) return false;
		if (!ready(player, selected)) return reject(player);
		casting = true;
		try {
			var request = new WeaponSkillEvent.Use(player, source, selected.logic(), stage(next));
			var event = NeoForge.EVENT_BUS.post(new WeaponSkillEvent.Cast(request));
			if (!ready(player, selected) || event.isCanceled()) return reject(player);
			boolean defense = selected.logic().equals(ComboSkills.MIMICRY.secondary);
			if (defense) {
				player.startUsingItem(InteractionHand.MAIN_HAND);
				if (!player.isUsingItem() || player.getUseItem() != source) return reject(player);
			} else if (guardUntil != 0) {
				guardUntil = 0;
				player.stopUsingItem();
			} else if (use != null) finishBlade(player);
			if (!ready(player, selected)) {
				if (defense && player.getUseItem() == source) player.stopUsingItem();
				return reject(player);
			}
			binding = selected;
			pending = null;
			castAt = level.getGameTime();
			if (selected.ticks() > 0) EntitySkillCooldownClock.start(player, selected.group(), selected.ticks());
			if (defense) guard(player);
			else if (next == null) charge(player);
			else if (next.blade == null) begin(player, next);
			else {
				use = request;
				activated = false;
				window = null;
				begin(player, next);
				lastAdvance = started;
				notifySkill(WeaponSkillEvent.Phase.STARTED);
				if (forward != null && stillCasting(player)) Daredevil.approach(player, forward);
			}
			return true;
		} finally {
			casting = false;
		}
	}

	private static int stage(Motion next) {
		if (next == null) return 0;
		if (next.blade != null) return next.blade.stage;
		return switch (next) {
			case SECOND, RETURN -> 1;
			case THIRD -> 2;
			default -> 0;
		};
	}

	private void charge(ServerPlayer player) {
		continuation = null;
		pressed = castAt;
		rate = attackRate(player);
		slow(player, true);
		WeaponMotion.start(player, Optional.of(Motion.HEAVY), rate, true);
	}

	private void notifySkill(WeaponSkillEvent.Phase phase) {
		NeoForge.EVENT_BUS.post(new WeaponSkillEvent(use, phase));
	}

	private void begin(ServerPlayer player, Motion next) {
		clips = WeaponClips.server(level);
		motion = next;
		recovering = false;
		continuation = null;
		pressed = -1;
		if (next.blade == null) held = false;
		bufferedUntil = 0;
		struck.clear();
		started = level.getGameTime();
		fired = false;
		displayed = false;
		yaw = player.getYRot();
		pitch = player.getXRot();
		var weapon = (Weapons.Weapon) source.getItem();
		if (next != Motion.HEAVY) rate = attackRate(player);
		slow(player, true);
		WeaponMotion.start(player, Optional.of(next), rate, false);
		if (next.blade != null) return;
		float base = weapon.damage + source.getOrDefault(EquipmentComponents.REINFORCEMENT.get(), 0);
		amount = EquipmentDamageEvent.apply(player, source, base * next.power);
		if (next == Motion.PUSH) contact(player, started);
	}

	private void advance(ServerPlayer player) {
		long now = level.getGameTime();
		if (use != null) {
			advanceBlade(player, now);
			return;
		}
		if (motion == null) {
			if (lastPress == now && ParadiseSpike.handles(source)) return;
			if (swingUntil > now || pressed >= 0 && now - pressed < PRESS_TIMEOUT) return;
			if (guardUntil > now && player.isUsingItem() && player.getUseItem() == source) return;
			if (continuation != null) {
				if (now < recoveryUntil && moving(player)) {
					continueUntil -= recoveryUntil - now;
					recoveryUntil = now;
				}
				if (now < continueUntil) return;
			}
			clear(player);
			return;
		}
		double elapsed = (now - started) * rate;
		if (!fired && (motion == Motion.STAFF || motion == Motion.RETURN || motion == Motion.SPECIAL)
				&& elapsed >= (motion == Motion.SPECIAL ? 121 / 2.4 : 8)) {
			fired = true;
			Skills.stars(player, source, motion == Motion.SPECIAL);
		}
		if (motion != Motion.PUSH && elapsed >= motion.begin && elapsed - rate < motion.end) contact(player, now);
		// Accept replacements only after processing the final sweep of the current strike.
		recovering = motion.ordinaryRecovery(elapsed);
		boolean queued = held || now < bufferedUntil;
		if (now - started < motion.duration(rate) && !(recovering && (queued || moving(player)))) return;
		if (queued && motion.next() != null) {
			if (motion == Motion.COUNTER) {
				begin(player, Motion.FOLLOW);
				return;
			}
			if (cast(player, pending, motion.next(), null) || player.getExistingDataOrNull(STATE) != this) return;
			held = false;
			bufferedUntil = 0;
		}
		if (motion.next() != null && motion != Motion.COUNTER) {
			// Mimicry releases the movement modifier as soon as ordinary recovery starts.
			continuation = motion.next();
			recoveryUntil = now + (motion == Motion.STAFF || moving(player) ? 0 : 2);
			continueUntil = recoveryUntil + (motion == Motion.STAFF ? 10 : 5);
			motion = null;
			player.removeData(VISUAL);
			slow(player, false);
		} else clear(player);
	}

	private void advanceBlade(ServerPlayer player, long now) {
		if (now <= lastAdvance || casting) return;
		var blade = motion.blade;
		var track = player.getExistingDataOrNull(VISUAL);
		if (track == null || track.action().orElse(null) != motion || track.started() != started) {
			clear(player);
			return;
		}
		long age = now - started;
		if (now - heldAt > Daredevil.HOLD_TIMEOUT) held = false;
		if (!activated && age >= blade.activation(rate)) {
			activated = true;
			notifySkill(WeaponSkillEvent.Phase.ACTIVATED);
			if (!stillCasting(player)) return;
		}
		if (!recovering) {
			double previous = track.animationTime(lastAdvance - started);
			double elapsed = track.animationTime(age);
			lastAdvance = now;
			player.yBodyRot = player.getYRot();
			if (elapsed > previous) moveRoot(player, track.rootDelta(previous, elapsed, clips));
			for (var strike : blade.windows) {
				if (!strike.crossed(previous, elapsed)) continue;
				if (window != strike) {
					window = strike;
					struck.clear();
					displayed = false;
				}
				if (struck.size() < strike.maximum()) contact(player, now, previous, elapsed);
				if (!stillCasting(player)) return;
			}
			if (age < blade.recoveryStart(rate)) return;
			recovering = true;
			stopRoot(player);
			notifySkill(WeaponSkillEvent.Phase.RECOVERY_STARTED);
			if (!stillCasting(player) || motion.blade != blade) return;
		}
		lastAdvance = now;
		if (held || now < bufferedUntil) {
			var next = motion.next();
			var forward = now < bufferedUntil ? bufferedForward : null;
			bufferedUntil = 0;
			bufferedForward = null;
			var selected = pending;
			if (selected == null) selected = ComboSkills.BLADE.resolve(source, player, ComboSkills.Input.ATTACK, active(now));
			if (selected != null && selected.logic().equals(Daredevil.PRIMARY)
					&& cast(player, selected, next == null ? Motion.BLADE : next, forward)) return;
			held = false;
			if (!stillCasting(player)) return;
		}
		if (age < motion.duration(rate) && !moving(player)) return;
		finishBlade(player);
		if (motion == null && continuation == null && player.getExistingDataOrNull(STATE) == this) clear(player);
	}

	private boolean stillCasting(ServerPlayer player) {
		if (player.getExistingDataOrNull(STATE) != this || use == null) return false;
		if (bound(player) && canAct(player)) return true;
		clear(player);
		return false;
	}

	private void finishBlade(ServerPlayer player) {
		var completed = use;
		use = null;
		continuation = motion.next();
		continueUntil = level.getGameTime() + Daredevil.CONTINUATION;
		motion = null;
		window = null;
		recovering = false;
		struck.clear();
		player.removeData(VISUAL);
		slow(player, false);
		NeoForge.EVENT_BUS.post(new WeaponSkillEvent(completed, WeaponSkillEvent.Phase.COMPLETED));
	}

	private void moveRoot(ServerPlayer player, Vec3 delta) {
		var velocity = delta.scale(player.getScale()).yRot((float) Math.toRadians(-player.yBodyRot));
		if (!rootMoving && velocity.horizontalDistanceSqr() == 0) return;
		player.setDeltaMovement(velocity.x, player.getDeltaMovement().y, velocity.z);
		player.hurtMarked = true;
		rootMoving = velocity.horizontalDistanceSqr() > 0;
	}

	private void stopRoot(ServerPlayer player) {
		if (rootMoving) moveRoot(player, Vec3.ZERO);
	}

	private static boolean moving(ServerPlayer player) {
		return player.getLastClientMoveIntent().horizontalDistanceSqr() > 0;
	}

	static boolean validTarget(ServerPlayer player, LivingEntity target, CombatRelations relations) {
		return validTarget(player, target, relations, false);
	}

	static boolean validTarget(ServerPlayer player, LivingEntity target, CombatRelations relations, boolean friendlyFire) {
		return target != player && target.isAlive() && !target.isSpectator()
				&& (!(target instanceof ServerPlayer other) || player.canHarmPlayer(other))
				&& (friendlyFire || !player.isAlliedTo(target) && !relations.allied(player.getUUID(), target.getUUID()));
	}

	private void contact(ServerPlayer player, long now) {
		double elapsed = (now - started) * rate;
		contact(player, now, elapsed - rate, elapsed);
	}

	private void contact(ServerPlayer player, long now, double from, double elapsed) {
		var origin = player.getEyePosition();
		if (!displayed) {
			displayed = true;
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new Slash(origin.add(0, -0.45, 0),
					motion == Motion.SPECIAL ? yaw : player.getYRot(), motion == Motion.SPECIAL ? pitch : player.getXRot(),
					motion == Motion.SECOND || motion == Motion.FOLLOW || motion == Motion.RETURN,
					motion == Motion.HEAVY || motion == Motion.COUNTER));
		}
		HitboxSweep sweep = null;
		var bounds = player.getBoundingBox().inflate(0.3);
		if (motion != Motion.PUSH) {
			var track = player.getExistingDataOrNull(VISUAL);
			if (track == null || track.action().orElse(null) != motion || track.started() != started) return;
			double scale = player.getScale();
			var root = new LcTransform(player.position(), new Quaternionf().rotationY((float) Math.toRadians(-player.yBodyRot)),
					new Vec3(scale, scale, scale));
			sweep = window == null ? track.sweep(elapsed, root, clips) : track.sweep(from, elapsed, root, window, clips);
			bounds = sweep.bounds();
		}
		var relations = CombatRelations.get(level.getServer());
		for (var target : level.getEntitiesOfClass(LivingEntity.class, bounds)) {
			var previous = struck.get(target.getUUID());
			if (previous != null && !previous.accepts(motion, now, rate)) continue;
			if (!validTarget(player, target, relations)) continue;
			if (sweep == null ? player.getLookAngle().dot(target.getBoundingBox().getCenter().subtract(origin).normalize()) < 0.3
					: sweep.contact(target.getBoundingBox()) == null) continue;
			if (!player.hasLineOfSight(target)) continue;
			if (window != null) {
				if (!Daredevil.accepts(player, target)) continue;
				if (Daredevil.hit(player, source, target)) struck.put(target.getUUID(), new Contact(1, now));
				if (struck.size() >= window.maximum() || !stillCasting(player)) return;
				continue;
			}
			struck.put(target.getUUID(), new Contact(previous == null ? 1 : previous.count + 1, now));
			float before = target.getHealth();
			if (amount > 0 && target.hurtServer(level, player.damageSources().playerAttack(player), amount)
					&& ((Weapons.Weapon) source.getItem()).skill == Skills.GUARD) player.heal(Math.max(0, before - target.getHealth()) * 0.25F);
		}
	}
}
