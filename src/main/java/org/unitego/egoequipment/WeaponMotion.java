package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.unitego.seedoflight.api.animation.PlayerClips;
import org.unitego.seedoflight.api.animation.pose.LcSkeletalPose;
import org.unitego.seedoflight.api.hitbox.BoxSize;
import org.unitego.seedoflight.api.hitbox.HitboxGeometry.Pose;
import org.unitego.seedoflight.api.hitbox.HitboxSweep;
import org.unitego.seedoflight.api.transform.LcTransform;

import java.util.ArrayList;
import java.util.HashMap;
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
		if (!player.isAlive() || player.isSpectator() || !(held.getItem() instanceof Weapons.Weapon weapon)
				|| weapon.skill != skill()
				|| left != (player.getMainArm() == HumanoidArm.LEFT) || GeoItem.getId(held) != stack) return null;
		double age = player.level().getGameTime() - started + partial;
		long duration = charging ? Combo.PRESS_TIMEOUT : action.isEmpty() ? Combo.GUARD_TICKS : action.get().duration(speed);
		if (age < 0 || age >= duration) return null;
		var clips = WeaponClips.CLIENT.current();
		if (action.orElse(null) == Combo.Motion.STAFF) {
			double recovery = Math.ceil(Combo.Motion.STAFF.end / speed);
			if (age > recovery) {
				var last = sample(recovery * speed, clips);
				return fade(last, (duration - age) / (duration - recovery));
			}
		}
		return sample(animationTime(age), clips);
	}

	private static PlayerClips.Frame fade(PlayerClips.Frame last, double weight) {
		var neutral = LcTransform.identity();
		var bones = new HashMap<String, LcTransform>();
		var angles = new HashMap<String, Vec3>();
		for (var bone : last.pose().bones().keySet()) {
			bones.put(bone, neutral);
			angles.put(bone, Vec3.ZERO);
		}
		var pose = last.pose().interpolateFrom(new LcSkeletalPose(bones, angles), weight);
		return new PlayerClips.Frame(last.arm(), pose, neutral.interpolate(last.grip(), weight));
	}

	private Skills.Action skill() {
		var motion = action.orElse(null);
		if (motion != null && motion.blade != null) return Skills.DAREDEVIL;
		return motion == Combo.Motion.STAFF || motion == Combo.Motion.RETURN || motion == Combo.Motion.SPECIAL
				? Skills.LOVE : Skills.GUARD;
	}

	double animationTime(double age) {
		var blade = action.isPresent() ? action.get().blade : null;
		return blade == null ? age * speed : Math.max(0, age - blade.fade(speed)) * speed;
	}

	private PlayerClips.Frame bladeFrame(double ticks, WeaponClips.Library clips) {
		return clips.daredevil().sample(action.orElseThrow().blade.clip,
				left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, ticks / 20);
	}

	Vec3 rootDelta(double previous, double current, WeaponClips.Library clips) {
		var start = bladeFrame(previous, clips).pose().get("root").position();
		var end = bladeFrame(current, clips).pose().get("root").position();
		return end.subtract(start).multiply(1, 0, 1);
	}

	private PlayerClips.Frame bladePose(double ticks, WeaponClips.Library clips) {
		var frame = bladeFrame(ticks, clips);
		var root = frame.pose().get("root");
		var local = new LcTransform(new Vec3(0, root.position().y, 0), root.rotation(), root.scale());
		return new PlayerClips.Frame(frame.arm(), frame.pose().withBone("root", local), frame.grip());
	}

	PlayerClips.Frame sample(double ticks) {
		return sample(ticks, WeaponClips.BUNDLED);
	}

	private PlayerClips.Frame sample(double ticks, WeaponClips.Library clips) {
		var arm = left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
		if (action.isEmpty()) return ticks < 5 ? clips.mimicry().sample("guard_start", arm, ticks / 20)
				: clips.mimicry().sample("guard_hold", arm, (ticks - 5) / 20);
		double seconds = ticks / 20;
		return switch (action.get()) {
			case LIGHT -> clips.mimicry().sample("light_attack_1", arm, seconds);
			case SECOND -> clips.mimicry().sample("light_attack_2", arm, seconds);
			case THIRD -> clips.mimicry().sample("light_attack_3", arm, seconds);
			case HEAVY -> clips.mimicry().sample("heavy_attack", arm,
					charging ? (ticks < Combo.CHARGE_TICKS ? seconds : HEAVY_START) : HEAVY_START + seconds);
			case PUSH -> clips.mimicry().sample("push", arm, seconds);
			case COUNTER -> clips.mimicry().sample("counter", arm, seconds);
			case FOLLOW -> clips.mimicry().sample("counter_follow_up", arm, seconds);
			case STAFF -> clips.staff().sample("staff_double_strike1", arm, seconds);
			case RETURN -> clips.staff().sample("staff_double_strike2", arm, seconds);
			case SPECIAL -> clips.staff().sample("staff_to_pistol", arm, seconds);
			case BLADE, BLADE_SECOND, BLADE_THIRD, BLADE_FOURTH, BLADE_FIFTH, BLADE_SPECIAL -> bladePose(ticks, clips);
		};
	}

	HitboxSweep sweep(double elapsed, LcTransform root) {
		return sweep(elapsed, root, WeaponClips.BUNDLED);
	}

	HitboxSweep sweep(double elapsed, LcTransform root, WeaponClips.Library clips) {
		var motion = action.orElseThrow();
		if (motion.blade != null) {
			for (var window : motion.blade.windows) {
				if (window.crossed(elapsed - speed, elapsed)) return sweep(elapsed - speed, elapsed, root, window, clips);
			}
			throw new IllegalArgumentException("Outside contact window");
		}
		boolean staff = skill() == Skills.LOVE;
		double from = Math.max(motion.begin, elapsed - speed);
		double to = Math.min(elapsed, Math.nextDown(motion.end));
		return sweep(from, to, root, staff ? STAFF : BLADE, staff ? 4 : 5, true, clips);
	}

	HitboxSweep sweep(double previous, double elapsed, LcTransform root, Daredevil.Window window, WeaponClips.Library clips) {
		double from = Math.max(window.begin(), previous);
		double to = Math.min(elapsed, Math.nextDown((double) window.end()));
		return sweep(from, to, root, BLADE, window.samples(), action.orElseThrow() == Combo.Motion.BLADE, clips);
	}

	private HitboxSweep sweep(double from, double to, LcTransform root, BoxSize box, int sampleCount, boolean continuous,
	                           WeaponClips.Library clips) {
		if (charging || action.orElseThrow() == Combo.Motion.PUSH || from > to) throw new IllegalArgumentException("Outside contact window");
		int count = from == to ? 1 : sampleCount;
		var samples = new ArrayList<Pose>(count);
		for (int index = 0; index < count; index++) {
			double ticks = count == 1 ? from : from + (to - from) * index / (count - 1);
			samples.add(sample(ticks, clips).heldBox(root, box, box == STAFF ? 0 : 0.85));
		}
		return HitboxSweep.prepare(null, samples.getLast(), samples, continuous);
	}
}
