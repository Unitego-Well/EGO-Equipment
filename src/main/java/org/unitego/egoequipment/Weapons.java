package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import com.geckolib.animatable.client.GeoRenderProvider;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;

import java.util.function.Consumer;

final class Weapons {
	private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("lobecorp");

	static void init(IEventBus bus) {
		weapon("soda", 0.667, 0.667, 3);
		weapon("penitence", 6, 1.6, 3);
		weapon("detonating_baton", 1, 1.6, 2);
		weapon("wingbeat", 6, 1.6, 3);
		weapon("comprehension_teth", 6, 1.6, 3);
		weapon("comprehension_he", 6, 1.6, 3);
		weapon("fourth_match_flame", 25, 5, 3);
		weapon("solitude", 2.5, 0.667, 3);
		weapon("beak", 2.5, 0.667, 3);
		weapon("today_is_expression", 2.5, 0.667, 3);
		weapon("tough", 3, 0.667, 3);
		weapon("engulfing_dream", 1.5, 1, 3);
		weapon("cherry_blossoms", 1.5, 1, 3);
		weapon("red_eyes", 8, 1.6, 3);
		weapon("red_eyes_tachi", 8, 1.6, 3);
		weapon("horn", 7, 1.2, 4);
		weapon("wrist_cutter", 2.5, 2.4, 2);
		weapon("regret", 15, 1.15, 5);
		weapon("fragments_from_somewhere", 7, 1.2, 4);
		weapon("lantern", 15, 1.15, 5);
		weapon("so_cute", 5, 4, 2);
		weapon("standard_training_ego", 6, 1.6, 3);
		weapon("screaming_wedge", 12, 2, 3);
		weapon("harmony", 40, 5, 3);
		weapon("laetitia", 5.5, 1, 3);
		weapon("syrinx", 3, 0.5, 3);
		weapon("grinder_mk4", 1.5, 1.67, 4);
		weapon("our_galaxy", 11, 2, 8);
		weapon("life_for_a_daredevil", 8, 1.33, 4);
		weapon("gaze", 3, 2.9, 4);
		weapon("pleasure", 2.5, 1.67, 5);
		weapon("bear_paws", 7, 4, 2);
		weapon("sanguine_desire", 6, 1, 2);
		weapon("logging", 17, 1.15, 5);
		weapon("frost_splinter", 7, 1.2, 4);
		weapon("christmas", 12, 1.6, 3);
		weapon("harvest", 8, 1.2, 4);
		weapon("hornet", 7.5, 1, 3);
		weapon("faint_aroma", 15, 2, 3);
		weapon("exuviae", 42.5, 5, 3);
		weapon("hypocrisy", 15, 2, 3);
		weapon("in_the_name_of_love_and_hate", 6.5, 0.83, 3);
		weapon("crimson_scar", 12, 1.53, 3);
		weapon("cobalt_scar", 15, 1.83, 3);
		weapon("solemn_lament_black", 2, 0.5, 3);
		weapon("solemn_lament_white", 2, 0.5, 3);
		weapon("magic_bullet", 21, 2.33, 3);
		weapon("black_swan", 6, 1.63, 3);
		weapon("ecstasy", 3, 0.83, 10);
		weapon("the_sword_sharpened_with_tears", 10.5, 1.33, 4);
		weapon("feather_of_honor", 4.5, 0.5, 3);
		weapon("discord", 9, 1.33, 5);
		weapon("moonlight", 9, 1.17, 3);
		weapon("amita", 3.5, 2.33, 3);
		weapon("lamp", 24, 1.15, 5);
		weapon("green_stem", 12, 1.2, 4);
		weapon("spore", 12, 1.2, 4);
		weapon("heaven", 10, 1.2, 4);
		weapon("diffraction", 16, 1.6, 3);
		weapon("mimicry", 12, 1.7, 4);
		weapon("justitia", 3, 2, 4);
		weapon("paradise_lost", 24, 2, 3);
		weapon("twilight", 14, 2, 6);
		weapon("gold_rush", 5.5, 1.5, 2);
		weapon("smile", 13, 1.5, 5);
		weapon("censored", 9, 1.5, 3);
		weapon("sound_of_a_star", 9, 1.67, 3);
		weapon("pink", 22, 2, 3);
		weapon("adoration", 33, 3.47, 3);
		ITEMS.register(bus);
		bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
			if (event.getTabKey() == CreativeModeTabs.COMBAT) {
				for (var item : ITEMS.getEntries()) event.accept(item.get());
			}
		});
		NeoForge.EVENT_BUS.addListener(Weapons::applyModifiers);
	}

	private static void applyModifiers(LivingIncomingDamageEvent event) {
		var source = event.getSource();
		if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof ServerPlayer owner)) return;
		var stack = owner.getMainHandItem();
		if (stack.getItem() instanceof Weapon) {
			event.setAmount(EquipmentDamageEvent.apply(owner, stack, event.getAmount()));
		}
	}

	private static void weapon(String name, double damage, double speed, double reach) {
		ITEMS.registerItem(name + "_weapon", properties -> new Weapon(properties, damage, speed, reach));
	}

	static final class Weapon extends Item implements GeoItem {
		private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
		@Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
		@Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
		@Override public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) { consumer.accept(EquipmentRenderers.held(this)); }

		Weapon(Properties properties, double damage, double speed, double reach) {
			super(properties.stacksTo(1).fireResistant().attributes(modifiers(damage, speed, reach)));
		}

		private static ItemAttributeModifiers modifiers(double damage, double speed, double reach) {
			var attributes = ItemAttributeModifiers.builder();
			var slot = EquipmentSlotGroup.MAINHAND;
			var add = AttributeModifier.Operation.ADD_VALUE;
			attributes.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damage, add), slot);
			attributes.add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, speed - 4, add), slot);
			if (reach != 3) attributes.add(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(
					Identifier.fromNamespaceAndPath("lobecorp", "ego_weapon_range"), reach - 3, add), slot);
			return attributes.build();
		}
	}
}
