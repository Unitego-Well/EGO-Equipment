package org.unitego.egoequipment;

import com.geckolib.animatable.GeoItem;
import com.geckolib.animatable.client.GeoRenderProvider;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.unitego.seedoflight.api.combat.ResourceBreaks;
import org.unitego.seedoflight.api.combat.CombatRelations;
import org.unitego.seedoflight.api.combat.CombatShields;
import org.unitego.seedoflight.api.combat.EquipmentDamageEvent;
import org.unitego.seedoflight.api.combat.EquipmentComponents;
import org.unitego.seedoflight.api.virtue.VirtueRequirements;
import org.unitego.seedoflight.api.virtue.VirtueRequirements.Scale;
import org.unitego.seedoflight.api.virtue.VirtueRequirements.Target;

import java.util.function.Consumer;
import java.util.function.Function;

import static org.unitego.seedoflight.api.containment.WorkRisk.Channel.*;

final class Weapons {
	private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("lobecorp");
	private static final Identifier REINFORCEMENT_MODIFIER = Identifier.parse("lobecorp:equipment.ego_reinforcement");

	static void init(IEventBus bus) {
		Skills.init(bus);
		EquipmentEffects.init(bus);
		weapon("soda", "zayin", 0.667, 0.667, 3, Skills.flight(7, PHYSICS),
				VirtueRequirements.NONE);
		weapon("penitence", "zayin", 6, 1.6, 3, AttackPattern.WHITE,
				VirtueRequirements.NONE);
		weapon("detonating_baton", "zayin", 1, 1.6, 2,
				VirtueRequirements.NONE);
		weapon("wingbeat", "zayin", 6, 1.6, 3,
				VirtueRequirements.NONE);
		weapon("comprehension_teth", "teth", 6, 1.6, 3, AttackPattern.BLACK,
				new WeaponTool(Items.IRON_SWORD, 2), VirtueRequirements.NONE);
		weapon("comprehension_he", "he", 6, 1.6, 3, AttackPattern.BLACK,
				new WeaponTool(Items.IRON_SWORD, 4), VirtueRequirements.NONE);
		weapon("fourth_match_flame", "teth", 25, 5, 3, Skills.flight(12, PHYSICS),
				VirtueRequirements.NONE);
		weapon("solitude", "teth", 2.5, 0.667, 3, Skills.flight(7, SPIRIT),
				VirtueRequirements.NONE);
		weapon("beak", "teth", 2.5, 0.667, 3, Skills.flight(7, PHYSICS),
				VirtueRequirements.NONE);
		weapon("today_is_expression", "teth", 2.5, 0.667, 3, Skills.flight(7, EROSION),
				VirtueRequirements.NONE);
		weapon("tough", "teth", 3, 0.667, 3, Skills.flight(7, SPIRIT),
				VirtueRequirements.NONE);
		weapon("engulfing_dream", "teth", 1.5, 1, 3, Skills.flight(8, SPIRIT), AttackPattern.BURST,
				VirtueRequirements.NONE);
		weapon("cherry_blossoms", "teth", 1.5, 1, 3, Skills.flight(5, SPIRIT), AttackPattern.BURST,
				VirtueRequirements.NONE);
		weapon("red_eyes", "teth", 8, 1.6, 3,
				VirtueRequirements.NONE);
		weapon("red_eyes_tachi", "teth", 8, 1.6, 3, AttackPattern.HUNTING,
				new WeaponTool(Items.IRON_SWORD, 2), VirtueRequirements.NONE);
		weapon("horn", "teth", 7, 1.2, 4,
				VirtueRequirements.NONE);
		weapon("wrist_cutter", "teth", 2.5, 2.4, 2, AttackPattern.WHITE,
				VirtueRequirements.NONE);
		weapon("regret", "teth", 15, 1.15, 5,
				VirtueRequirements.NONE);
		weapon("fragments_from_somewhere", "teth", 7, 1.2, 4, AttackPattern.BLACK,
				VirtueRequirements.NONE);
		weapon("lantern", "teth", 15, 1.15, 5, AttackPattern.BLACK,
				VirtueRequirements.NONE);
		weapon("so_cute", "teth", 5, 4, 2,
				VirtueRequirements.NONE);
		weapon("standard_training_ego", "teth", 6, 1.6, 3, AttackPattern.WHITE,
				VirtueRequirements.NONE);
		crossbow("screaming_wedge", "he", 12, 2, 3, AttackPattern.WHITE,
				VirtueRequirements.fromLegacy(0, 2, 0, 0, 0));
		weapon("harmony", "he", 40, 5, 3, Skills.flight(12, SPIRIT),
				VirtueRequirements.fromLegacy(2, 0, 0, 0, 2));
		weapon("laetitia", "he", 5.5, 1, 3, Skills.flight(12, EROSION),
				VirtueRequirements.fromLegacy(0, 0, 2, 0, 0));
		weapon("syrinx", "he", 3, 0.5, 3, Skills.flight(10, SPIRIT),
				VirtueRequirements.fromLegacy(0, 0, 3, 0, 0));
		weapon("grinder_mk4", "he", 1.5, 1.67, 4, AttackPattern.GRINDER,
				VirtueRequirements.fromLegacy(2, 0, 0, 0, 0));
		weapon("our_galaxy", "he", 11, 2, 8, AttackPattern.BLACK,
				VirtueRequirements.fromLegacy(0, 2, 0, 0, 2));
		weapon("life_for_a_daredevil", "he", 8, 1.33, 4, Skills.DAREDEVIL, AttackPattern.PALE,
				VirtueRequirements.fromLegacy(0, 0, 0, 2, 0));
		weapon("gaze", "he", 3, 2.9, 4, AttackPattern.GAZE,
				VirtueRequirements.fromLegacy(0, 2, 2, 0, 0));
		weapon("pleasure", "he", 2.5, 1.67, 5, AttackPattern.PLEASURE,
				VirtueRequirements.fromLegacy(0, 0, 3, 0, 0));
		weapon("bear_paws", "he", 7, 4, 2,
				VirtueRequirements.fromLegacy(2, 0, 0, 0, 0));
		weapon("sanguine_desire", "he", 6, 1, 2, AttackPattern.NORMAL,
				new WeaponTool(Items.IRON_AXE, 4), VirtueRequirements.NONE);
		weapon("logging", "he", 17, 1.15, 5,
				VirtueRequirements.fromLegacy(0, 0, 2, 0, 0));
		weapon("frost_splinter", "he", 7, 1.2, 4, AttackPattern.FROST,
				VirtueRequirements.NONE);
		weapon("christmas", "he", 12, 1.6, 3, AttackPattern.WHITE,
				VirtueRequirements.NONE);
		weapon("harvest", "he", 8, 1.2, 4, AttackPattern.BLACK,
				VirtueRequirements.NONE);
		weapon("hornet", "waw", 7.5, 1, 3, Skills.flight(12, PHYSICS),
				VirtueRequirements.fromLegacy(3, 0, 0, 0, 0));
		crossbow("faint_aroma", "waw", 15, 2, 3, AttackPattern.WHITE,
				VirtueRequirements.fromLegacy(0, 3, 0, 0, 0));
		weapon("exuviae", "waw", 42.5, 5, 3, Skills.flight(12, PHYSICS),
				VirtueRequirements.fromLegacy(0, 0, 0, 0, 4));
		crossbow("hypocrisy", "waw", 15, 2, 3, AttackPattern.NORMAL,
				VirtueRequirements.fromLegacy(0, 3, 0, 0, 0));
		weapon("in_the_name_of_love_and_hate", "waw", 6.5, 0.83, 3, Skills.LOVE, AttackPattern.LOVE,
				VirtueRequirements.fromLegacy(3, 0, 0, 3, 4));
		weapon("crimson_scar", "waw", 12, 1.53, 3, AttackPattern.CRIMSON,
				VirtueRequirements.fromLegacy(3, 0, 0, 3, 3));
		weapon("cobalt_scar", "waw", 15, 1.83, 3, AttackPattern.COBALT,
				VirtueRequirements.fromLegacy(3, 0, 3, 0, 2));
		weapon("solemn_lament_black", "waw", 2, 0.5, 3, Skills.BLACK,
				VirtueRequirements.fromLegacy(0, 0, 0, 3, 0));
		weapon("solemn_lament_white", "waw", 2, 0.5, 3, Skills.WHITE,
				VirtueRequirements.fromLegacy(0, 0, 0, 3, 0));
		weapon("magic_bullet", "waw", 21, 2.33, 3, Skills.MAGIC,
				VirtueRequirements.fromLegacy(0, 0, 3, 0, 0));
		weapon("black_swan", "waw", 6, 1.63, 3, AttackPattern.DOUBLE,
				VirtueRequirements.fromLegacy(0, 3, 0, 0, 0));
		weapon("ecstasy", "waw", 3, 0.83, 10, AttackPattern.WHITE,
				VirtueRequirements.fromLegacy(2, 0, 0, 0, 2));
		weapon("the_sword_sharpened_with_tears", "waw", 10.5, 1.33, 4, AttackPattern.TEARS,
				VirtueRequirements.fromLegacy(0, 0, 0, 0, 4));
		weapon("feather_of_honor", "waw", 4.5, 0.5, 3, Skills.flight(15, SPIRIT),
				VirtueRequirements.fromLegacy(3, 0, 0, 0, 0));
		weapon("discord", "waw", 9, 1.33, 5, AttackPattern.DISCORD,
				VirtueRequirements.fromLegacy(0, 0, 3, 0, 3));
		weapon("moonlight", "waw", 9, 1.17, 3, AttackPattern.MOONLIGHT,
				VirtueRequirements.fromLegacy(3, 0, 0, 0, 4));
		weapon("amita", "waw", 3.5, 2.33, 3, AttackPattern.TRIPLE,
				VirtueRequirements.fromLegacy(0, 0, 3, 0, 3));
		weapon("lamp", "waw", 24, 1.15, 5, AttackPattern.BLACK,
				VirtueRequirements.fromLegacy(3, 3, 0, 0, 0));
		weapon("green_stem", "waw", 12, 1.2, 4, AttackPattern.BLACK,
				VirtueRequirements.fromLegacy(0, 0, 3, 0, 0));
		weapon("spore", "waw", 12, 1.2, 4, AttackPattern.WHITE,
				VirtueRequirements.fromLegacy(0, 0, 2, 0, 2));
		weapon("heaven", "waw", 10, 1.2, 4,
				VirtueRequirements.fromLegacy(0, 0, 0, 0, 3));
		weapon("diffraction", "waw", 16, 1.6, 3, AttackPattern.WHITE,
				VirtueRequirements.fromLegacy(0, 3, 0, 0, 0));
		weapon("mimicry", "aleph", 12, 1.7, 4, Skills.GUARD, AttackPattern.MIMICRY,
				VirtueRequirements.fromLegacy(5, 0, 0, 0, 5));
		weapon("justitia", "aleph", 3, 2, 4, AttackPattern.JUSTITIA,
				VirtueRequirements.fromLegacy(0, 0, 0, 5, 5));
		weapon("paradise_lost", "aleph", 24, 2, 3, Skills.SPIKE, AttackPattern.PARADISE,
				VirtueRequirements.fromLegacy(5, 5, 5, 5, 0));
		weapon("twilight", "aleph", 14, 2, 6, AttackPattern.TWILIGHT,
				twilight());
		weapon("gold_rush", "aleph", 5.5, 1.5, 2, AttackPattern.GOLD,
				VirtueRequirements.fromLegacy(5, 0, 0, 0, 5));
		weapon("smile", "aleph", 13, 1.5, 5, AttackPattern.SMILE,
				VirtueRequirements.fromLegacy(0, 0, 5, 0, 5));
		weapon("censored", "aleph", 9, 1.5, 3, AttackPattern.CENSORED,
				VirtueRequirements.fromLegacy(5, 0, 0, 0, 5));
		weapon("sound_of_a_star", "aleph", 9, 1.67, 3, Skills.STAR, AttackPattern.STAR,
				VirtueRequirements.fromLegacy(0, 5, 5, 0, 5));
		weapon("pink", "aleph", 22, 2, 3, Skills.flight(35, PHYSICS),
				VirtueRequirements.fromLegacy(0, 5, 0, 0, 5));
		weapon("adoration", "aleph", 33, 3.47, 3, Skills.flight(15, PHYSICS), AttackPattern.ADORATION,
				VirtueRequirements.fromLegacy(0, 0, 5, 0, 5));
		ITEMS.register(bus);
		bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
			if (event.getTabKey() == CreativeModeTabs.COMBAT) {
				for (var item : ITEMS.getEntries()) event.accept(item.get());
			}
		});
		// 在光之种 HIGH 入伤倍率之前生成原始各段，后续命中按当刻属性结算。
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Weapons::applyModifiers);
	}

	private static void applyModifiers(LivingIncomingDamageEvent event) {
		var source = event.getSource();
		if (source.getEntity() instanceof LivingEntity actor && actor != event.getEntity() && ResourceBreaks.preventsCombat(actor)) return;
		if (event.getEntity() instanceof ServerPlayer defender) Combo.block(defender, event);
		if (event.isCanceled() || CombatShields.resolved(event)) return;
		if (source.getDirectEntity() instanceof FireworkRocketEntity rocket && source.is(DamageTypes.FIREWORKS)) {
			EgoCrossbowItem.applyFireworkDamage(rocket, event);
			return;
		}
		if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof ServerPlayer owner)) return;
		var stack = owner.getMainHandItem();
		if (!(stack.getItem() instanceof EgoWeapon weapon)) return;
		if (!weapon.allowed(owner, stack)) {
			event.setCanceled(true);
			return;
		}
		if (Combo.handles(stack)) {
			// 杖击始终为物理伤害，拟态的倍率与装备加成已经在出招时计入。
			if (weapon.pattern() == AttackPattern.MIMICRY && stack.hasNonDefault(EquipmentComponents.CHANNELS.get())) {
				var plan = weapon.pattern().roll(owner, stack, event.getAmount());
				CombatShields.setResolved(event, plan.resolve(event.getEntity(), owner));
			}
			return;
		}
		var pattern = weapon.pattern();
		var relations = CombatRelations.get(owner.level().getServer());
		if (!Combo.validTarget(owner, event.getEntity(), relations, pattern.indiscriminate(owner.getHealth() / owner.getMaxHealth()))) {
			event.setCanceled(true);
			return;
		}
		var base = EquipmentDamageEvent.apply(owner, stack, event.getAmount());
		var plan = pattern.roll(owner, stack, base);
		EquipmentEffects.firstHit(event, owner, stack, pattern, plan);
	}

	static float attackDamage(ServerPlayer player, ItemStack source) {
		var weapon = (Weapon) source.getItem();
		var attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
		float base = attack == null ? weapon.damage : (float) attack.getValue();
		if (attack == null || !attack.hasModifier(REINFORCEMENT_MODIFIER)) base += reinforcement(source);
		return EquipmentDamageEvent.apply(player, source, base);
	}

	private static int reinforcement(ItemStack source) {
		var rank = source.get(EquipmentComponents.REINFORCEMENT.get());
		if (rank != null) return rank;
		// 旧栈可能只保存了攻击修饰器。
		var modifiers = source.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		for (var entry : modifiers.modifiers()) {
			if (entry.matches(Attributes.ATTACK_DAMAGE, REINFORCEMENT_MODIFIER)) return (int) entry.modifier().amount();
		}
		return 0;
	}

	private static void weapon(String name, String danger, double damage, double speed, double reach,
	                           VirtueRequirements requirements) {
		weapon(name, danger, damage, speed, reach, AttackPattern.NORMAL, requirements);
	}

	private static void weapon(String name, String danger, double damage, double speed, double reach, AttackPattern pattern,
	                           VirtueRequirements requirements) {
		weapon(name, danger, damage, speed, reach, pattern, null, requirements);
	}

	private static void weapon(String name, String danger, double damage, double speed, double reach, AttackPattern pattern,
	                           WeaponTool tool, VirtueRequirements requirements) {
		registerWeapon(name, danger, damage, speed, reach, null, pattern, tool, requirements);
	}

	private static void crossbow(String name, String danger, double damage, double speed, double reach, AttackPattern pattern,
	                             VirtueRequirements requirements) {
		register(name, danger, damage, speed, reach, pattern, properties -> new EgoCrossbowItem(properties, speed, pattern, requirements));
	}

	private static void weapon(String name, String danger, double damage, double speed, double reach, Skills.Action skill,
	                           VirtueRequirements requirements) {
		var pattern = switch (skill.channel()) {
			case PHYSICS -> AttackPattern.NORMAL;
			case EROSION -> AttackPattern.BLACK;
			case SPIRIT -> AttackPattern.WHITE;
			case THE_SOUL -> AttackPattern.PALE;
		};
		weapon(name, danger, damage, speed, reach, skill, pattern, requirements);
	}

	private static void weapon(String name, String danger, double damage, double speed, double reach, Skills.Action skill, AttackPattern pattern,
	                           VirtueRequirements requirements) {
		registerWeapon(name, danger, damage, speed, reach, skill, pattern, null, requirements);
	}

	private static void registerWeapon(String name, String danger, double damage, double speed, double reach,
	                                   Skills.Action skill, AttackPattern pattern, WeaponTool tool, VirtueRequirements requirements) {
		register(name, danger, damage, speed, reach, pattern, properties -> {
			if (tool != null) tool.configure(properties);
			var combo = ComboSkills.of(skill);
			if (combo != null) properties.component(EquipmentComponents.SKILLS.get(), combo.defaults);
			if (skill == Skills.GUARD) {
				// The guard already shares the melee speed modifier with attacks.
				var defaults = UseEffects.DEFAULT;
				properties.component(DataComponents.USE_EFFECTS, new UseEffects(defaults.canSprint(), defaults.interactVibrations(), 1));
			}
			return new Weapon(properties, damage, speed, reach, skill == null, skill, pattern, tool, requirements);
		});
	}

	private static void register(String name, String danger, double damage, double speed, double reach, AttackPattern pattern,
	                             Function<Item.Properties, Item> factory) {
		ITEMS.registerItem(name + "_weapon", properties -> factory.apply(properties.stacksTo(1).fireResistant()
				.component(EquipmentComponents.DANGER_LEVEL.get(), danger)
				.component(EquipmentComponents.CHANNELS.get(), pattern.component).attributes(Weapon.modifiers(damage, speed, reach))));
	}

	private static VirtueRequirements twilight() {
		return VirtueRequirements.builder()
				.atLeast(Target.FORTITUDE, Scale.EFFECTIVE_VALUE, 111)
				.atLeast(Target.PRUDENCE, Scale.EFFECTIVE_VALUE, 111)
				.atLeast(Target.TEMPERANCE, Scale.EFFECTIVE_VALUE, 111)
				.atLeast(Target.JUSTICE, Scale.EFFECTIVE_VALUE, 111).build();
	}

	interface EgoWeapon {
		AttackPattern pattern();
		VirtueRequirements requirements();

		default VirtueRequirements requirements(ItemStack stack) {
			return requirements().forStack(stack);
		}

		default boolean allowed(Player player, ItemStack stack) {
			return requirements(stack).canUse(player) && pattern().types(stack) != null;
		}
	}

	static final class Weapon extends Item implements GeoItem, EgoWeapon {
		private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
		@Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
		@Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
		@Override public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) { consumer.accept(EquipmentRenderers.held(this)); }

		final boolean nativeMelee;
		final Skills.Action skill;
		final AttackPattern pattern;
		final WeaponTool tool;
		final float damage;
		final double speed;
		final double reach;
		final VirtueRequirements requirements;

		@Override public AttackPattern pattern() { return pattern; }
		@Override public VirtueRequirements requirements() { return requirements; }

		Weapon(Properties properties, double damage, double speed, double reach, boolean nativeMelee, Skills.Action skill,
		       AttackPattern pattern, WeaponTool tool, VirtueRequirements requirements) {
			super(properties);
			this.nativeMelee = nativeMelee;
			this.requirements = requirements;
			this.skill = skill;
			this.pattern = pattern;
			this.tool = tool;
			this.damage = (float) damage;
			this.speed = speed;
			this.reach = reach;
		}

		@Override public InteractionResult useOn(UseOnContext context) {
			if (tool == null) return super.useOn(context);
			var player = context.getPlayer();
			if (player != null && !allowed(player, context.getItemInHand())) return InteractionResult.FAIL;
			return tool.vanilla() == Items.IRON_AXE ? Items.IRON_AXE.useOn(context) : InteractionResult.PASS;
		}

		@Override public boolean canPerformAction(ItemInstance stack, ItemAbility ability) {
			return tool == null ? super.canPerformAction(stack, ability) : tool.canPerformAction(stack, ability);
		}

		@Override public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
			return super.supportsEnchantment(stack, enchantment)
					|| tool != null && enchantment.value().definition().supportedItems().contains(tool.vanilla().builtInRegistryHolder());
		}

		@Override public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
			if (super.isPrimaryItemFor(stack, enchantment)) return true;
			if (tool == null) return false;
			var definition = enchantment.value().definition();
			var vanilla = tool.vanilla().builtInRegistryHolder();
			return definition.supportedItems().contains(vanilla) && definition.primaryItems().orElse(definition.supportedItems()).contains(vanilla);
		}

		@Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (skill == null || skill == Skills.SPIKE || skill.input() == Skills.Input.SHOT
					|| hand != InteractionHand.MAIN_HAND && !skill.dual()) return InteractionResult.PASS;
			var stack = player.getItemInHand(hand);
			if (skill.input() == Skills.Input.AIM && (stack.getItem() != this || Shooting.aimHand(player) != hand)) return InteractionResult.PASS;
			if (!player.isAlive() || !allowed(player, stack) || player.isSpectator() || ResourceBreaks.preventsCombat(player)
					|| player.getCooldowns().isOnCooldown(stack)) return InteractionResult.FAIL;
			if (skill.input() == Skills.Input.AIM) return Shooting.aim(player, hand, stack);
			if (ComboSkills.of(skill) != null) {
				if (stack.getItem() != this || player.getMainHandItem() != stack) return InteractionResult.FAIL;
				// 技能冷却由服务端持有。防御获准后由原版使用标志同步给本地玩家。
				if (player instanceof ServerPlayer actor && !Combo.use(actor)) return InteractionResult.FAIL;
				return skill == Skills.DAREDEVIL ? InteractionResult.CONSUME : InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		}

		@Override public ItemUseAnimation getUseAnimation(ItemStack stack) {
			if (skill == Skills.GUARD) return ItemUseAnimation.BLOCK;
			return skill == Skills.LOVE ? ItemUseAnimation.BOW : ItemUseAnimation.NONE;
		}
		@Override public boolean onDroppedByPlayer(ItemStack stack, Player player) {
			return skill != Skills.DAREDEVIL || !Combo.locksWeapon(player, stack);
		}
		@Override public int getUseDuration(ItemStack stack, LivingEntity entity) {
			if (skill != null && skill.input() == Skills.Input.AIM) return Integer.MAX_VALUE;
			return skill == Skills.GUARD ? Combo.GUARD_TICKS : 72000;
		}
		@Override public void onStopUsing(ItemStack stack, LivingEntity entity, int remaining) {
			if (!(entity instanceof ServerPlayer player)) return;
			if (skill == Skills.GUARD) Combo.stopGuard(player, stack);
			if (skill != null && skill.input() == Skills.Input.AIM) Shooting.release(player, stack);
		}
		@Override public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
			if (skill != null && skill.input() == Skills.Input.AIM && entity instanceof ServerPlayer player) Shooting.release(player, stack);
			return false;
		}

		void shoot(ServerPlayer actor, ItemStack stack) {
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
