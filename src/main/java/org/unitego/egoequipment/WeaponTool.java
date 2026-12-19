package org.unitego.egoequipment;

import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

record WeaponTool(Item vanilla, int enchantability) {
	void configure(Item.Properties properties) {
		properties.enchantable(enchantability);
		if (vanilla == Items.IRON_AXE) {
			properties.component(DataComponents.WEAPON, new Weapon(2, Weapon.AXE_DISABLES_BLOCKING_FOR_SECONDS));
			return;
		}
		properties.component(DataComponents.WEAPON, new Weapon(1));
		properties.delayedComponent(DataComponents.TOOL, context -> new Tool(List.of(
				Tool.Rule.minesAndDrops(HolderSet.direct(Blocks.COBWEB.builtInRegistryHolder()), 15),
				Tool.Rule.overrideSpeed(context.getOrThrow(BlockTags.SWORD_INSTANTLY_MINES), Float.MAX_VALUE),
				Tool.Rule.overrideSpeed(context.getOrThrow(BlockTags.SWORD_EFFICIENT), 1.5F)), 1, 2, false));
	}

	boolean canPerformAction(ItemInstance stack, ItemAbility ability) {
		// 26.1 的铁剑通过传入栈的 swords 标签判断横扫，独立装备由工具绑定声明该能力。
		return vanilla == Items.IRON_SWORD && ability == ItemAbilities.SWORD_SWEEP || vanilla.canPerformAction(stack, ability);
	}
}
