package org.unitego.egoequipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.neoforged.neoforge.common.ItemAbilities;
import org.junit.jupiter.api.Test;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WeaponToolTest {
	private static Weapons.Weapon weapon(String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_weapon"));
		return assertInstanceOf(Weapons.Weapon.class, item);
	}

	// 纯代码测试尚未加载数据包，使用同一套注册逻辑构造直持有者的默认组件。
	private static ItemStack stack(Weapons.Weapon weapon) {
		if (weapon.builtInRegistryHolder().areComponentsBound()) return weapon.getDefaultInstance();
		var defaults = DataComponentMap.builder().addAll(DataComponents.COMMON_ITEM_COMPONENTS);
		var lookup = mock(HolderLookup.Provider.class);
		when(lookup.getOrThrow(BlockTags.SWORD_INSTANTLY_MINES))
				.thenReturn(HolderSet.emptyNamed(BuiltInRegistries.BLOCK, BlockTags.SWORD_INSTANTLY_MINES));
		when(lookup.getOrThrow(BlockTags.SWORD_EFFICIENT))
				.thenReturn(HolderSet.emptyNamed(BuiltInRegistries.BLOCK, BlockTags.SWORD_EFFICIENT));
		weapon.tool.configure(new Item.Properties() {
			@Override public <T> Item.Properties component(DataComponentType<T> type, T value) {
				defaults.set(type, value);
				return this;
			}

			@Override public <T> Item.Properties delayedComponent(DataComponentType<T> type, DataComponentInitializers.SingleComponentInitializer<T> initializer) {
				return component(type, initializer.create(lookup));
			}
		});
		return new ItemStack(Holder.direct(weapon, defaults.build()));
	}

	@Test void onlyOriginalFourToolsHaveBindingsAndSwordsMineCobwebsWithoutIronDurability() {
		var items = BuiltInRegistries.ITEM;
		var tools = items.stream().filter(item -> item instanceof Weapons.Weapon weapon && weapon.tool != null)
				.map(item -> items.getKey(item).getPath()).collect(Collectors.toSet());
		assertEquals(Set.of("comprehension_teth_weapon", "comprehension_he_weapon", "red_eyes_tachi_weapon", "sanguine_desire_weapon"), tools);
		var swords = Map.of("comprehension_teth", 2, "comprehension_he", 4, "red_eyes_tachi", 2);
		for (var entry : swords.entrySet()) {
			var weapon = weapon(entry.getKey());
			var stack = stack(weapon);
			assertTrue(weapon.nativeMelee);
			assertTrue(stack.canPerformAction(ItemAbilities.SWORD_SWEEP));
			assertFalse(stack.canPerformAction(ItemAbilities.AXE_STRIP));
			assertEquals(new Weapon(1), stack.get(DataComponents.WEAPON));
			assertEquals(15F, stack.getDestroySpeed(Blocks.COBWEB.defaultBlockState()));
			assertTrue(stack.isCorrectToolForDrops(Blocks.COBWEB.defaultBlockState()));
			var tool = stack.get(DataComponents.TOOL);
			assertFalse(tool.canDestroyBlocksInCreative());
			assertEquals(2, tool.damagePerBlock());
			assertEquals(Float.MAX_VALUE, tool.rules().get(1).speed().orElseThrow());
			assertEquals(1.5F, tool.rules().get(2).speed().orElseThrow());
			assertTrue(stack.isEnchantable());
			assertEquals(entry.getValue(), stack.get(DataComponents.ENCHANTABLE).value());
			assertFalse(stack.isDamageableItem());
		}
		assertSame(AttackPattern.BLACK, weapon("comprehension_teth").pattern);
		assertSame(AttackPattern.BLACK, weapon("comprehension_he").pattern);
		assertSame(AttackPattern.HUNTING, weapon("red_eyes_tachi").pattern);
	}

	@Test void axeStripsAlongTheOriginalAxisAndRespectsStackRequirements() {
		var axe = weapon("sanguine_desire");
		var stack = stack(axe);
		assertTrue(axe.nativeMelee);
		assertSame(AttackPattern.NORMAL, axe.pattern);
		assertTrue(stack.canPerformAction(ItemAbilities.AXE_STRIP));
		assertTrue(stack.canPerformAction(ItemAbilities.AXE_SCRAPE));
		assertTrue(stack.canPerformAction(ItemAbilities.AXE_WAX_OFF));
		assertFalse(stack.canPerformAction(ItemAbilities.SWORD_SWEEP));
		assertEquals(new Weapon(2, Weapon.AXE_DISABLES_BLOCKING_FOR_SECONDS), stack.get(DataComponents.WEAPON));
		assertNull(stack.get(DataComponents.TOOL));
		assertTrue(stack.isEnchantable());
		assertEquals(4, stack.get(DataComponents.ENCHANTABLE).value());
		assertFalse(stack.isDamageableItem());
		var player = mock(Player.class);
		var level = mock(Level.class);
		var context = mock(UseOnContext.class);
		var position = new BlockPos(3, 7, 9);
		var log = Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
		var stripped = Blocks.STRIPPED_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
		when(level.getBlockState(position)).thenReturn(log);
		when(player.getOffhandItem()).thenReturn(ItemStack.EMPTY);
		when(context.getLevel()).thenReturn(level);
		when(context.getHand()).thenReturn(InteractionHand.MAIN_HAND);
		when(context.getPlayer()).thenReturn(player);
		when(context.getClickedPos()).thenReturn(position);
		when(context.getItemInHand()).thenReturn(stack);
		var rule = VirtueRequirements.builder().atLeast(VirtueRequirements.Target.FORTITUDE, VirtueRequirements.Scale.RAW_VALUE, 20).build();
		var encoded = VirtueRequirements.CODEC.encodeStart(NbtOps.INSTANCE, rule).getOrThrow();
		stack.set(EquipmentComponents.REQUIREMENTS.get(), CustomData.of(encoded.asCompound().orElseThrow()));
		assertSame(InteractionResult.FAIL, axe.useOn(context));
		verify(level, never()).getBlockState(position);
		when(player.getMaxHealth()).thenReturn(20F);
		assertSame(InteractionResult.SUCCESS, axe.useOn(context));
		verify(level).setBlock(position, stripped, 11);
		assertFalse(stack.isDamaged());
	}

	@Test void anvilAndTableUseTheCorrespondingVanillaToolAndRespectPrimaryItems() {
		var swords = HolderSet.direct(Items.IRON_SWORD.builtInRegistryHolder());
		var both = HolderSet.direct(Items.IRON_SWORD.builtInRegistryHolder(), Items.IRON_AXE.builtInRegistryHolder());
		var cost = Enchantment.constantCost(1);
		var definition = Enchantment.definition(both, swords, 1, 1, cost, cost, 1, EquipmentSlotGroup.MAINHAND);
		var enchantment = Holder.direct(new Enchantment(Component.empty(), definition, HolderSet.empty(), DataComponentMap.EMPTY));
		var sword = stack(weapon("red_eyes_tachi"));
		var axe = stack(weapon("sanguine_desire"));
		assertTrue(sword.supportsEnchantment(enchantment));
		assertTrue(sword.isPrimaryItemFor(enchantment));
		assertTrue(axe.supportsEnchantment(enchantment));
		assertFalse(axe.isPrimaryItemFor(enchantment));
		var other = new ItemStack(Holder.direct(weapon("logging"), DataComponentMap.EMPTY));
		assertFalse(other.supportsEnchantment(enchantment));
		assertFalse(other.isPrimaryItemFor(enchantment));
	}
}
