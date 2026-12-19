package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;
import org.unitego.seedoflight.api.containment.EmployeeEquipmentEvent;
import top.theillusivec4.curios.api.CurioAttributeModifiers;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.CuriosDataComponents;
import top.theillusivec4.curios.api.SlotAttribute;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;
import top.theillusivec4.curios.api.type.capability.ICurioItem;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static org.unitego.egoequipment.ArmorSuits.Grade.*;

final class ArmorSuits {
	private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("lobecorp");
	static final Map<DeferredItem<Suit>, Identifier> MODELS = new LinkedHashMap<>();
	private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "ego_equipment");
	static final DeferredHolder<AttachmentType<?>, AttachmentType<CurioAttributeModifiers>> ACTIVE = TYPES.register(
			"active_suit", () -> AttachmentType.builder(() -> CurioAttributeModifiers.EMPTY).build());
	private static final String SLOT = "ego_curios_suit";
	static final List<ArmorType> PARTS = List.of(ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS);

	enum Grade {
		ZAYIN(3, 2, 1, 0.5, 0), TETH(6, 5, 2, 1, 0), HE(8, 6, 3, 2, 0.025),
		WAW(9, 7, 4, 3, 0.05), ALEPH(10, 8, 4, 4, 0.1);

		final double defense;
		final double toughness;
		final double knockback;
		final Map<ArmorType, Integer> byPart;

		Grade(int chest, int legs, int feet, double toughness, double knockback) {
			byPart = Map.of(ArmorType.CHESTPLATE, chest, ArmorType.LEGGINGS, legs, ArmorType.BOOTS, feet);
			this.defense = chest + legs + feet;
			this.toughness = toughness;
			this.knockback = knockback;
		}
	}

	static void init(IEventBus bus) {
		TYPES.register(bus);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (CurioAttributeModifierEvent event) -> {
			if (event.getItemStack().getItem() instanceof Suit) {
				event.removeIf(event.getDefaultModifiers().modifiers()::contains);
			}
		});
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
		for (var part : PARTS) {
			ITEMS.registerItem(name + "_" + part.getName(), properties -> {
				var modifiers = ItemAttributeModifiers.builder();
				addPart(modifiers, part, Attributes.ARMOR, grade.byPart.get(part));
				addPart(modifiers, part, Attributes.ARMOR_TOUGHNESS, grade.toughness);
				addPart(modifiers, part, Attributes.KNOCKBACK_RESISTANCE, grade.knockback);
				addPart(modifiers, part, CombatAttributes.PHYSICAL, resistance(part, physical, 1));
				addPart(modifiers, part, CombatAttributes.SPIRIT, resistance(part, spirit, 1));
				addPart(modifiers, part, CombatAttributes.EROSION, resistance(part, erosion, 1.5));
				addPart(modifiers, part, CombatAttributes.SOUL, resistance(part, soul, 2));
				return new Piece(describe(properties, name, grade), part, modifiers.build());
			});
		}
		return ITEMS.registerItem(name + "_suit", properties -> new Suit(describe(properties, name, grade), name, grade,
				Map.of(CombatAttributes.PHYSICAL, physical - 1, CombatAttributes.SPIRIT, spirit - 1,
						CombatAttributes.EROSION, erosion - 1.5, CombatAttributes.SOUL, soul - 2)));
	}

	private static Item.Properties describe(Item.Properties properties, String name, Grade grade) {
		return properties.component(EquipmentComponents.DANGER_LEVEL.get(), grade.name().toLowerCase(Locale.ROOT))
				.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("armor_suit.lobecorp." + name + ".description"))));
	}

	static double resistance(ArmorType part, double value, double base) {
		double offset = switch (part) {
			case CHESTPLATE -> 0.01;
			case LEGGINGS -> 0;
			case BOOTS -> -0.01;
			default -> throw new IllegalArgumentException("Unsupported armor part: " + part);
		};
		return (value - base) / 3 + offset;
	}

	private static void addPart(ItemAttributeModifiers.Builder builder, ArmorType part,
	                            Holder<Attribute> attribute, double value) {
		builder.add(attribute, new AttributeModifier(pieceId(part), value, AttributeModifier.Operation.ADD_VALUE),
				EquipmentSlotGroup.bySlot(part.getSlot()));
	}

	private static Identifier pieceId(ArmorType part) {
		return Identifier.fromNamespaceAndPath("lobecorp", "ego_armor/" + part.getName());
	}

	static final class Piece extends Item {
		private final ArmorType type;
		private final Identifier modifierId;
		final ItemAttributeModifiers modifiers;

		Piece(Properties properties, ArmorType type, ItemAttributeModifiers modifiers) {
			super(properties.attributes(modifiers).stacksTo(1).fireResistant().enchantable(9).setNoCombineRepair()
					.component(DataComponents.EQUIPPABLE, Equippable.builder(type.getSlot())
							.setEquipSound(SoundEvents.ARMOR_EQUIP_IRON).setAsset(EquipmentAssets.IRON).build()));
			this.type = type;
			modifierId = pieceId(type);
			this.modifiers = modifiers;
		}
	}

	private static void add(CurioAttributeModifiers.Builder builder, Identifier id,
	                        Holder<Attribute> attribute, double value) {
		if (value == 0) return;
		builder.addModifier(attribute, new AttributeModifier(id, value, AttributeModifier.Operation.ADD_VALUE));
	}

	static void equip(EmployeeEquipmentEvent event) {
		if (event.handled()) return;
		var wearer = event.employee();
		var player = event.supervisor();
		var held = player.getItemInHand(event.hand());
		if (!held.isEmpty() && !(held.getItem() instanceof Suit)) return;
		var handler = CuriosApi.getCuriosInventory(wearer).flatMap(inventory -> inventory.getStacksHandler(SLOT)).orElse(null);
		if (handler == null || handler.getStacks().getSlots() < 1) return;
		var slot = handler.getStacks();
		var equipped = slot.getStackInSlot(0);
		if (held.isEmpty() && equipped.getItem() instanceof Suit) {
			slot.setStackInSlot(0, ItemStack.EMPTY);
			player.setItemInHand(event.hand(), equipped);
		} else if (held.getItem() instanceof Suit suit && equipped.isEmpty()
				&& suit.canEquipFromUse(new SlotContext(SLOT, wearer, 0, false, true), held)) {
			slot.setStackInSlot(0, held.copyWithCount(1));
			if (!player.isCreative()) held.shrink(1);
		} else return;
		event.complete();
	}

	static final class Suit extends Item implements ICurioItem, GeoItem {
		private static final Identifier RESISTANCE = Identifier.fromNamespaceAndPath("lobecorp", "ego_suit_resistance");
		private final Map<ArmorType, Identifier> bonuses = new EnumMap<>(ArmorType.class);
		private final Map<Holder<Attribute>, Double> resistanceDeltas;
		private final CurioAttributeModifiers modifiers;
		private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
		@Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
		@Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}

		Suit(Properties properties, String name, Grade grade, Map<Holder<Attribute>, Double> resistanceDeltas) {
			super(properties.stacksTo(1).fireResistant());
			this.resistanceDeltas = resistanceDeltas;
			var builder = CurioAttributeModifiers.builder();
			for (var part : PARTS) {
				var id = Identifier.fromNamespaceAndPath("lobecorp", name + "_" + part.getName() + "_suit_bonus");
				bonuses.put(part, id);
				add(builder, id, Attributes.ARMOR, grade.byPart.get(part));
				add(builder, id, Attributes.ARMOR_TOUGHNESS, grade.toughness);
				add(builder, id, Attributes.KNOCKBACK_RESISTANCE, grade.knockback);
			}
			modifiers = builder.build();
		}

		@Override
		public CurioAttributeModifiers getDefaultCurioAttributeModifiers(ItemStack stack) { return modifiers; }

		private static boolean primary(SlotContext context) {
			return context.identifier().equals(SLOT) && context.index() == 0 && !context.cosmetic();
		}

		private static Optional<ICurioStacksHandler> current(SlotContext context, ItemStack stack) {
			return CuriosApi.getCuriosInventory(context.entity()).flatMap(inventory -> inventory.getStacksHandler(SLOT))
					.filter(handler -> handler.getStacks().getSlots() > 0 && handler.getStacks().getStackInSlot(0) == stack);
		}

		@Override
		public boolean canEquip(SlotContext context, ItemStack stack) {
			return primary(context) && (VirtueRequirements.NONE.forStack(stack).canUse(context.entity())
					|| current(context, stack).isPresent());
		}

		@Override
		public boolean canEquipFromUse(SlotContext context, ItemStack stack) {
			return primary(context) && VirtueRequirements.NONE.forStack(stack).canUse(context.entity());
		}

		@Override
		public void onEquip(SlotContext context, ItemStack previous, ItemStack stack) {
			curioTick(context, stack);
		}

		@Override
		public void curioTick(SlotContext context, ItemStack stack) {
			var wearer = context.entity();
			if (!primary(context) || wearer.level().isClientSide()) return;
			var handler = current(context, stack).orElse(null);
			if (handler == null) return;
			var active = handler.getActiveStates();
			if ((active != null && !active.isEmpty() && !active.getFirst())
					|| !VirtueRequirements.NONE.forStack(stack).canUse(wearer)) {
				clear(context);
				return;
			}
			var pieces = new ArrayList<Piece>(PARTS.size());
			for (var part : PARTS) {
				var equipped = wearer.getItemBySlot(part.getSlot());
				if (equipped != null && equipped.getItem() instanceof Piece piece && piece.type == part) pieces.add(piece);
			}
			update(context, nativeModifiers(stack, pieces));
			updateResistance(wearer, pieces);
		}

		private CurioAttributeModifiers nativeModifiers(ItemStack stack, List<Piece> pieces) {
			var custom = CuriosDataComponents.getCurioAttributeModifiersOrEmpty(stack);
			if (!custom.modifiers().isEmpty()) return custom;
			if (pieces.isEmpty()) return modifiers;
			var entries = new ArrayList<>(modifiers.modifiers());
			for (var piece : pieces) {
				var id = bonuses.get(piece.type);
				entries.removeIf(entry -> entry.modifier().id().equals(id));
			}
			return entries.isEmpty() ? CurioAttributeModifiers.EMPTY : new CurioAttributeModifiers(List.copyOf(entries), true);
		}

		private void updateResistance(LivingEntity wearer, List<Piece> pieces) {
			// 光之种直接读取最终属性。只抵消已生效的旧分件加值，保留其他来源和原版乘算顺序。
			resistanceDeltas.forEach((attribute, delta) -> {
				var instance = wearer.getAttribute(attribute);
				if (instance == null) return;
				double amount = delta;
				for (var piece : pieces) {
					var legacy = instance.getModifier(piece.modifierId);
					if (legacy != null) amount -= legacy.amount();
				}
				var previous = instance.getModifier(RESISTANCE);
				if (amount == 0) {
					if (previous != null) instance.removeModifier(RESISTANCE);
				} else if (previous == null || previous.amount() != amount) {
					instance.addOrUpdateTransientModifier(new AttributeModifier(RESISTANCE, amount,
							AttributeModifier.Operation.ADD_VALUE));
				}
			});
		}

		@Override
		public void onUnequip(SlotContext context, ItemStack next, ItemStack stack) {
			if (primary(context) && !context.entity().level().isClientSide()) clear(context);
		}

		private void clear(SlotContext context) {
			update(context, CurioAttributeModifiers.EMPTY);
			for (var attribute : resistanceDeltas.keySet()) {
				var instance = context.entity().getAttribute(attribute);
				if (instance != null) instance.removeModifier(RESISTANCE);
			}
		}

		private static void update(SlotContext context, CurioAttributeModifiers next) {
			var wearer = context.entity();
			var previous = wearer.getExistingDataOrNull(ACTIVE);
			if (next.equals(previous)) return;
			if (previous != null) {
				previous.forEach(context, (attribute, modifier) -> {
					if (attribute.value() instanceof SlotAttribute slot) {
						CuriosApi.getCuriosInventory(wearer).ifPresent(handler -> handler.removeSlotModifier(slot.id(), modifier.id()));
					} else {
						var instance = wearer.getAttribute(attribute);
						if (instance != null) instance.removeModifier(modifier.id());
					}
				});
			}
			if (next == CurioAttributeModifiers.EMPTY) {
				if (previous != null) wearer.removeData(ACTIVE);
				return;
			}
			next.forEach(context, (attribute, modifier) -> {
				if (attribute.value() instanceof SlotAttribute slot) {
					CuriosApi.getCuriosInventory(wearer).ifPresent(handler -> handler.addTransientSlotModifier(
							slot.id(), modifier.id(), modifier.amount(), modifier.operation()));
				} else {
					var instance = wearer.getAttribute(attribute);
					if (instance != null) instance.addOrUpdateTransientModifier(modifier);
				}
			});
			wearer.setData(ACTIVE, next);
		}
	}
}
