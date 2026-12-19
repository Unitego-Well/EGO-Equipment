package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.unitego.seedoflight.api.hitbox.HitboxGeometry;
import org.unitego.seedoflight.api.hitbox.HitboxSweep;
import org.unitego.seedoflight.api.hitbox.SphereSize;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class MagicBulletEffect {
	static final double RADIUS = 0.14;
	static final int CUT_LIFETIME = 60;
	private static final SphereSize BORE_SWEEP = new SphereSize(RADIUS);
	private final Set<BlockPos> perforated = new HashSet<>();
	private final Vec3 launch;
	private final Vec3 direction;

	MagicBulletEffect(Vec3 launch, Vec3 direction) {
		this.launch = launch;
		this.direction = direction;
	}

	void cutBlocks(ServerLevel level, Vec3 from, Vec3 to, AABB sweep) {
		var first = new HitboxGeometry.Pose(BORE_SWEEP, from, Vec3.ZERO);
		var last = new HitboxGeometry.Pose(BORE_SWEEP, to, Vec3.ZERO);
		var bore = HitboxSweep.prepare(first, last, List.of(last), true);
		for (var pos : BlockPos.betweenClosed(BlockPos.containing(sweep.minX, sweep.minY, sweep.minZ),
				BlockPos.containing(sweep.maxX, sweep.maxY, sweep.maxZ))) {
			if (perforated.contains(pos) || !level.hasChunkAt(pos)) continue;
			var state = level.getBlockState(pos);
			if (state.getRenderShape() != RenderShape.MODEL) continue;
			var offset = Vec3.atLowerCornerOf(pos).add(state.getOffset(pos));
			if (state.getShape(level, pos).toAabbs().stream().noneMatch(box -> bore.contact(box.move(offset)) != null)) continue;
			perforated.add(pos.immutable());
			var center = Vec3.atCenterOf(pos);
			var onAxis = launch.add(direction.scale(center.subtract(launch).dot(direction)));
			var cut = MagicBulletCutPayload.block(level, pos, onAxis.subtract(Vec3.atLowerCornerOf(pos)), direction);
			PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, 96, cut);
		}
	}
}
