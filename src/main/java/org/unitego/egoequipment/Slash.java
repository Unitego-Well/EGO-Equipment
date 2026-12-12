package org.unitego.egoequipment;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.unitego.seedoflight.api.volume.SdfBox;
import org.unitego.seedoflight.api.volume.SdfPlacement;
import org.unitego.seedoflight.api.volume.SdfProgram;
import org.unitego.seedoflight.api.volume.SdfSphere;
import org.unitego.seedoflight.api.volume.util.SdfQueryUtil;

import java.util.ArrayList;
import java.util.List;

record Slash(Vec3 origin, float yaw, float pitch, boolean reverse, boolean heavy) implements CustomPacketPayload {
	static final Type<Slash> TYPE = new Type<>(Identifier.parse("ego_equipment:slash"));
	static final StreamCodec<RegistryFriendlyByteBuf, Slash> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, Slash::origin, ByteBufCodecs.FLOAT, Slash::yaw, ByteBufCodecs.FLOAT, Slash::pitch,
			ByteBufCodecs.BOOL, Slash::reverse, ByteBufCodecs.BOOL, Slash::heavy, Slash::new);
	static final SdfProgram SHAPE = new SdfSphere(Vec3.ZERO, 1)
			.subtract(new SdfSphere(new Vec3(0, 0, -0.22), 1.04))
			.intersect(new SdfBox(Vec3.ZERO, new Vec3(1, 0.035, 1))).compile();
	static final List<Vec3> ARC = samples();

	@Override public Type<Slash> type() { return TYPE; }

	SdfPlacement placement() {
		var rotation = new Quaternionf().rotationYXZ((float) Math.toRadians(-yaw), (float) Math.toRadians(pitch), reverse ? -0.48F : 0.48F);
		return new SdfPlacement(origin, rotation, heavy ? 3.2 : 2.35);
	}

	private static List<Vec3> samples() {
		var points = new ArrayList<Vec3>();
		for (int index = -24; index <= 24; index++) {
			double angle = index * Math.PI / 48;
			var point = new Vec3(Math.sin(angle) * 0.96, 0, Math.cos(angle) * 0.96);
			if (SdfQueryUtil.contains(SHAPE, point, 0)) points.add(point);
		}
		return List.copyOf(points);
	}
}
