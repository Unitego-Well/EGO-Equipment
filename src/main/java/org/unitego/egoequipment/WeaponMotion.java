package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.unitego.seedoflight.api.animation.PlayerClips;
import org.unitego.seedoflight.api.hitbox.BoxSize;
import org.unitego.seedoflight.api.hitbox.HitboxGeometry.Pose;
import org.unitego.seedoflight.api.hitbox.HitboxSweep;
import org.unitego.seedoflight.api.transform.LcTransform;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

record WeaponMotion(long stack, long started, double speed, Optional<Combo.Motion> action, boolean left, boolean charging) {
	private static final BoxSize BLADE = new BoxSize(0.7, 0.7, 2.2);
	private static final BoxSize STAFF = new BoxSize(1.2, 1.2, 1.2);
	private static final double HEAVY_START = 21 / 24.0;
	private static final StreamCodec<ByteBuf, Combo.Motion> ACTION = ByteBufCodecs.STRING_UTF8.map(Combo.Motion::valueOf, Combo.Motion::name);
	private static final StreamCodec<ByteBuf, WeaponMotion> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, WeaponMotion::stack, ByteBufCodecs.VAR_LONG, WeaponMotion::started,
			ByteBufCodecs.DOUBLE, WeaponMotion::speed, ByteBufCodecs.optional(ACTION), WeaponMotion::action,
			ByteBufCodecs.BOOL, WeaponMotion::left, ByteBufCodecs.BOOL, WeaponMotion::charging, WeaponMotion::new);

	private static final class Clips {
		static final PlayerClips MIMICRY = new PlayerClips(WeaponMotion.class, Identifier.parse("ego_equipment:mimicry_weapon"),
				List.of("light_attack_1", "light_attack_2", "light_attack_3", "heavy_attack", "counter", "counter_follow_up",
						"push", "guard_start", "guard_hold"));
		static final PlayerClips STAFF = new PlayerClips(WeaponMotion.class, Identifier.parse("ego_equipment:love_and_hate"),
				List.of("staff_double_strike1", "staff_double_strike2", "staff_to_pistol"));
	}

	static AttachmentType<WeaponMotion> type() {
		return AttachmentType.builder(() -> new WeaponMotion(0, 0, 1, Optional.empty(), false, false)).sync(CODEC).build();
	}

	static void start(ServerPlayer player, Optional<Combo.Motion> action, double speed, boolean charging) {
		long identity = GeoItem.getOrAssignId(player.getMainHandItem(), player.level());
		player.setData(Combo.VISUAL, new WeaponMotion(identity, player.level().getGameTime(), speed, action,
				player.getMainArm() == HumanoidArm.LEFT, charging));
	}

	PlayerClips.Frame frame(Player player, float partial) {
		var held = player.getMainHandItem();
		if (!Combo.handles(held) || GeoItem.getId(held) != stack || left != (player.getMainArm() == HumanoidArm.LEFT)) return null;
		double age = player.level().getGameTime() - started + partial;
		long duration = charging ? Combo.PRESS_TIMEOUT : action.isEmpty() ? 20 : action.get().duration(speed);
		if (age < 0 || age >= duration) return null;
		return sample(age * speed);
	}

	PlayerClips.Frame sample(double ticks) {
		var arm = left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
		if (action.isEmpty()) return ticks < 5 ? Clips.MIMICRY.sample("guard_start", arm, ticks / 20)
				: Clips.MIMICRY.sample("guard_hold", arm, (ticks - 5) / 20);
		double seconds = ticks / 20;
		return switch (action.get()) {
			case LIGHT -> Clips.MIMICRY.sample("light_attack_1", arm, seconds);
			case SECOND -> Clips.MIMICRY.sample("light_attack_2", arm, seconds);
			case THIRD -> Clips.MIMICRY.sample("light_attack_3", arm, seconds);
			case HEAVY -> Clips.MIMICRY.sample("heavy_attack", arm,
					charging ? (ticks < Combo.CHARGE_TICKS ? seconds : HEAVY_START) : HEAVY_START + seconds);
			case PUSH -> Clips.MIMICRY.sample("push", arm, seconds);
			case COUNTER -> Clips.MIMICRY.sample("counter", arm, seconds);
			case FOLLOW -> Clips.MIMICRY.sample("counter_follow_up", arm, seconds);
			case STAFF -> Clips.STAFF.sample("staff_double_strike1", arm, seconds);
			case RETURN -> Clips.STAFF.sample("staff_double_strike2", arm, seconds);
			case SPECIAL -> Clips.STAFF.sample("staff_to_pistol", arm, seconds);
		};
	}

	HitboxSweep sweep(double elapsed, LcTransform root) {
		var motion = action.orElseThrow();
		boolean staff = motion == Combo.Motion.STAFF || motion == Combo.Motion.RETURN || motion == Combo.Motion.SPECIAL;
		double from = Math.max(motion.begin, elapsed - speed);
		double to = Math.min(elapsed, Math.nextDown(motion.end));
		if (charging || motion == Combo.Motion.PUSH || from > to) throw new IllegalArgumentException("Outside contact window");
		int count = from == to ? 1 : staff ? 4 : 5;
		var samples = new ArrayList<Pose>(count);
		for (int index = 0; index < count; index++) {
			double ticks = count == 1 ? from : from + (to - from) * index / (count - 1);
			samples.add(sample(ticks).heldBox(root, staff ? STAFF : BLADE, staff ? 0 : 0.85));
		}
		return HitboxSweep.prepare(null, samples.getLast(), samples, true);
	}
}
