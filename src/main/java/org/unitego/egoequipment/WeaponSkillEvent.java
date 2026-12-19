package org.unitego.egoequipment;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/// 服务端一次武器施放的事件共用同一个 Use。段号从零开始，特殊攻击为独立技能。
public final class WeaponSkillEvent extends Event {
	public record Use(ServerPlayer player, ItemStack source, Identifier skill, int stage) {}
	public enum Phase { STARTED, ACTIVATED, RECOVERY_STARTED, COMPLETED, CANCELLED }

	/// 通过初步检查后、替换后摇和扣除冷却前发布。
	public static final class Cast extends Event implements ICancellableEvent {
		private final Use use;

		Cast(Use use) { this.use = use; }
		public Use use() { return use; }
	}

	private final Use use;
	private final Phase phase;

	WeaponSkillEvent(Use use, Phase phase) {
		this.use = use;
		this.phase = phase;
	}

	public Use use() { return use; }
	public Phase phase() { return phase; }
}
