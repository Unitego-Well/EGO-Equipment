package org.unitego.egoequipment;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.unitego.seedoflight.api.combat.EquipmentComponents;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/// 与旧 ItemSkills 的存档格式对接。动作由武器提供，安装编号和修订只影响本次操作的来源。
enum ComboSkills {
	MIMICRY(Identifier.parse("lobecorp:equipment/mimicry_weapon/attack"),
			Identifier.parse("lobecorp:equipment/mimicry_weapon/guard"), 60),
	STAFF(Identifier.parse("lobecorp:equipment/in_the_name_of_love_and_hate_weapon/attack"),
			Identifier.parse("lobecorp:equipment/in_the_name_of_love_and_hate_weapon/special"), 200),
	BLADE(Daredevil.PRIMARY, Daredevil.SECONDARY, Daredevil.COOLDOWN);

	enum Input {
		ATTACK("lobecorp:primary"), USE("lobecorp:secondary");

		final Identifier slot;

		Input(String slot) { this.slot = Identifier.parse(slot); }
	}

	record Binding(Identifier entry, Identifier logic, Identifier group, int ticks, int buffer) {}
	record Active(Identifier entry, String window, long elapsed) {
		boolean permits(CompoundTag trigger) {
			return elapsed >= trigger.getIntOr("first_tick", 0) && elapsed <= trigger.getIntOr("last_tick", Integer.MAX_VALUE)
					&& window.equals(trigger.getStringOr("window", window));
		}
	}

	final Identifier primary;
	final Identifier secondary;
	final int cooldown;
	final CustomData defaults;

	ComboSkills(Identifier primary, Identifier secondary, int cooldown) {
		this.primary = primary;
		this.secondary = secondary;
		this.cooldown = cooldown;
		var innate = new ListTag();
		innate.add(preset(Input.ATTACK.slot, primary));
		innate.add(preset(Input.USE.slot, secondary));
		var skills = new CompoundTag();
		skills.put("innate", innate);
		skills.put("regular", new ListTag());
		defaults = CustomData.of(skills);
	}

	static ComboSkills of(Skills.Action skill) {
		if (skill == Skills.GUARD) return MIMICRY;
		if (skill == Skills.LOVE) return STAFF;
		return skill == Skills.DAREDEVIL ? BLADE : null;
	}

	private static CompoundTag preset(Identifier slot, Identifier logic) {
		var entry = new CompoundTag();
		entry.putString("id", slot.toString());
		entry.putString("logic", logic.toString());
		entry.store("installation", UUIDUtil.CODEC, UUID.nameUUIDFromBytes(slot.toString().getBytes(StandardCharsets.UTF_8)));
		entry.putInt("revision", 0);
		entry.put("effects", new ListTag());
		entry.put("triggers", new ListTag());
		entry.putBoolean("inherit_effects", true);
		return entry;
	}

	static Identifier cooldownKey(ItemStack stack, Identifier logic) {
		var scope = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return Identifier.fromNamespaceAndPath(scope.getNamespace(),
				"item/" + scope.getPath() + "/skill/" + logic.getNamespace() + "/" + logic.getPath());
	}

	Binding resolve(ItemStack stack, Player player, Input input, Active active) {
		var type = EquipmentComponents.SKILLS.get();
		var data = stack.get(type);
		if (data == null && stack.hasNonDefault(type)) return null;
		int buffer = input == Input.ATTACK ? Combo.BUFFER_TICKS : 0;
		if (data == null || data == defaults) {
			var logic = input == Input.ATTACK ? primary : secondary;
			return new Binding(input.slot, logic, cooldownKey(stack, logic), input == Input.ATTACK ? 0 : cooldown, buffer);
		}
		var skills = data.copyTag();
		var ids = new HashSet<Identifier>();
		CompoundTag fallback = null;
		CompoundTag selected = null;
		for (var collection : List.of("innate", "regular")) {
			var entries = skills.getListOrEmpty(collection);
			for (int index = 0; index < entries.size(); index++) {
				var entry = entries.getCompoundOrEmpty(index);
				var id = Identifier.tryParse(entry.getStringOr("id", ""));
				if (id == null || id.getPath().isEmpty() || !ids.add(id)) return null;
				if (input.slot.equals(id)) fallback = entry;
				var triggers = entry.getListOrEmpty("triggers");
				for (int rule = 0; rule < triggers.size(); rule++) {
					var trigger = triggers.getCompoundOrEmpty(rule);
					if (!input.name().equals(trigger.getStringOr("operation", ""))) continue;
					var timing = trigger.getCompoundOrEmpty("timing");
					buffer = timing.getIntOr("buffer", buffer);
					if (!timing.getBooleanOr("immediate", true) || buffer < 0) return null;
					if (!"PRESS".equals(trigger.getStringOr("gesture", "")) || !matches(trigger, player, active)) continue;
					if (selected != null || trigger.contains("control") || active != null && !active.permits(trigger)) return null;
					selected = entry;
				}
			}
		}
		var entry = selected != null ? selected : fallback;
		return entry == null ? null : binding(stack, entry, buffer);
	}

	private Binding binding(ItemStack stack, CompoundTag entry, int buffer) {
		var logic = Identifier.tryParse(entry.getStringOr("logic", ""));
		if (!primary.equals(logic) && !secondary.equals(logic)) return null;
		var group = entry.contains("cooldown_group") ? Identifier.tryParse(entry.getStringOr("cooldown_group", ""))
				: cooldownKey(stack, logic);
		int ticks = entry.contains("parameters") ? entry.getCompoundOrEmpty("parameters").getIntOr("cooldown", -1)
				: secondary.equals(logic) ? cooldown : 0;
		if (group == null || group.getPath().isEmpty() || ticks < 0) return null;
		return new Binding(Identifier.parse(entry.getStringOr("id", "")), logic, group, ticks, buffer);
	}

	private static boolean matches(CompoundTag trigger, Player player, Active active) {
		if (trigger.getBooleanOr("airborne", !player.onGround()) == player.onGround()
				|| trigger.getBooleanOr("sneaking", player.isShiftKeyDown()) != player.isShiftKeyDown()
				|| player.getXRot() < trigger.getFloatOr("minimum_pitch", -90)
				|| player.getXRot() > trigger.getFloatOr("maximum_pitch", 90)) return false;
		boolean contextual = trigger.contains("from") || trigger.contains("window");
		if (active == null) return !contextual && !trigger.contains("control");
		return contextual && active.entry.toString().equals(trigger.getStringOr("from", active.entry.toString()));
	}
}
