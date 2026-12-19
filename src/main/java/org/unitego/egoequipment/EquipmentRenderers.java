package org.unitego.egoequipment;

import com.geckolib.animatable.client.GeoRenderProvider;
import com.google.common.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.unitego.seedoflight.api.client.CutRenderer;
import org.unitego.seedoflight.api.client.FirstPersonHands;
import org.unitego.seedoflight.api.client.GeoAssets;
import org.unitego.seedoflight.api.client.PlayerPoses;
import org.unitego.seedoflight.api.client.WearableRenderer;
import org.unitego.seedoflight.api.client.pit.PitRendering;
import org.unitego.seedoflight.api.virtual.VirtualSpace;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;
import top.theillusivec4.curios.api.client.ICurioRenderer;

import java.util.List;

@EventBusSubscriber(modid = "ego_equipment", value = Dist.CLIENT)
public final class EquipmentRenderers {
	private static final Identifier SLASH = Identifier.parse("ego_equipment:slash");
	private static final Identifier HEAVY_SLASH = Identifier.parse("ego_equipment:heavy_slash");
	private static final int WALL_BLUE = 0xFF299DFF;
	private static ItemStack held;
	private static ItemStack guardPress;
	private static int slot;
	private static int pressedAt;
	private static FirstPersonHands hands;

	@SubscribeEvent public static void reload(AddClientReloadListenersEvent event) {
		if (!ModList.get().isLoaded("lobecorp")) event.addListener(WeaponClips.ID, WeaponClips.CLIENT);
	}

	@SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
		if (ModList.get().isLoaded("lobecorp")) return;
		event.registerEntityRenderer(LoveAndHateStar.TYPE.get(),
				context -> new ThrownItemRenderer<>(context, LoveAndHateStar.SIZE, true));
	}

	@SubscribeEvent public static void layers(EntityRenderersEvent.AddLayers event) {
		if (!ModList.get().isLoaded("lobecorp")) hands = new FirstPersonHands(event.getContext());
	}

	@SubscribeEvent public static void hand(RenderHandEvent event) {
		var player = Minecraft.getInstance().player;
		if (hands != null && player != null && (player.hasData(Combo.VISUAL) || player.hasData(Combo.AIM))) hands.submit(event, player);
	}

	@SubscribeEvent public static void poses(RegisterRenderStateModifiersEvent event) {
		if (ModList.get().isLoaded("lobecorp")) return;
		event.registerEntityModifier(new TypeToken<AvatarRenderer<?>>() {}, (entity, state) -> {
			if (!(entity instanceof Player player)) return;
			var motion = player.getExistingDataOrNull(Combo.VISUAL);
			var frame = motion == null ? null : motion.frame(player, state.partialTick);
			if (frame == null) {
				var aim = player.getExistingDataOrNull(Combo.AIM);
				if (aim != null) frame = aim.frame(player, state.partialTick);
			}
			if (frame != null) state.setRenderData(PlayerPoses.FRAME, frame);
		});
	}

	@SubscribeEvent public static void effects(RegisterClientPayloadHandlersEvent event) {
		if (ModList.get().isLoaded("lobecorp")) return;
		event.register(Daredevil.Approach.TYPE, (approach, context) -> approach.apply(context.player()));
		event.register(Slash.TYPE, (slash, context) -> CutRenderer.show(Slash.Visual.ARC, slash.placement(),
				slash.heavy() ? ParticleTypes.CRIT : ParticleTypes.END_ROD, slash.heavy() ? HEAVY_SLASH : SLASH));
		boolean pits = PitRendering.enabled();
		event.register(MagicBulletCutPayload.TYPE, (cut, context) -> {
			if (pits && context.player().level() instanceof ClientLevel level) showCut(level, cut);
		});
	}

	static void showCut(ClientLevel level, MagicBulletCutPayload cut) {
		if (level.dimension() != cut.dimension() || cut.expiresAt() <= level.getGameTime()) return;
		if (cut.entityId() == 0) {
			PitRendering.block(level, cut.block(), cut.origin(), cut.axis(), MagicBulletEffect.RADIUS, cut.expiresAt(), WALL_BLUE);
		} else {
			PitRendering.entity(level, cut.entityId(), cut.origin(), cut.axis(), MagicBulletEffect.RADIUS, cut.expiresAt(), WALL_BLUE);
		}
	}

	@SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
		var stack = event.getItemStack();
		if (event.getToolTip().isEmpty()) return;
		if (stack.getItem() instanceof Weapons.EgoWeapon weapon) {
			weapon.requirements(stack).addToTooltip(event.getToolTip()::add, event.getEntity(), false);
		} else if (stack.getItem() instanceof ArmorSuits.Suit || stack.getItem() instanceof ArmorSuits.Piece) {
			VirtueRequirements.NONE.forStack(stack).addToTooltip(event.getToolTip()::add, event.getEntity(), false);
		}
	}

	@SubscribeEvent public static void miss(PlayerInteractEvent.LeftClickEmpty event) {
		if (ModList.get().isLoaded("lobecorp")) return;
		var player = event.getEntity();
		var hand = Shooting.attackHand(player);
		if (hand != null) {
			ShootingInput.press(player, hand);
			return;
		}
		var stack = player.getMainHandItem();
		if (!player.isSpectator() && stack.getItem() instanceof Weapons.Weapon weapon && weapon.nativeMelee) {
			ClientPacketDistributor.sendToServer(new Combo.Miss(player.getInventory().getSelectedSlot()));
		}
	}

	@SubscribeEvent public static void meleeFov(ComputeFovModifierEvent event) {
		if (ModList.get().isLoaded("lobecorp")) return;
		var player = event.getPlayer();
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null || !speed.hasModifier(Combo.MOVEMENT.id())) return;
		float walking = player.getAbilities().getWalkingSpeed();
		if (walking == 0) return;
		var unrestricted = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
		unrestricted.replaceFrom(speed);
		unrestricted.removeModifier(Combo.MOVEMENT.id());
		float actual = (float) speed.getValue() / walking + 1;
		float normal = (float) unrestricted.getValue() / walking + 1;
		float corrected = event.getFovModifier() * normal / actual;
		float delta = Mth.lerp(event.getFovScale(), 1, corrected) - Mth.lerp(event.getFovScale(), 1, event.getFovModifier());
		event.setNewFovModifier(event.getNewFovModifier() + delta);
	}

	@SubscribeEvent public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
		if (event.isCanceled() || ModList.get().isLoaded("lobecorp")) return;
		var game = Minecraft.getInstance();
		if (game.player == null || game.player.isSpectator() || ShootingInput.interact(game, event)) return;
		if (!Combo.handles(game.player.getMainHandItem())) return;
		var stack = game.player.getMainHandItem();
		boolean use = Combo.handlesUse(stack);
		if (use && event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND && game.gameMode != null) {
			// 与原主手操作一致，在方块或实体交互之前发出普通物品使用包。
			event.setCanceled(true);
			event.setSwingHand(false);
			if (stack.getItem() instanceof Weapons.Weapon weapon && weapon.skill == Skills.GUARD) {
				if (guardPress == stack) return;
				guardPress = stack;
			}
			game.gameMode.useItem(game.player, InteractionHand.MAIN_HAND);
			return;
		}
		if (!event.isAttack() || game.hitResult == null) return;
		if (use) event.setSwingHand(false);
		if (game.hitResult.getType() == HitResult.Type.BLOCK && game.gameMode != null) game.gameMode.stopDestroyBlock();
		event.setCanceled(true);
		press(game.player);
	}

	private static void press(Player player) {
		if (held != null) return;
		held = player.getMainHandItem();
		slot = player.getInventory().getSelectedSlot();
		pressedAt = player.tickCount;
		ClientPacketDistributor.sendToServer(new Combo.Edge(slot, true));
	}

	@SubscribeEvent public static void aiming(ClientTickEvent.Pre event) {
		if (!ModList.get().isLoaded("lobecorp")) ShootingInput.aiming(Minecraft.getInstance());
	}

	@SubscribeEvent public static void release(ClientTickEvent.Post event) {
		var game = Minecraft.getInstance();
		if (ModList.get().isLoaded("lobecorp")) return;
		ShootingInput.tick(game);
		if (game.player == null || game.player.getMainHandItem() != guardPress || !game.options.keyUse.isDown()
				|| game.screen != null || game.level == null) guardPress = null;
		if (game.level != null && game.player != null && !game.isPaused()) {
			// Vanilla consumes attack clicks without starting an attack while using an item.
			var player = game.player;
			if (game.screen == null && game.options.keyAttack.isDown() && player.isUsingItem()
					&& player.getUseItem() == player.getMainHandItem()
					&& player.getUseItem().getItem() instanceof Weapons.Weapon weapon && weapon.skill == Skills.GUARD) {
				press(player);
			}
			var level = game.level;
			long now = level.getGameTime();
			for (var view : VirtualSpace.views(game.player)) {
				if (!view.dimension().equals(level.dimension().identifier()) || now >= view.expires()) continue;
				if (ParadiseSpike.TRACE.equals(view.type())) {
					var ground = view.sample(now, 0);
					if (!level.isLoaded(BlockPos.containing(ground))) continue;
					var random = level.getRandom();
					for (int index = 0; index < 4; index++) {
						level.addParticle(ParticleTypes.END_ROD, ground.x + random.nextGaussian() * 0.7,
								ground.y + 0.1 + random.nextGaussian() * 0.05, ground.z + random.nextGaussian() * 0.7,
								random.nextGaussian() * 0.01, random.nextGaussian() * 0.01, random.nextGaussian() * 0.01);
					}
					continue;
				}
				boolean star = Skills.STAR_TRACE.equals(view.type());
				if (!star && !Skills.MAGIC_TRACE.equals(view.type())) continue;
				var point = view.sample(now, 0);
				if (level.isLoaded(BlockPos.containing(point))) {
					level.addParticle(star ? ParticleTypes.HEART : ParticleTypes.END_ROD, point.x, point.y, point.z, 0, 0, 0);
				}
			}
		}
		if (held == null) return;
		if (game.player == null || game.player.getMainHandItem() != held || game.player.getInventory().getSelectedSlot() != slot) {
			held = null;
		} else if (!game.options.keyAttack.isDown() || game.screen != null) {
			held = null;
			ClientPacketDistributor.sendToServer(new Combo.Edge(slot, false));
		} else if (!game.isPaused() && game.player.tickCount % 10 == 0 && Combo.daredevil(held)) {
			ClientPacketDistributor.sendToServer(new Combo.Hold(slot));
		} else if (ParadiseSpike.handles(held) && !game.isPaused() && game.isWindowActive()
				&& game.player.tickCount != pressedAt && !game.player.isSpectator() && game.player.isAlive()) {
			pressedAt = game.player.tickCount;
			ClientPacketDistributor.sendToServer(new Combo.Edge(slot, true));
		}
	}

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
		return GeoAssets.<Weapons.Weapon>held(key.withPrefix("weapon/"));
	}
}
