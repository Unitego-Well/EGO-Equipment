package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import com.geckolib.animatable.client.GeoRenderProvider;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.unitego.seedoflight.api.combat.ResourceBreaks;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.combat.EquipmentComponents;

import java.util.function.Consumer;

import static org.unitego.seedoflight.api.containment.WorkRisk.Channel.*;

final class Weapons {
	private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("lobecorp");

	static void init(IEventBus bus) {
		Skills.init(bus);
		EquipmentEffects.init(bus);
		weapon("soda", 0.667, 0.667, 3, Skills.flight(7, PHYSICS));
		weapon("penitence", 6, 1.6, 3, AttackPattern.WHITE);
		weapon("detonating_baton", 1, 1.6, 2);
		weapon("wingbeat", 6, 1.6, 3);
		weapon("comprehension_teth", 6, 1.6, 3, AttackPattern.BLACK);
		weapon("comprehension_he", 6, 1.6, 3, AttackPattern.BLACK);
		weapon("fourth_match_flame", 25, 5, 3, Skills.flight(12, PHYSICS));
		weapon("solitude", 2.5, 0.667, 3, Skills.flight(7, SPIRIT));
		weapon("beak", 2.5, 0.667, 3, Skills.flight(7, PHYSICS));
		weapon("today_is_expression", 2.5, 0.667, 3, Skills.flight(7, EROSION));
		weapon("tough", 3, 0.667, 3, Skills.flight(7, SPIRIT));
		weapon("engulfing_dream", 1.5, 1, 3, Skills.flight(8, SPIRIT), AttackPattern.BURST);
		weapon("cherry_blossoms", 1.5, 1, 3, Skills.flight(5, SPIRIT), AttackPattern.BURST);
		weapon("red_eyes", 8, 1.6, 3);
		weapon("red_eyes_tachi", 8, 1.6, 3, AttackPattern.HUNTING);
		weapon("horn", 7, 1.2, 4);
		weapon("wrist_cutter", 2.5, 2.4, 2, AttackPattern.WHITE);
		weapon("regret", 15, 1.15, 5);
		weapon("fragments_from_somewhere", 7, 1.2, 4, AttackPattern.BLACK);
		weapon("lantern", 15, 1.15, 5, AttackPattern.BLACK);
		weapon("so_cute", 5, 4, 2);
		weapon("standard_training_ego", 6, 1.6, 3, AttackPattern.WHITE);
		weapon("screaming_wedge", 12, 2, 3, AttackPattern.WHITE);
		weapon("harmony", 40, 5, 3, Skills.flight(12, SPIRIT));
		weapon("laetitia", 5.5, 1, 3, Skills.flight(12, EROSION));
		weapon("syrinx", 3, 0.5, 3, Skills.flight(10, SPIRIT));
		weapon("grinder_mk4", 1.5, 1.67, 4, AttackPattern.GRINDER);
		weapon("our_galaxy", 11, 2, 8, AttackPattern.BLACK);
		weapon("life_for_a_daredevil", 8, 1.33, 4, Skills.DAREDEVIL, AttackPattern.PALE);
		weapon("gaze", 3, 2.9, 4, AttackPattern.GAZE);
		weapon("pleasure", 2.5, 1.67, 5, AttackPattern.PLEASURE);
		weapon("bear_paws", 7, 4, 2);
		weapon("sanguine_desire", 6, 1, 2);
		weapon("logging", 17, 1.15, 5);
		weapon("frost_splinter", 7, 1.2, 4, AttackPattern.FROST);
		weapon("christmas", 12, 1.6, 3, AttackPattern.WHITE);
		weapon("harvest", 8, 1.2, 4, AttackPattern.BLACK);
		weapon("hornet", 7.5, 1, 3, Skills.flight(12, PHYSICS));
		weapon("faint_aroma", 15, 2, 3, AttackPattern.WHITE);
		weapon("exuviae", 42.5, 5, 3, Skills.flight(12, PHYSICS));
		weapon("hypocrisy", 15, 2, 3);
		weapon("in_the_name_of_love_and_hate", 6.5, 0.83, 3, Skills.LOVE, AttackPattern.LOVE);
		weapon("crimson_scar", 12, 1.53, 3, AttackPattern.CRIMSON);
		weapon("cobalt_scar", 15, 1.83, 3, AttackPattern.COBALT);
		weapon("solemn_lament_black", 2, 0.5, 3, Skills.BLACK);
		weapon("solemn_lament_white", 2, 0.5, 3, Skills.WHITE);
		weapon("magic_bullet", 21, 2.33, 3, Skills.MAGIC);
		weapon("black_swan", 6, 1.63, 3, AttackPattern.DOUBLE);
		weapon("ecstasy", 3, 0.83, 10, AttackPattern.WHITE);
		weapon("the_sword_sharpened_with_tears", 10.5, 1.33, 4, AttackPattern.TEARS);
		weapon("feather_of_honor", 4.5, 0.5, 3, Skills.flight(15, SPIRIT));
		weapon("discord", 9, 1.33, 5, AttackPattern.DISCORD);
		weapon("moonlight", 9, 1.17, 3, AttackPattern.MOONLIGHT);
		weapon("amita", 3.5, 2.33, 3, AttackPattern.TRIPLE);
		weapon("lamp", 24, 1.15, 5, AttackPattern.BLACK);
		weapon("green_stem", 12, 1.2, 4, AttackPattern.BLACK);
		weapon("spore", 12, 1.2, 4, AttackPattern.WHITE);
		weapon("heaven", 10, 1.2, 4);
		weapon("diffraction", 16, 1.6, 3, AttackPattern.WHITE);
		weapon("mimicry", 12, 1.7, 4, Skills.GUARD, AttackPattern.MIMICRY);
		weapon("justitia", 3, 2, 4, AttackPattern.JUSTITIA);
		weapon("paradise_lost", 24, 2, 3, Skills.SPIKE, AttackPattern.PARADISE);
		weapon("twilight", 14, 2, 6, AttackPattern.TWILIGHT);
		weapon("gold_rush", 5.5, 1.5, 2, AttackPattern.GOLD);
		weapon("smile", 13, 1.5, 5, AttackPattern.SMILE);
		weapon("censored", 9, 1.5, 3, AttackPattern.CENSORED);
		weapon("sound_of_a_star", 9, 1.67, 3, Skills.STAR, AttackPattern.STAR);
		weapon("pink", 22, 2, 3, Skills.flight(35, PHYSICS));
		weapon("adoration", 33, 3.47, 3, Skills.flight(15, PHYSICS), AttackPattern.ADORATION);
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
		if (event.getEntity() instanceof ServerPlayer defender && defender.getUseItem().getItem() instanceof Weapon guard
				&& guard.skill == Skills.GUARD && defender.getTicksUsingItem() < 20 && !source.is(DamageTypeTags.BYPASSES_SHIELD)
				&& source.getSourcePosition() != null && defender.getLookAngle().dot(source.getSourcePosition().subtract(defender.position())) > 0) {
			if (event.getAmount() > 0 && Combo.parry(defender)) event.setCanceled(true);
			else event.setAmount(event.getAmount() * 0.5F);
		}
		if (event.isCanceled() || !source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof ServerPlayer owner)) return;
		var stack = owner.getMainHandItem();
		if (stack.getItem() instanceof Weapon weapon && !Combo.handles(stack)) {
			var base = EquipmentDamageEvent.apply(owner, stack, event.getAmount());
			var plan = weapon.pattern.roll(owner, base);
			CombatShields.setResolved(event, plan.resolve(event.getEntity()));
			EquipmentEffects.contact(owner, event.getEntity(), stack, weapon.pattern, plan);
		}
	}

	private static void weapon(String name, double damage, double speed, double reach) {
		weapon(name, damage, speed, reach, null, AttackPattern.NORMAL);
	}

	private static void weapon(String name, double damage, double speed, double reach, AttackPattern pattern) {
		weapon(name, damage, speed, reach, null, pattern);
	}

	private static void weapon(String name, double damage, double speed, double reach, Skills.Action skill) {
		var pattern = switch (skill.channel()) {
			case PHYSICS -> AttackPattern.NORMAL;
			case EROSION -> AttackPattern.BLACK;
			case SPIRIT -> AttackPattern.WHITE;
			case THE_SOUL -> AttackPattern.PALE;
		};
		weapon(name, damage, speed, reach, skill, pattern);
	}

	private static void weapon(String name, double damage, double speed, double reach, Skills.Action skill, AttackPattern pattern) {
		ITEMS.registerItem(name + "_weapon", properties -> new Weapon(properties, damage, speed, reach, skill, pattern));
	}

	static final class Weapon extends Item implements GeoItem {
		private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
		@Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
		@Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
		@Override public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) { consumer.accept(EquipmentRenderers.held(this)); }

		final Skills.Action skill;
		final AttackPattern pattern;
		final float damage;
		final double speed;
		final double reach;
		private final int cooldown;

		Weapon(Properties properties, double damage, double speed, double reach, Skills.Action skill, AttackPattern pattern) {
			super(properties.stacksTo(1).fireResistant().attributes(modifiers(damage, speed, reach)));
			this.skill = skill;
			this.pattern = pattern;
			this.damage = (float) damage;
			this.speed = speed;
			this.reach = reach;
			cooldown = Math.max(1, (int) Math.round(20 / speed));
		}

		@Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (skill == null || hand != InteractionHand.MAIN_HAND && !skill.dual()) return InteractionResult.PASS;
			var stack = player.getItemInHand(hand);
			if (player.isSpectator() || ResourceBreaks.preventsCombat(player) || player.getCooldowns().isOnCooldown(stack)) return InteractionResult.FAIL;
			if (skill == Skills.LOVE) {
				if (player instanceof ServerPlayer actor && !Combo.special(actor)) return InteractionResult.FAIL;
			} else if (skill.windup() > 0) {
				player.startUsingItem(hand);
				if (skill == Skills.GUARD && player instanceof ServerPlayer actor) Combo.guard(actor);
			}
			else if (player instanceof ServerPlayer actor) cast(actor, stack);
			return InteractionResult.SUCCESS;
		}

		@Override public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return skill == null ? ItemUseAnimation.NONE : skill == Skills.GUARD ? ItemUseAnimation.BLOCK : ItemUseAnimation.BOW;
		}
		@Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return skill == Skills.GUARD ? 20 : 72000; }
		@Override public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
			if (skill == null || skill == Skills.GUARD || !(entity instanceof ServerPlayer actor) || !actor.isAlive()
					|| actor.isSpectator() || ResourceBreaks.preventsCombat(actor) || actor.getCooldowns().isOnCooldown(stack) || actor.getItemInHand(actor.getUsedItemHand()) != stack
					|| getUseDuration(stack, entity) - remaining < skill.windup()) return false;
			cast(actor, stack);
			return true;
		}

		private void cast(ServerPlayer actor, ItemStack stack) {
			actor.getCooldowns().addCooldown(stack, cooldown);
			float base = damage + stack.getOrDefault(EquipmentComponents.REINFORCEMENT.get(), 0);
			Skills.cast(actor, stack, skill, EquipmentDamageEvent.apply(actor, stack, base));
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
