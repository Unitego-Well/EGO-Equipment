package org.unitego.egoequipment;

import com.geckolib.animatable.client.GeoRenderProvider;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.GeoItemRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.unitego.seedoflight.api.client.WearableRenderer;
import org.unitego.seedoflight.api.volume.CutEvent;
import top.theillusivec4.curios.api.client.ICurioRenderer;

import java.util.List;

@EventBusSubscriber(modid = "ego_equipment", value = Dist.CLIENT)
public final class EquipmentRenderers {
	private static ItemStack held;
	private static int slot;

	@SubscribeEvent public static void effects(RegisterClientPayloadHandlersEvent event) {
		if (ModList.get().isLoaded("lobecorp")) return;
		event.register(Slash.TYPE, (slash, context) -> {
			var game = Minecraft.getInstance();
			if (game.level == null || game.player == null || game.player.distanceToSqr(slash.origin()) > 64 * 64) return;
			var pose = slash.placement();
			if (NeoForge.EVENT_BUS.post(new CutEvent(Slash.SHAPE, pose)).submitted()) return;
			for (var sample : Slash.ARC) {
				var pos = pose.localToWorld(sample);
				game.level.addParticle(slash.heavy() ? ParticleTypes.CRIT : ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 0, 0, 0);
			}
		});
	}

	@SubscribeEvent public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
		if (!event.isAttack() || event.isCanceled() || ModList.get().isLoaded("lobecorp")) return;
		var game = Minecraft.getInstance();
		if (game.player == null || game.player.isSpectator() || game.hitResult == null || game.hitResult.getType() == HitResult.Type.BLOCK
				|| !Combo.handles(game.player.getMainHandItem())) return;
		event.setCanceled(true);
		if (held != null) return;
		held = game.player.getMainHandItem();
		slot = game.player.getInventory().getSelectedSlot();
		ClientPacketDistributor.sendToServer(new Combo.Edge(slot, true));
	}

	@SubscribeEvent public static void release(ClientTickEvent.Post event) {
		if (held == null) return;
		var game = Minecraft.getInstance();
		if (game.player == null || game.player.getMainHandItem() != held || game.player.getInventory().getSelectedSlot() != slot) {
			held = null;
		} else if (!game.options.keyAttack.isDown() || game.screen != null) {
			held = null;
			ClientPacketDistributor.sendToServer(new Combo.Edge(slot, false));
		}
	}

	@SubscribeEvent public static void setup(FMLClientSetupEvent event) {
		if (ModList.get().isLoaded("lobecorp")) return;
		event.enqueueWork(() -> ArmorSuits.MODELS.forEach((holder, path) -> {
			var item = holder.get();
			ICurioRenderer.register(item, () -> new WearableRenderer<>(item, path, List.of(
					EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)));
		}));
	}

	static GeoRenderProvider held(Weapons.Weapon weapon) {
		var key = BuiltInRegistries.ITEM.getKey(weapon);
		var model = key.withPath("weapon/" + key.getPath());
		var texture = key.withPath("geckolib/textures/weapon/" + key.getPath() + ".png");
		return new GeoRenderProvider() {
			private final GeoItemRenderer<Weapons.Weapon> renderer = new GeoItemRenderer<>(new GeoModel<Weapons.Weapon>() {
				@Override public Identifier getModelResource(GeoRenderState state) { return model; }
				@Override public Identifier getTextureResource(GeoRenderState state) { return texture; }
				@Override public Identifier getAnimationResource(Weapons.Weapon item) { return model; }
			});
			@Override public GeoItemRenderer<?> getGeoItemRenderer() { return renderer; }
		};
	}
}
