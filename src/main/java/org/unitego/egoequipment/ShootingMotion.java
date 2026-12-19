package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.jspecify.annotations.Nullable;
import org.unitego.seedoflight.api.animation.PlayerClips;

import java.util.Optional;

record ShootingMotion(long source, Optional<Long> other, boolean offhand, boolean left, boolean magic,
                      Playback aim, Optional<Playback> shot, long lowered) {
	private static final StreamCodec<ByteBuf, ShootingMotion> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, ShootingMotion::source, ByteBufCodecs.optional(ByteBufCodecs.VAR_LONG), ShootingMotion::other,
			ByteBufCodecs.BOOL, ShootingMotion::offhand, ByteBufCodecs.BOOL, ShootingMotion::left,
			ByteBufCodecs.BOOL, ShootingMotion::magic, Playback.CODEC, ShootingMotion::aim,
			ByteBufCodecs.optional(Playback.CODEC), ShootingMotion::shot, ByteBufCodecs.VAR_LONG, ShootingMotion::lowered,
			ShootingMotion::new);

	record Playback(long started, double rate) {
		static final StreamCodec<ByteBuf, Playback> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Playback::started, ByteBufCodecs.DOUBLE, Playback::rate, Playback::new);

		double elapsed(double now) { return (now - started) * rate; }
	}

	static AttachmentType<ShootingMotion> type() {
		return AttachmentType.builder(() -> new ShootingMotion(0, Optional.empty(), false, false, false,
				new Playback(0, 1), Optional.empty(), -1)).sync(CODEC).build();
	}

	static ShootingMotion start(ServerPlayer player, InteractionHand hand, ItemStack source, @Nullable ItemStack other, double rate) {
		var level = player.level();
		long identity = GeoItem.getOrAssignId(source, level);
		Optional<Long> partner = other == null ? Optional.empty() : Optional.of(GeoItem.getOrAssignId(other, level));
		boolean offhand = hand == InteractionHand.OFF_HAND;
		var arm = offhand ? player.getMainArm().getOpposite() : player.getMainArm();
		return new ShootingMotion(identity, partner, offhand, arm == HumanoidArm.LEFT,
				((Weapons.Weapon) source.getItem()).skill == Skills.MAGIC, new Playback(level.getGameTime(), rate), Optional.empty(), -1);
	}

	ShootingMotion fire(long now, double rate) {
		return new ShootingMotion(source, other, offhand, left, magic, aim, Optional.of(new Playback(now, rate)), -1);
	}

	ShootingMotion lower(long now) {
		return new ShootingMotion(source, other, offhand, left, magic, aim, shot, now);
	}

	PlayerClips.Frame frame(Player player, float partial) {
		if (!player.isAlive() || player.isSpectator()) return null;
		var arm = offhand ? player.getMainArm().getOpposite() : player.getMainArm();
		var stack = offhand ? player.getOffhandItem() : player.getMainHandItem();
		if (left != (arm == HumanoidArm.LEFT) || !matches(stack, source, magic)
				|| other.isPresent() && !matches(player.getOffhandItem(), other.get(), false)) return null;
		double now = player.level().getGameTime() + (double) partial;
		if (now < aim.started || lowered >= 0 && now - lowered >= Shooting.lowerTicks(magic, other.isPresent())) return null;
		var clips = WeaponClips.CLIENT.current();
		var library = magic ? clips.magic() : clips.solemn();
		String prefix = magic ? "fire" : other.isEmpty() ? "single_fire_" : "double_fire_";
		// 双持补枪和收枪已按逻辑时钟推进，射击片段剩余三帧仍按原时钟播完。
		if (shot.isPresent()) {
			double ticks = shot.get().elapsed(now);
			double duration = magic ? Shooting.MAGIC_FIRE : other.isEmpty() ? Shooting.SINGLE_FIRE : Shooting.DOUBLE_VISUAL;
			if (ticks >= 0 && ticks < duration) return library.sample(prefix + "2", arm, ticks / 20);
		}
		if (lowered >= 0) return library.sample(prefix + "3", arm, (now - lowered) / 20);
		return library.sample(prefix + "1", arm, aim.elapsed(now) / 20);
	}

	private static boolean matches(ItemStack stack, long identity, boolean magic) {
		return stack.getItem() instanceof Weapons.Weapon weapon && weapon.skill != null
				&& (magic ? weapon.skill == Skills.MAGIC : weapon.skill.dual()) && GeoItem.getId(stack) == identity;
	}
}
