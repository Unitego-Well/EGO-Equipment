package org.unitego.egoequipment;

import com.geckolib.GeckoLibConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.unitego.seedoflight.api.combat.EquipmentComponents;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShootingTest {
	private final ServerPlayer player = mock(ServerPlayer.class);
	private final ServerLevel level = mock(ServerLevel.class);
	private final Inventory inventory = mock(Inventory.class);
	private final ItemCooldowns cooldowns = mock(ItemCooldowns.class);
	private final AttachmentHolder data = new AttachmentHolder() {};
	private final AttributeInstance speed = new AttributeInstance(Attributes.ATTACK_SPEED, ignored -> {});
	private final List<ItemStack> shots = new ArrayList<>();
	private ItemStack main = ItemStack.EMPTY;
	private ItemStack off = ItemStack.EMPTY;
	private ItemStack used = ItemStack.EMPTY;
	private InteractionHand hand;
	private long now;
	private long identity;
	private MockedStatic<Skills> skills;

	@BeforeEach void setup() {
		when(player.level()).thenReturn(level);
		when(level.getGameTime()).thenAnswer(call -> now);
		when(player.getInventory()).thenReturn(inventory);
		when(player.getCooldowns()).thenReturn(cooldowns);
		when(player.getMainArm()).thenReturn(HumanoidArm.RIGHT);
		when(player.isAlive()).thenReturn(true);
		when(player.isCreative()).thenReturn(true);
		when(player.getMainHandItem()).thenAnswer(call -> main);
		when(player.getOffhandItem()).thenAnswer(call -> off);
		when(player.getItemInHand(MAIN_HAND)).thenAnswer(call -> main);
		when(player.getItemInHand(OFF_HAND)).thenAnswer(call -> off);
		when(player.getLastClientMoveIntent()).thenReturn(Vec3.ZERO);
		when(player.getAttribute(Attributes.ATTACK_SPEED)).thenReturn(speed);
		when(player.getAttributeValue(Attributes.ATTACK_SPEED)).thenAnswer(call -> speed.getValue());
		when(player.isUsingItem()).thenAnswer(call -> !used.isEmpty());
		when(player.getUseItem()).thenAnswer(call -> used);
		when(player.getUsedItemHand()).thenAnswer(call -> hand);
		doAnswer(call -> {
			hand = call.getArgument(0);
			used = player.getItemInHand(hand);
			return null;
		}).when(player).startUsingItem(any(InteractionHand.class));
		doAnswer(call -> {
			used = ItemStack.EMPTY;
			return null;
		}).when(player).stopUsingItem();
		when(player.getExistingDataOrNull(Combo.SHOOTING)).thenAnswer(call -> data.getExistingDataOrNull(Combo.SHOOTING));
		when(player.setData(eq(Combo.SHOOTING), any())).thenAnswer(call -> data.setData(Combo.SHOOTING, call.getArgument(1)));
		when(player.removeData(Combo.SHOOTING)).thenAnswer(call -> data.removeData(Combo.SHOOTING));
		when(player.setData(eq(Combo.AIM), any())).thenAnswer(call -> data.setData(Combo.AIM, call.getArgument(1)));
		when(player.removeData(Combo.AIM)).thenAnswer(call -> data.removeData(Combo.AIM));
		skills = mockStatic(Skills.class);
		skills.when(() -> Skills.cast(eq(player), any(ItemStack.class), any(Skills.Action.class), anyFloat())).thenAnswer(call -> {
			ItemStack stack = call.getArgument(1);
			assertSame(((Weapons.Weapon) stack.getItem()).skill, call.getArgument(2));
			shots.add(stack);
			return null;
		});
	}

	@AfterEach void close() {
		skills.close();
	}

	private ItemStack weapon(String name) {
		var item = BuiltInRegistries.ITEM.getValue(Identifier.parse("lobecorp:" + name + "_weapon"));
		var stack = new ItemStack(Holder.direct(item, DataComponentMap.EMPTY));
		stack.set(GeckoLibConstants.STACK_ANIMATABLE_ID_COMPONENT.get(), ++identity);
		if (item instanceof Weapons.Weapon gun) {
			var modifier = new AttributeModifier(Identifier.parse("test:weapon_speed"), gun.speed - 4, AttributeModifier.Operation.ADD_VALUE);
			stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY.withModifierAdded(
					Attributes.ATTACK_SPEED, modifier, EquipmentSlotGroup.MAINHAND));
		}
		return stack;
	}

	private void aim(InteractionHand input) {
		assertSame(input, Shooting.aimHand(player));
		assertSame(InteractionResult.CONSUME, player.getItemInHand(input).use(level, player, input));
		assertSame(player.getItemInHand(input), used);
	}

	private void release() {
		var stack = used;
		var gun = (Weapons.Weapon) stack.getItem();
		assertFalse(gun.releaseUsing(stack, level, player, 0));
		player.stopUsingItem();
		gun.onStopUsing(stack, player, 0);
	}

	private void click(long time) {
		now = time;
		Shooting.Trigger.from(player, Shooting.attackHand(player), false).accept(player);
	}

	private void tick(long time) {
		now = time;
		NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
	}

	private ShootingMotion pose() {
		var pose = data.getExistingDataOrNull(Combo.AIM);
		assertNotNull(pose);
		return pose;
	}

	@Test void ordinaryShotsConsumeVanillaAttacksAndRepeatAtMostOncePerTick() {
		for (var name : List.of("soda", "fourth_match_flame", "solitude", "beak", "today_is_expression", "tough",
				"engulfing_dream", "cherry_blossoms", "harmony", "laetitia", "syrinx", "hornet", "exuviae",
				"feather_of_honor", "sound_of_a_star", "pink", "adoration")) {
			main = weapon(name);
			shots.clear();
			assertSame(InteractionResult.PASS, main.use(level, player, MAIN_HAND));
			assertSame(ItemUseAnimation.NONE, main.getUseAnimation());
			click(1);
			var repeat = Shooting.Trigger.from(player, MAIN_HAND, true);
			repeat.accept(player);
			assertEquals(List.of(main), shots, name);
			tick(2);
			repeat.accept(player);
			tick(3);
			assertTrue(NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, player)).isCanceled());
			tick(4);
			assertTrue(NeoForge.EVENT_BUS.post(new LeftClickBlock(player, BlockPos.ZERO, Direction.UP, LeftClickBlock.Action.START)).isCanceled());
			assertFalse(NeoForge.EVENT_BUS.post(new LeftClickBlock(player, BlockPos.ZERO, Direction.UP, LeftClickBlock.Action.ABORT)).isCanceled());
			tick(5);
			assertEquals(List.of(main, main, main, main), shots, name);
		}
		verify(cooldowns, never()).addCooldown(any(ItemStack.class), anyInt());
	}

	@Test void heldInputCannotTransferToAReplacementStackOrBypassRequirements() {
		main = weapon("pink");
		main.set(EquipmentComponents.SOURCE.get(), UUID.randomUUID());
		var press = Shooting.Trigger.from(player, MAIN_HAND, false);
		var repeat = Shooting.Trigger.from(player, MAIN_HAND, true);
		when(player.isCreative()).thenReturn(false);
		press.accept(player);
		when(player.isCreative()).thenReturn(true);
		when(inventory.getSelectedSlot()).thenReturn(1);
		press.accept(player);
		when(inventory.getSelectedSlot()).thenReturn(0);
		when(cooldowns.isOnCooldown(main)).thenReturn(true);
		press.accept(player);
		assertTrue(shots.isEmpty());
		when(cooldowns.isOnCooldown(main)).thenReturn(false);
		press.accept(player);
		main = main.copy();
		now++;
		repeat.accept(player);
		main.set(EquipmentComponents.SOURCE.get(), UUID.randomUUID());
		press.accept(player);
		assertEquals(1, shots.size());
		assertFalse(data.hasData(Combo.SHOOTING));
	}

	@Test void magicNeedsARaisedGunAndCompletesEachShotBeforeAnother() {
		main = weapon("magic_bullet");
		speed.setBaseValue(2.33);
		click(0);
		aim(MAIN_HAND);
		click(19);
		assertTrue(shots.isEmpty());
		click(20);
		click(29);
		assertEquals(List.of(main), shots);
		speed.setBaseValue(4.66);
		click(30);
		click(34);
		click(35);
		release();
		tick(40);
		assertTrue(data.hasData(Combo.SHOOTING));
		tick(47);
		assertFalse(data.hasData(Combo.SHOOTING));
		assertEquals(List.of(main, main, main), shots);
		aim(MAIN_HAND);
		tick(60);
		release();
		assertEquals(3, shots.size());
	}

	@Test void singleSolemnKeepsItsAimAndSupportsAnOffhandOnlyGun() {
		off = weapon("solemn_lament_white");
		click(0);
		aim(OFF_HAND);
		var aim = pose().aim();
		assertEquals(HumanoidArm.LEFT, pose().frame(player, 0).arm());
		click(4);
		assertTrue(shots.isEmpty());
		click(5);
		click(14);
		assertEquals(List.of(off), shots);
		click(15);
		assertSame(off, used);
		tick(25);
		assertSame(aim, pose().aim());
		assertEquals(WeaponClips.BUNDLED.solemn().sample("single_fire_1", HumanoidArm.LEFT, 1.25), pose().frame(player, 0));
		release();
		tick(40);
		assertTrue(data.hasData(Combo.SHOOTING));
		tick(41);
		assertFalse(data.hasData(Combo.SHOOTING));
		assertEquals(List.of(off, off), shots);
	}

	@Test void pairedSolemnFiresOffhandFirstAndFinishesAfterRelease() {
		main = weapon("solemn_lament_black");
		off = weapon("solemn_lament_white");
		speed.setBaseValue(4);
		speed.addTransientModifier(main.get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers().getFirst().modifier());
		assertSame(InteractionResult.PASS, off.use(level, player, OFF_HAND));
		click(0);
		tick(2);
		aim(MAIN_HAND);
		click(6);
		assertTrue(shots.isEmpty());
		click(7);
		click(8);
		release();
		assertEquals(List.of(off), shots);
		assertSame(InteractionResult.FAIL, main.use(level, player, MAIN_HAND));
		tick(9);
		tick(9);
		assertEquals(List.of(off, main), shots);
		tick(16);
		assertEquals(-1, pose().lowered());
		tick(17);
		assertEquals(17, pose().lowered());
		assertEquals(WeaponClips.BUNDLED.solemn().sample("double_fire_2", HumanoidArm.RIGHT, 0.5), pose().frame(player, 0));
		tick(20);
		assertEquals(WeaponClips.BUNDLED.solemn().sample("double_fire_3", HumanoidArm.RIGHT, 0.15), pose().frame(player, 0));
		tick(30);
		assertTrue(data.hasData(Combo.SHOOTING));
		tick(31);
		assertFalse(data.hasData(Combo.SHOOTING));
		assertEquals(2, shots.size());
		verify(cooldowns, never()).addCooldown(any(ItemStack.class), anyInt());
	}

	@Test void pairedAimUsesTheSlowerHandAndFireUsesTheMeanOfBothRates() {
		main = weapon("solemn_lament_white");
		off = weapon("solemn_lament_black");
		var faster = new AttributeModifier(Identifier.parse("test:weapon_speed"), -2.5, AttributeModifier.Operation.ADD_VALUE);
		main.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY.withModifierAdded(
				Attributes.ATTACK_SPEED, faster, EquipmentSlotGroup.MAINHAND));
		speed.setBaseValue(4);
		speed.addTransientModifier(faster);
		aim(MAIN_HAND);
		assertEquals(1, pose().aim().rate());
		click(4);
		assertTrue(shots.isEmpty());
		click(5);
		assertEquals(2, pose().shot().orElseThrow().rate());
		assertEquals(List.of(off), shots);
		tick(6);
		assertEquals(List.of(off, main), shots);
		click(9);
		assertEquals(2, shots.size());
		click(10);
		assertEquals(List.of(off, main, off), shots);
	}

	@Test void otherWeaponControlsKeepTheirOwnInputEvenWithAnOffhandGun() {
		off = weapon("solemn_lament_black");
		for (var name : List.of("mimicry", "in_the_name_of_love_and_hate", "life_for_a_daredevil", "paradise_lost",
				"screaming_wedge", "faint_aroma", "hypocrisy")) {
			main = weapon(name);
			assertNull(Shooting.attackHand(player), name);
			assertNull(Shooting.aimHand(player), name);
		}
	}

	@Test void replacementOfEitherSolemnGunOrLeavingTheWorldCancelsTheSecondShot() {
		for (var change : List.of("main", "off", "empty", "identity", "arm", "leave")) {
			main = weapon("solemn_lament_white");
			off = weapon("solemn_lament_black");
			when(player.getMainArm()).thenReturn(HumanoidArm.RIGHT);
			speed.setBaseValue(4);
			speed.addTransientModifier(main.get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers().getFirst().modifier());
			shots.clear();
			now = 0;
			aim(MAIN_HAND);
			click(5);
			switch (change) {
				case "main" -> main = main.copy();
				case "off" -> off = off.copy();
				case "empty" -> off.shrink(1);
				case "identity" -> off.set(EquipmentComponents.SOURCE.get(), UUID.randomUUID());
				case "arm" -> when(player.getMainArm()).thenReturn(HumanoidArm.LEFT);
				case "leave" -> NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(player, level));
			}
			tick(7);
			assertEquals(1, shots.size(), change);
			assertFalse(data.hasData(Combo.SHOOTING));
			assertFalse(data.hasData(Combo.AIM));
			assertFalse(player.isUsingItem());
			speed.removeModifier(Identifier.parse("test:weapon_speed"));
		}
	}
}
