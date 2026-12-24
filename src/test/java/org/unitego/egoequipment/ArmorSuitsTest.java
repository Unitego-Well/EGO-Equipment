package org.unitego.egoequipment;

import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.unitego.seedoflight.api.combat.CombatAttributes;
import org.unitego.seedoflight.api.combat.CombatResources;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;
import org.unitego.seedoflight.api.virtue.VirtueType;
import top.theillusivec4.curios.api.CurioAttributeModifiers;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.CuriosDataComponents;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;
import top.theillusivec4.curios.api.type.ISlotType;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static net.minecraft.world.entity.EquipmentSlot.*;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArmorSuitsTest {
	private static final double EPSILON = 1.0e-9;
	private final ServerPlayer wearer = mock(ServerPlayer.class);
	private final SlotContext context = new SlotContext("ego_curios_suit", wearer, 0, false, true);
	private final AttachmentHolder data = new AttachmentHolder() {};
	private final Map<EquipmentSlot, ItemStack> armor = new EnumMap<>(EquipmentSlot.class);
	private final NonNullList<Boolean> active = NonNullList.withSize(1, true);
	private MockedStatic<CuriosApi> api;
	private MockedStatic<ISlotType> types;
	private ItemStack equipped = ItemStack.EMPTY;

	@BeforeEach void setup() {
		when(wearer.level()).thenReturn(mock(ServerLevel.class));
		when(wearer.getItemBySlot(any())).thenAnswer(call -> armor.getOrDefault(call.getArgument(0), ItemStack.EMPTY));
		when(wearer.getExistingDataOrNull(ArmorSuits.ACTIVE))
				.thenAnswer(call -> data.getExistingDataOrNull(ArmorSuits.ACTIVE));
		when(wearer.setData(eq(ArmorSuits.ACTIVE), any()))
				.thenAnswer(call -> data.setData(ArmorSuits.ACTIVE, call.getArgument(1)));
		when(wearer.removeData(ArmorSuits.ACTIVE)).thenAnswer(call -> data.removeData(ArmorSuits.ACTIVE));
		for (Holder<Attribute> attribute : List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS,
				Attributes.KNOCKBACK_RESISTANCE, CombatAttributes.PHYSICAL, CombatAttributes.SPIRIT,
				CombatAttributes.EROSION, CombatAttributes.SOUL, VirtueType.FORTITUDE.attribute())) {
			var instance = new AttributeInstance(attribute, ignored -> {});
			when(wearer.getAttribute(attribute)).thenReturn(instance);
			when(wearer.getAttributeValue(attribute)).thenAnswer(call -> instance.getValue());
		}
		var inventory = mock(ICuriosItemHandler.class);
		var handler = mock(ICurioStacksHandler.class);
		var stacks = mock(IDynamicStackHandler.class);
		when(inventory.getStacksHandler(context.identifier())).thenReturn(Optional.of(handler));
		when(handler.getActiveStates()).thenReturn(active);
		when(handler.getStacks()).thenReturn(stacks);
		when(stacks.getSlots()).thenReturn(1);
		when(stacks.getStackInSlot(0)).thenAnswer(call -> equipped);
		var type = mock(ISlotType.class);
		types = mockStatic(ISlotType.class);
		types.when(() -> ISlotType.get(context.identifier())).thenReturn(type);
		api = mockStatic(CuriosApi.class);
		api.when(() -> CuriosApi.getCuriosInventory(wearer)).thenReturn(Optional.of(inventory));
	}

	@AfterEach void release() {
		if (api != null) api.close();
		if (types != null) types.close();
	}

	private void wear(EquipmentSlot slot, String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name));
		var piece = assertInstanceOf(ArmorSuits.Piece.class, item);
		var components = DataComponentMap.builder().set(DataComponents.ATTRIBUTE_MODIFIERS, piece.modifiers).build();
		wear(slot, new ItemStack(Holder.direct(item, components)));
	}

	private void wear(EquipmentSlot slot, ItemStack next) {
		var previous = armor.put(slot, next);
		if (previous != null) previous.forEachModifier(slot, (attribute, modifier) ->
				wearer.getAttribute(attribute).removeModifier(modifier.id()));
		if (!next.isEmpty()) next.forEachModifier(slot, (attribute, modifier) ->
				wearer.getAttribute(attribute).addTransientModifier(modifier));
	}

	private void equip(ItemStack next) {
		var previous = equipped;
		equipped = next;
		if (previous.getItem() instanceof ArmorSuits.Suit suit) suit.onUnequip(context, next, previous);
		if (next.getItem() instanceof ArmorSuits.Suit suit) suit.onEquip(context, previous, next);
	}

	private static ItemStack suit(String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_suit"));
		assertInstanceOf(ArmorSuits.Suit.class, item);
		return new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
	}

	private void tick() {
		((ArmorSuits.Suit) equipped.getItem()).curioTick(context, equipped);
	}

	private void assertArmor(double defense, double toughness, double knockback) {
		assertEquals(defense, wearer.getAttributeValue(Attributes.ARMOR), EPSILON);
		assertEquals(toughness, wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS), EPSILON);
		assertEquals(knockback, wearer.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), EPSILON);
	}

	private void assertColors(double physical, double spirit, double erosion, double soul) {
		assertEquals(physical, wearer.getAttributeValue(CombatAttributes.PHYSICAL), EPSILON);
		assertEquals(spirit, wearer.getAttributeValue(CombatAttributes.SPIRIT), EPSILON);
		assertEquals(erosion, wearer.getAttributeValue(CombatAttributes.EROSION), EPSILON);
		assertEquals(soul, wearer.getAttributeValue(CombatAttributes.SOUL), EPSILON);
	}

	@Test void mixedGradesFillOnlyVacantPartsAndUseOneSuitForAllFourDamageChannels() {
		wear(CHEST, "penitence_chestplate");
		equip(suit("mimicry"));
		assertArmor(15, 8.5, 0.2);
		assertColors(0.2, 0.5, 0.5, 1);
		wear(LEGS, "magic_bullet_leggings");
		tick();
		assertArmor(13, 6.5, 0.125);
		wear(FEET, "lamp_boots");
		tick();
		tick();
		assertArmor(13, 5.5, 0.075);
		assertColors(0.2, 0.5, 0.5, 1);
		assertEquals(24.5F, CombatResources.resolve(wearer, Map.of(Channel.PHYSICS, 10F, Channel.SPIRIT, 10F,
				Channel.EROSION, 10F, Channel.THE_SOUL, 10F)), 1.0e-5F);
		equip(suit("penitence"));
		assertArmor(13, 5.5, 0.075);
		assertColors(0.9, 0.8, 0.9, 2);
		equip(ItemStack.EMPTY);
		assertArmor(13, 5.5, 0.075);
		assertColors(0.8, 2.2 / 3, 2.0 / 3, 5.0 / 3);
	}

	@Test void changingTheSameSlotRecomputesResistanceAndIgnoresWrongSlotsAndUnrelatedItems() {
		equip(suit("mimicry"));
		wear(CHEST, "magic_bullet_chestplate");
		tick();
		assertArmor(20, 10, 0.225);
		assertColors(0.2, 0.5, 0.5, 1);
		wear(CHEST, "mimicry_chestplate");
		tick();
		assertArmor(22, 12, 0.3);
		assertColors(0.2, 0.5, 0.5, 1);
		wear(CHEST, "lamp_boots");
		var leggings = new ItemStack(Holder.direct(Items.IRON_LEGGINGS, DataComponentMap.EMPTY));
		var bonus = new AttributeModifier(Identifier.parse("minecraft:armor.leggings"), 5, ADD_VALUE);
		leggings.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, bonus, EquipmentSlotGroup.bySlot(LEGS)).build());
		wear(LEGS, leggings);
		tick();
		assertArmor(27, 12, 0.3);
		assertColors(0.2, 0.5, 0.5, 1);
		equip(ItemStack.EMPTY);
		assertArmor(5, 0, 0);
		assertColors(1, 1, 1.5, 2);
		assertNull(data.getExistingDataOrNull(ArmorSuits.ACTIVE));
	}

	@Test void qualificationAndSlotActivationRestoreTheActualPiecesWithoutEjectingTheSuit() {
		var stack = suit("mimicry");
		var item = (ArmorSuits.Suit) stack.getItem();
		var requirement = VirtueRequirements.fromLegacy(2, 0, 0, 0, 0);
		var encoded = VirtueRequirements.CODEC.encodeStart(NbtOps.INSTANCE, requirement).getOrThrow();
		stack.set(EquipmentComponents.REQUIREMENTS.get(), CustomData.of(encoded.asCompound().orElseThrow()));
		var points = wearer.getAttribute(VirtueType.FORTITUDE.attribute());
		points.setBaseValue(30);
		wear(LEGS, "magic_bullet_leggings");
		equip(stack);
		assertArmor(20, 10, 0.225);
		points.setBaseValue(29);
		tick();
		assertTrue(item.canEquip(context, stack));
		assertFalse(item.canEquipFromUse(context, stack));
		assertArmor(6, 2, 0.025);
		assertColors(0.9, 0.9, 3.7 / 3, 5.5 / 3);
		points.setBaseValue(30);
		tick();
		assertArmor(20, 10, 0.225);
		assertColors(0.2, 0.5, 0.5, 1);
		active.set(0, false);
		tick();
		assertArmor(6, 2, 0.025);
		assertColors(0.9, 0.9, 3.7 / 3, 5.5 / 3);
		wear(LEGS, ItemStack.EMPTY);
		active.set(0, true);
		tick();
		assertArmor(22, 12, 0.3);
		assertColors(0.2, 0.5, 0.5, 1);
	}

	@Test void onlyTheWornPieceIdIsOffsetBeforeExternalMultipliersAndCuriosKeepsOtherListeners() {
		wear(CHEST, "soda_chestplate");
		var physical = wearer.getAttribute(CombatAttributes.PHYSICAL);
		physical.setBaseValue(1.2);
		var legacy = Identifier.parse("lobecorp:ego_armor/chestplate");
		physical.addOrUpdateTransientModifier(new AttributeModifier(legacy, 0.25, ADD_VALUE));
		physical.addTransientModifier(new AttributeModifier(Identifier.parse("test:flat"), 0.1, ADD_VALUE));
		physical.addTransientModifier(new AttributeModifier(Identifier.parse("test:base"), 0.5, ADD_MULTIPLIED_BASE));
		physical.addTransientModifier(new AttributeModifier(Identifier.parse("test:total"), 0.2, ADD_MULTIPLIED_TOTAL));
		var stack = suit("mimicry");
		var defaults = ((ArmorSuits.Suit) stack.getItem()).getDefaultCurioAttributeModifiers(stack);
		var event = new CurioAttributeModifierEvent(stack, defaults);
		var external = new AttributeModifier(Identifier.parse("test:extra"), 2, ADD_VALUE);
		assertTrue(event.addModifier(Attributes.ARMOR, external));
		var retained = NeoForge.EVENT_BUS.post(event).build().modifiers();
		assertEquals(1, retained.size());
		assertEquals(external, retained.getFirst().modifier());
		equip(stack);
		assertEquals(0.9, physical.getValue(), EPSILON);
		assertEquals(9F, CombatResources.resolve(wearer, Map.of(Channel.PHYSICS, 10F)), 1.0e-5F);
		physical.removeModifier(legacy);
		tick();
		assertEquals(0.9, physical.getValue(), EPSILON);
		equip(ItemStack.EMPTY);
		assertEquals(2.34, physical.getValue(), EPSILON);
		assertEquals(3, physical.getModifiers().size());
	}

	@Test void stackOverridesReplaceNativeArmorButStillComposeWithTheSuitResistance() {
		wear(LEGS, "magic_bullet_leggings");
		var stack = suit("mimicry");
		var bonus = Identifier.parse("test:custom");
		var custom = CurioAttributeModifiers.builder()
				.addModifier(Attributes.ARMOR, new AttributeModifier(bonus, 2, ADD_VALUE))
				.addModifier(CombatAttributes.SPIRIT, new AttributeModifier(bonus, 0.125, ADD_VALUE)).build();
		CuriosDataComponents.updateCurioAttributeModifiers(stack, previous -> custom);
		equip(stack);
		tick();
		assertArmor(8, 2, 0.025);
		assertColors(0.2, 0.625, 0.5, 1);
		CuriosDataComponents.updateCurioAttributeModifiers(stack, previous -> CurioAttributeModifiers.EMPTY);
		tick();
		assertArmor(20, 10, 0.225);
		assertColors(0.2, 0.5, 0.5, 1);
		equip(ItemStack.EMPTY);
		assertArmor(6, 2, 0.025);
		assertColors(0.9, 0.9, 3.7 / 3, 5.5 / 3);
	}
}
