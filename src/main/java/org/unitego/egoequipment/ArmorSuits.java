package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import top.theillusivec4.curios.api.CurioAttributeModifiers;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.unitego.egoequipment.ArmorSuits.Grade.*;

final class ArmorSuits {
	private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("lobecorp");
	static final Map<DeferredItem<Suit>, Identifier> MODELS = new LinkedHashMap<>();

	enum Grade {
		ZAYIN(6, 1.5, 0), TETH(13, 3, 0), HE(17, 6, 0.075), WAW(20, 9, 0.15), ALEPH(22, 12, 0.3);

		final double defense;
		final double toughness;
		final double knockback;

		Grade(double defense, double toughness, double knockback) {
			this.defense = defense;
			this.toughness = toughness;
			this.knockback = knockback;
		}
	}

	static void init(IEventBus bus) {
		suit("penitence", ZAYIN, 0.9, 0.8, 0.9, 2);
		suit("soda", ZAYIN, 0.8, 1, 1, 2);
		suit("wingbeat", ZAYIN, 0.8, 0.8, 1, 2);
		suit("standard_training_ego", TETH, 0.5, 1, 1.5, 2);
		suit("fourth_match_flame", TETH, 0.6, 1, 1.5, 2);
		modeled("in_the_name_of_love_and_hate", TETH, 0.7, 0.8, 0.4, 2);
		suit("red_eyes", TETH, 0.8, 0.8, 0.8, 2);
		suit("horn", TETH, 0.8, 0.8, 1.5, 2);
		suit("solitude", TETH, 1.5, 0.8, 0.8, 2);
		suit("screaming_wedge", TETH, 1.2, 0.6, 1, 2);
		suit("noise", TETH, 1.2, 0.7, 0.6, 2);
		suit("wrist_cutter", TETH, 1, 0.6, 1.2, 2);
		suit("fragments_from_somewhere", TETH, 1, 1.2, 0.6, 2);
		suit("regret", TETH, 0.7, 1.2, 0.8, 2);
		suit("beak", TETH, 0.7, 0.8, 1.2, 2);
		suit("lantern", TETH, 0.8, 0.7, 1.2, 2);
		suit("today_is_expression", TETH, 0.7, 0.6, 1.5, 2);
		suit("so_cute", TETH, 0.8, 1.5, 0.8, 2);
		suit("life_for_a_daredevil", TETH, 0.6, 0.9, 0.9, 2);
		suit("engulfing_dream", TETH, 1.2, 0.8, 0.7, 2);
		suit("cherry_blossoms", TETH, 1.2, 0.6, 0.7, 2);
		suit("tough", TETH, 1, 1, 0.8, 2);
		suit("bear_paws", HE, 0.8, 1, 1, 1.5);
		suit("sanguine_desire", HE, 0.5, 1.2, 0.8, 1.5);
		suit("syrinx", HE, 1.2, 0.5, 0.8, 1.5);
		suit("da_capo", HE, 0.5, 0.2, 0.5, 1.5);
		suit("logging", HE, 0.8, 1.2, 0.8, 1.5);
		suit("frost_splinter", HE, 1.3, 0.6, 0.8, 1.5);
		suit("grinder_mk4", HE, 0.6, 1.3, 0.9, 1.5);
		suit("christmas", HE, 0.8, 0.6, 1.3, 1.5);
		suit("hornet", HE, 0.7, 0.7, 0.7, 1.5);
		suit("our_galaxy", HE, 0.8, 0.8, 1.2, 1.5);
		suit("laetitia", HE, 0.7, 0.7, 0.7, 1.5);
		suit("solemn_lament", HE, 1.2, 0.8, 0.5, 1.5);
		modeled("magic_bullet", HE, 0.7, 0.7, 0.7, 1.5);
		suit("black_swan", HE, 0.6, 1.2, 0.8, 1.5);
		suit("pleasure", HE, 1.2, 0.8, 0.8, 1.5);
		suit("gaze", HE, 1, 0.8, 1, 1.5);
		suit("harvest", HE, 0.6, 0.8, 1.3, 1.5);
		suit("lamp", WAW, 0.8, 0.7, 0.4, 1.5);
		suit("green_stem", WAW, 0.8, 1.2, 0.6, 1.5);
		suit("crimson_scar", WAW, 0.6, 0.6, 0.6, 1.5);
		suit("cobalt_scar", WAW, 0.4, 0.8, 0.7, 2);
		suit("faint_aroma", WAW, 1.2, 0.6, 0.8, 1.5);
		suit("gold_rush", WAW, 0.4, 0.7, 0.8, 2);
		suit("spore", WAW, 0.8, 0.6, 1.2, 1.5);
		suit("ecstasy", WAW, 0.8, 0.8, 0.8, 1.5);
		suit("heaven", WAW, 1.2, 0.8, 0.6, 1.5);
		suit("the_sword_sharpened_with_tears", WAW, 0.8, 0.8, 0.8, 0.8);
		suit("exuviae", WAW, 0.6, 0.8, 1.2, 1.5);
		suit("feather_of_honor", WAW, 0.6, 0.6, 1.3, 2);
		suit("discord", WAW, 1.2, 0.8, 0.6, 1.5);
		suit("moonlight", WAW, 0.8, 0.4, 0.7, 2);
		suit("hypocrisy", WAW, 0.7, 0.5, 1.3, 1.5);
		suit("amita", WAW, 0.5, 1.3, 0.7, 1.5);
		suit("mimicry", ALEPH, 0.2, 0.5, 0.5, 1);
		suit("paradise_lost", ALEPH, 0.5, 0.5, 0.5, 0.3);
		suit("justitia", ALEPH, 0.5, 0.5, 0.5, 0.5);
		suit("twilight", ALEPH, 0.3, 0.3, 0.3, 0.5);
		suit("smile", ALEPH, 0.5, 0.5, 0.2, 1);
		suit("sound_of_a_star", ALEPH, 0.4, 0.4, 0.4, 1);
		suit("adoration", ALEPH, 0.3, 0.6, 0.3, 1);
		suit("pink", ALEPH, 0.5, 0.3, 0.4, 1);
		ITEMS.register(bus);
		bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
			if (event.getTabKey() == CreativeModeTabs.COMBAT) {
				for (var item : ITEMS.getEntries()) event.accept(item.get());
			}
		});
	}

	private static void modeled(String name, Grade grade, double physical, double spirit, double erosion, double soul) {
		MODELS.put(suit(name, grade, physical, spirit, erosion, soul), Identifier.fromNamespaceAndPath("lobecorp", "armor/" + name));
	}

	private static DeferredItem<Suit> suit(String name, Grade grade, double physical, double spirit, double erosion, double soul) {
		return ITEMS.registerItem(name + "_suit", properties -> {
			var modifiers = CurioAttributeModifiers.builder();
			add(modifiers, Attributes.ARMOR, grade.defense);
			add(modifiers, Attributes.ARMOR_TOUGHNESS, grade.toughness);
			add(modifiers, Attributes.KNOCKBACK_RESISTANCE, grade.knockback);
			add(modifiers, CombatAttributes.PHYSICAL, physical - 1);
			add(modifiers, CombatAttributes.SPIRIT, spirit - 1);
			add(modifiers, CombatAttributes.EROSION, erosion - 1.5);
			add(modifiers, CombatAttributes.SOUL, soul - 2);
			return new Suit(properties, modifiers.build());
		});
	}

	private static void add(CurioAttributeModifiers.Builder builder, Holder<Attribute> attribute, double value) {
		if (value != 0) builder.addModifier(attribute, new AttributeModifier(
				Identifier.fromNamespaceAndPath("lobecorp", "ego_suit"), value, AttributeModifier.Operation.ADD_VALUE));
	}

	static final class Suit extends Item implements ICurioItem, GeoItem {
		private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
		@Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
		@Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
		private final CurioAttributeModifiers modifiers;

		Suit(Properties properties, CurioAttributeModifiers modifiers) {
			super(properties.stacksTo(1).fireResistant());
			this.modifiers = modifiers;
		}

		@Override
		public CurioAttributeModifiers getDefaultCurioAttributeModifiers(ItemStack stack) { return modifiers; }

		@Override
		public boolean canEquip(SlotContext context, ItemStack stack) {
			return context.identifier().equals("ego_curios_suit");
		}
	}
}
