package org.unitego.egoequipment;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.unitego.seedoflight.api.combat.ResourceBreaks;

final class ShootingInput {
	private static ShootingInput held;
	private static boolean waitForRelease;
	private final Player player;
	private final Level level;
	private final InteractionHand hand;
	private final HumanoidArm arm;
	private final int slot;
	private final ItemStack stack;
	private final ItemStack other;
	private boolean sentThisTick = true;

	private ShootingInput(Player player, InteractionHand hand) {
		this.player = player;
		level = player.level();
		this.hand = hand;
		arm = player.getMainArm();
		slot = player.getInventory().getSelectedSlot();
		stack = player.getItemInHand(hand);
		other = hand == InteractionHand.MAIN_HAND && ((Weapons.Weapon) stack.getItem()).skill.dual()
				? player.getOffhandItem() : null;
	}

	static boolean interact(Minecraft game, InputEvent.InteractionKeyMappingTriggered event) {
		var player = game.player;
		if (event.isUseItem()) {
			var hand = Shooting.aimHand(player);
			if (hand == null || game.gameMode == null) return false;
			event.setCanceled(true);
			event.setSwingHand(false);
			if (event.getHand() == InteractionHand.MAIN_HAND && available(game) && !player.isUsingItem()) {
				game.gameMode.useItem(player, hand);
			}
			return true;
		}
		if (!event.isAttack()) return false;
		var hand = Shooting.attackHand(player);
		if (hand == null) return false;
		event.setCanceled(true);
		event.setSwingHand(false);
		if (game.gameMode != null && game.hitResult != null && game.hitResult.getType() == HitResult.Type.BLOCK) {
			game.gameMode.stopDestroyBlock();
		}
		press(player, hand);
		return true;
	}

	private static boolean available(Minecraft game) {
		return game.level != null && game.player != null && game.screen == null && !game.isPaused() && game.isWindowActive()
				&& game.player.isAlive() && !game.player.isSpectator() && !ResourceBreaks.preventsCombat(game.player);
	}

	static void press(Player player, InteractionHand hand) {
		var game = Minecraft.getInstance();
		if (held != null || waitForRelease || game.player != player || !available(game)) return;
		var stack = player.getItemInHand(hand);
		var weapon = (Weapons.Weapon) stack.getItem();
		if (weapon.skill.input() == Skills.Input.AIM && (!player.isUsingItem() || player.getUseItem() != stack)) return;
		held = new ShootingInput(player, hand);
		ClientPacketDistributor.sendToServer(Shooting.Trigger.from(player, hand, false));
	}

	static void aiming(Minecraft game) {
		if (held != null) held.sentThisTick = false;
		var player = game.player;
		if (player == null || !player.isUsingItem() || !(player.getUseItem().getItem() instanceof Weapons.Weapon weapon)
				|| weapon.skill == null || weapon.skill.input() != Skills.Input.AIM) return;
		if (!available(game) || Shooting.aimHand(player) != player.getUsedItemHand()) {
			if (game.gameMode != null) game.gameMode.releaseUsingItem(player);
			return;
		}
		// 使用物品期间原版会丢弃攻击点击，须在 handleKeybinds 前取出短按。
		if (game.options.keyUse.isDown()) {
			while (game.options.keyAttack.consumeClick()) press(player, player.getUsedItemHand());
		}
	}

	static void tick(Minecraft game) {
		if (game.player == null || !game.options.keyAttack.isDown()) {
			held = null;
			waitForRelease = false;
			return;
		}
		if (held == null) return;
		if (!available(game) || !held.bound(game.player)) {
			held = null;
			waitForRelease = true;
			return;
		}
		if (held.sentThisTick) return;
		held.sentThisTick = true;
		ClientPacketDistributor.sendToServer(Shooting.Trigger.from(game.player, held.hand, true));
	}

	private boolean bound(Player current) {
		return player == current && level == current.level() && arm == current.getMainArm()
				&& slot == current.getInventory().getSelectedSlot() && current.getItemInHand(hand) == stack
				&& (other == null || current.getOffhandItem() == other) && Shooting.attackHand(current) == hand
				&& (((Weapons.Weapon) stack.getItem()).skill.input() != Skills.Input.AIM
				|| current.isUsingItem() && current.getUseItem() == stack);
	}
}
