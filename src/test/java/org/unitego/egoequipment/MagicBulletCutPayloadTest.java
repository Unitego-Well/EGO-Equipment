package org.unitego.egoequipment;

import io.netty.buffer.Unpooled;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.unitego.seedoflight.api.client.pit.PitRendering;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MagicBulletCutPayloadTest {
	private final Vec3 origin = new Vec3(0.125, 0.75, 0.5);
	private final Vec3 axis = new Vec3(0, 0, 1);
	private final BlockPos position = new BlockPos(-20, 90, 307);
	private final MagicBulletCutPayload block = new MagicBulletCutPayload(Level.OVERWORLD, position, 0, origin, axis, 333);
	private final MagicBulletCutPayload entity = new MagicBulletCutPayload(Level.OVERWORLD, BlockPos.ZERO, 317, origin, axis, 333);

	@Test void blockAndEntityKeepTheLegacyChannelAndFieldOrder() {
		assertEquals(Identifier.parse("lobecorp:magic_bullet_cut"), block.type().id());
		for (var cut : List.of(block, entity)) {
			var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
			try {
				MagicBulletCutPayload.CODEC.encode(buffer, cut);
				assertEquals(cut.dimension().identifier(), buffer.readIdentifier());
				assertEquals(cut.block(), buffer.readBlockPos());
				assertEquals(cut.entityId(), buffer.readVarInt());
				assertEquals(origin, Vec3.STREAM_CODEC.decode(buffer));
				assertEquals(axis, Vec3.STREAM_CODEC.decode(buffer));
				assertEquals(333, buffer.readVarLong());
				assertFalse(buffer.isReadable());
				buffer.readerIndex(0);
				assertEquals(cut, MagicBulletCutPayload.CODEC.decode(buffer));
			} finally {
				buffer.release();
			}
		}
	}

	@Test void onlyCurrentUnexpiredCutsReachTheMatchingRenderer() {
		var level = mock(ClientLevel.class);
		when(level.dimension()).thenReturn(Level.NETHER);
		when(level.getGameTime()).thenReturn(332L);
		try (var renderer = mockStatic(PitRendering.class)) {
			EquipmentRenderers.showCut(level, block);
			when(level.dimension()).thenReturn(Level.OVERWORLD);
			when(level.getGameTime()).thenReturn(333L);
			EquipmentRenderers.showCut(level, entity);
			renderer.verifyNoInteractions();
			when(level.getGameTime()).thenReturn(332L);
			EquipmentRenderers.showCut(level, block);
			EquipmentRenderers.showCut(level, entity);
			renderer.verify(() -> PitRendering.block(level, position, origin, axis, 0.14, 333, 0xFF299DFF));
			renderer.verify(() -> PitRendering.entity(level, 317, origin, axis, 0.14, 333, 0xFF299DFF));
			renderer.verifyNoMoreInteractions();
		}
	}
}
