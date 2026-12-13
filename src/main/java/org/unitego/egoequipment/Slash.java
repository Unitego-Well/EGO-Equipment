package org.unitego.egoequipment;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.unitego.seedoflight.api.volume.SdfBox;
import org.unitego.seedoflight.api.volume.SdfOutline;
import org.unitego.seedoflight.api.volume.SdfPlacement;
import org.unitego.seedoflight.api.volume.SdfSphere;

record Slash(Vec3 origin, float yaw, float pitch, boolean reverse, boolean heavy) implements CustomPacketPayload {
	static final Type<Slash> TYPE = new Type<>(Identifier.parse("ego_equipment:slash"));
	static final StreamCodec<RegistryFriendlyByteBuf, Slash> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, Slash::origin, ByteBufCodecs.FLOAT, Slash::yaw, ByteBufCodecs.FLOAT, Slash::pitch,
			ByteBufCodecs.BOOL, Slash::reverse, ByteBufCodecs.BOOL, Slash::heavy, Slash::new);

	@Override public Type<Slash> type() { return TYPE; }

	SdfPlacement placement() {
		var rotation = new Quaternionf().rotationYXZ((float) Math.toRadians(-yaw), (float) Math.toRadians(pitch), reverse ? -0.48F : 0.48F);
		return new SdfPlacement(origin, rotation, heavy ? 3.2 : 2.35);
	}

	static final class Visual {
		static final SdfOutline ARC = SdfOutline.arc(new SdfSphere(Vec3.ZERO, 1)
				.subtract(new SdfSphere(new Vec3(0, 0, -0.22), 1.04))
				.intersect(new SdfBox(Vec3.ZERO, new Vec3(1, 0.035, 1))).compile(), 0.96, Math.PI / 2, 48);
	}
}
