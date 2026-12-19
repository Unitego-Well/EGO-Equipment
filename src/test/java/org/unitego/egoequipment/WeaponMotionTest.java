package org.unitego.egoequipment;

import com.geckolib.GeckoLibConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentSync;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WeaponMotionTest {
	private static final long STACK = 0x123456789L;
	private final ServerLevel level = mock(ServerLevel.class);
	private final ServerPlayer player = mock(ServerPlayer.class);
	private final ItemStack mimicry = weapon("mimicry", STACK);
	private long now = 100;

	private static ItemStack weapon(String name, long identity) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_weapon"));
		var stack = new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
		stack.set(GeckoLibConstants.STACK_ANIMATABLE_ID_COMPONENT.get(), identity);
		return stack;
	}

	private void hold(HumanoidArm arm) {
		when(player.isAlive()).thenReturn(true);
		when(player.level()).thenReturn(level);
		when(level.getGameTime()).thenAnswer(call -> now);
		when(player.getMainArm()).thenReturn(arm);
		when(player.getMainHandItem()).thenReturn(mimicry);
	}

	private static WeaponMotion track(ServerPlayer actor) {
		var observer = mock(ServerPlayer.class);
		observer.connection = mock(ServerGamePacketListenerImpl.class);
		when(observer.connection.hasChannel(SyncAttachmentsPayload.TYPE)).thenReturn(true);
		when(observer.registryAccess()).thenReturn(RegistryAccess.EMPTY);
		var packets = new ArrayList<Packet<?>>();
		AttachmentSync.syncInitialEntityAttachments(actor, observer, packets::add);
		if (packets.isEmpty()) return null;
		assertEquals(1, packets.size());
		var packet = assertInstanceOf(ClientboundCustomPayloadPacket.class, packets.getFirst());
		var payload = assertInstanceOf(SyncAttachmentsPayload.class, packet.payload());
		assertEquals(new SyncAttachmentsPayload.EntityTarget(actor.getId()), payload.target());
		assertEquals(List.of(Combo.VISUAL.get()), payload.types());
		var received = new AttachmentHolder() {};
		AttachmentSync.receiveSyncedDataAttachments(received, RegistryAccess.EMPTY, payload.types(), payload.syncPayload());
		return received.getExistingDataOrNull(Combo.VISUAL);
	}

	private ServerPlayer trackedActor(ItemStack stack) {
		var actor = mock(ServerPlayer.class, CALLS_REAL_METHODS);
		doReturn(level).when(actor).level();
		doReturn(43).when(actor).getId();
		doReturn(stack).when(actor).getMainHandItem();
		doReturn(player.getMainArm()).when(actor).getMainArm();
		doNothing().when(actor).syncData(Combo.VISUAL.get());
		return actor;
	}

	@Test void initialAttachmentResumesChargeReleaseAndGuardOnTheBoundHand() {
		hold(HumanoidArm.LEFT);
		var actor = trackedActor(mimicry);
		WeaponMotion.start(actor, Optional.of(Combo.Motion.HEAVY), 2, true);
		var original = actor.getExistingDataOrNull(Combo.VISUAL);
		now = 103;
		var joined = track(actor);
		assertEquals(original, joined);
		assertEquals(original.sample(7), joined.frame(player, 0.5F));
		now = 119;
		assertEquals(original.sample(10), track(actor).frame(player, 0.5F));
		WeaponMotion.start(actor, Optional.of(Combo.Motion.HEAVY), 2, false);
		now = 120;
		var release = track(actor);
		assertFalse(release.charging());
		assertEquals(release.sample(2), release.frame(player, 0));
		now = 121;
		assertNull(release.frame(player, 0));
		WeaponMotion.start(actor, Optional.empty(), 1, false);
		now = 126;
		var guard = track(actor);
		assertEquals(WeaponClips.BUNDLED.mimicry().sample("guard_hold", HumanoidArm.LEFT, 0), guard.frame(player, 0));
		now = 141;
		assertNull(guard.frame(player, 0));
		actor.removeData(Combo.VISUAL);
		assertNull(track(actor));
	}

	@Test void trackingDaredevilResumesTheFrozenOpeningAndBothThirdStrikeWindows() {
		hold(HumanoidArm.LEFT);
		var blade = weapon("life_for_a_daredevil", STACK);
		var actor = trackedActor(blade);
		when(player.getMainHandItem()).thenReturn(blade);
		WeaponMotion.start(actor, Optional.of(Combo.Motion.BLADE_THIRD), 2, false);
		var original = actor.getExistingDataOrNull(Combo.VISUAL);
		now = 101;
		assertEquals(original.sample(0), track(actor).frame(player, 0.5F));
		now = 106;
		assertEquals(original.sample(8), track(actor).frame(player, 0));
		now = 110;
		var resumed = track(actor);
		assertEquals(original.sample(17), resumed.frame(player, 0.5F));
		for (var name : List.of("mimicry", "in_the_name_of_love_and_hate", "screaming_wedge", "faint_aroma", "hypocrisy")) {
			var other = weapon(name, STACK);
			when(player.getMainHandItem()).thenReturn(other);
			assertNull(resumed.frame(player, 0), name);
		}
		when(player.getMainHandItem()).thenReturn(blade);
		now = 113;
		assertNull(resumed.frame(player, 0));
	}

	@Test void staleMotionNeverAttachesToAnotherWeaponOrArm() {
		hold(HumanoidArm.RIGHT);
		var motion = new WeaponMotion(STACK, now, 1, Optional.of(Combo.Motion.HEAVY), false, true);
		var replacement = weapon("mimicry", STACK + 1);
		var staff = weapon("in_the_name_of_love_and_hate", STACK);
		when(player.getMainHandItem()).thenReturn(ItemStack.EMPTY, replacement, staff, mimicry);
		assertNull(motion.frame(player, 0));
		assertNull(motion.frame(player, 0));
		assertNull(motion.frame(player, 0));
		assertNotNull(motion.frame(player, 0));
		when(player.getMainArm()).thenReturn(HumanoidArm.LEFT);
		assertNull(motion.frame(player, 0));
		when(player.getMainArm()).thenReturn(HumanoidArm.RIGHT);
		when(player.isSpectator()).thenReturn(true);
		assertNull(motion.frame(player, 0));
		when(player.isSpectator()).thenReturn(false);
		now += Combo.PRESS_TIMEOUT;
		assertNull(motion.frame(player, 0));
	}

	static ResourceManager override(String name) {
		var json = """
				{"format_version":"1.8.0","animations":{"%s":{"animation_length":1,
				"bones":{"right_arm":{"rotation":[30,0,0]},"right_item":{"position":[320,0,0]}}}}}
				""".formatted(name);
		return pack("mimicry_weapon", json);
	}

	static ResourceManager bladeOverride(String name) {
		var json = """
				{"format_version":"1.8.0","animations":{"%s":{"animation_length":1,"bones":{
				"root":{"position":{"0.0":[0,0,0],"1.0":[64,0,16]}},"right_item":{"position":[320,0,0]}}}}}
				""".formatted(name);
		return pack("life_for_a_daredevil", json);
	}

	private static ResourceManager pack(String weapon, String json) {
		var manager = mock(ResourceManager.class);
		var resource = new Resource(mock(PackResources.class),
				() -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
		var file = Identifier.parse("ego_equipment:animations/player/" + weapon + ".animation.json");
		when(manager.getResource(file)).thenReturn(Optional.of(resource));
		return manager;
	}

	static void reload(WeaponClips clips, ResourceManager manager) {
		clips.reload(new PreparableReloadListener.SharedState(manager), Runnable::run,
				CompletableFuture::completedFuture, Runnable::run).join();
	}

	@Test void reloadReplacesBothHandsTogetherAndPackRemovalRestoresTheCurrentFrame() {
		hold(HumanoidArm.LEFT);
		var track = new WeaponMotion(STACK, 96, 1, Optional.of(Combo.Motion.LIGHT), true, false);
		var original = track.frame(player, 0.5F);
		var server = new WeaponClips();
		try {
			reload(WeaponClips.CLIENT, override("light_attack_1"));
			var active = WeaponClips.CLIENT.current();
			var mirrored = track.frame(player, 0.5F);
			var right = active.mimicry().sample("light_attack_1", HumanoidArm.RIGHT, 0.225);
			double rightOffset = right.pose().get("right_item").position().x;
			assertEquals(20, Math.abs(rightOffset), 1e-6);
			assertEquals(-rightOffset, mirrored.pose().get("left_item").position().x, 1e-6);
			assertNotEquals(original.grip(), mirrored.grip());
			assertEquals(original, server.current().mimicry().sample("light_attack_1", HumanoidArm.LEFT, 0.225));
			assertEquals(server.current().mimicry().sample("guard_hold", HumanoidArm.LEFT, 0),
					active.mimicry().sample("guard_hold", HumanoidArm.LEFT, 0));
			assertSame(server.current().staff(), active.staff());
			reload(WeaponClips.CLIENT, pack("mimicry_weapon", "{"));
			assertSame(active, WeaponClips.CLIENT.current());
			assertThrows(CompletionException.class, () -> reload(server, pack("mimicry_weapon", "{")));
			assertSame(WeaponClips.BUNDLED, server.current());
			now++;
		} finally {
			reload(WeaponClips.CLIENT, ResourceManager.Empty.INSTANCE);
		}
		assertEquals(track.sample(5.5), track.frame(player, 0.5F));
	}

	@Test void reloadingDaredevilUpdatesTheMirroredGripWithoutApplyingRootTravelTwice() {
		hold(HumanoidArm.LEFT);
		var blade = weapon("life_for_a_daredevil", STACK);
		when(player.getMainHandItem()).thenReturn(blade);
		var motion = new WeaponMotion(STACK, 80, 1, Optional.of(Combo.Motion.BLADE_SPECIAL), true, false);
		var original = motion.frame(player, 0);
		assertNotNull(original);
		try {
			reload(WeaponClips.CLIENT, bladeOverride("special_attack"));
			var current = WeaponClips.CLIENT.current();
			var right = current.daredevil().sample("special_attack", HumanoidArm.RIGHT, 0.85);
			var mirrored = motion.frame(player, 0);
			assertEquals(20, Math.abs(right.pose().get("right_item").position().x), 1e-6);
			assertEquals(-right.pose().get("right_item").position().x, mirrored.pose().get("left_item").position().x, 1e-6);
			assertTrue(right.pose().get("root").position().horizontalDistanceSqr() > 0);
			assertEquals(0, mirrored.pose().get("root").position().horizontalDistanceSqr(), 1e-9);
			assertNotEquals(original.grip(), mirrored.grip());
			assertSame(WeaponClips.BUNDLED.mimicry(), current.mimicry());
			assertSame(WeaponClips.BUNDLED.staff(), current.staff());
			assertEquals(WeaponClips.BUNDLED.daredevil().sample("attack", HumanoidArm.RIGHT, 0.2),
					current.daredevil().sample("attack", HumanoidArm.RIGHT, 0.2));
		} finally {
			reload(WeaponClips.CLIENT, ResourceManager.Empty.INSTANCE);
		}
		assertEquals(original, motion.frame(player, 0));
	}
}
