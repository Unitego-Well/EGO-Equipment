package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

record MagicBulletCutPayload(ResourceKey<Level> dimension, BlockPos block, int entityId,
                             Vec3 origin, Vec3 axis, long expiresAt) implements CustomPacketPayload {
	static final Type<MagicBulletCutPayload> TYPE = new Type<>(Identifier.parse("lobecorp:magic_bullet_cut"));
	static final StreamCodec<RegistryFriendlyByteBuf, MagicBulletCutPayload> CODEC = StreamCodec.composite(
			ResourceKey.streamCodec(Registries.DIMENSION), MagicBulletCutPayload::dimension,
			BlockPos.STREAM_CODEC, MagicBulletCutPayload::block,
			ByteBufCodecs.VAR_INT, MagicBulletCutPayload::entityId,
			Vec3.STREAM_CODEC, MagicBulletCutPayload::origin,
			Vec3.STREAM_CODEC, MagicBulletCutPayload::axis,
			ByteBufCodecs.VAR_LONG, MagicBulletCutPayload::expiresAt,
			MagicBulletCutPayload::new);

	static MagicBulletCutPayload block(ServerLevel level, BlockPos block, Vec3 origin, Vec3 axis) {
		return new MagicBulletCutPayload(level.dimension(), block.immutable(), 0, origin, axis,
				level.getGameTime() + MagicBulletEffect.CUT_LIFETIME);
	}

	static MagicBulletCutPayload entity(ServerLevel level, LivingEntity entity, Vec3 contact, Vec3 axis) {
		float yaw = entity.yBodyRot * Mth.DEG_TO_RAD;
		return new MagicBulletCutPayload(level.dimension(), BlockPos.ZERO, entity.getId(),
				contact.subtract(entity.position()).yRot(yaw), axis.yRot(yaw),
				level.getGameTime() + MagicBulletEffect.CUT_LIFETIME);
	}

	@Override public Type<MagicBulletCutPayload> type() { return TYPE; }
}
