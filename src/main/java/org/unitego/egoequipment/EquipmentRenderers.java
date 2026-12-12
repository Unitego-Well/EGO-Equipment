package org.unitego.egoequipment;

import com.geckolib.animatable.client.GeoRenderProvider;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.GeoItemRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import org.unitego.seedoflight.api.client.WearableRenderer;
import top.theillusivec4.curios.api.client.ICurioRenderer;

import java.util.List;

@EventBusSubscriber(modid = "ego_equipment", value = Dist.CLIENT)
public final class EquipmentRenderers {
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
