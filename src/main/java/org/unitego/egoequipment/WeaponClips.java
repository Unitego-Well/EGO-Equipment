package org.unitego.egoequipment;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.resource.ListenerKey;
import org.unitego.seedoflight.api.animation.PlayerClips;

import java.util.Arrays;
import java.util.List;

final class WeaponClips extends SimplePreparableReloadListener<WeaponClips.Library> {
	static final Identifier ID = Identifier.parse("ego_equipment:weapon_clips");
	static final ListenerKey<WeaponClips> KEY = ListenerKey.create(ID);
	static final Library BUNDLED = new Library(
			new PlayerClips(WeaponMotion.class, Identifier.parse("ego_equipment:mimicry_weapon"),
					List.of("light_attack_1", "light_attack_2", "light_attack_3", "heavy_attack", "counter",
							"counter_follow_up", "push", "guard_start", "guard_hold")),
			new PlayerClips(WeaponMotion.class, Identifier.parse("ego_equipment:love_and_hate"),
					List.of("staff_double_strike1", "staff_double_strike2", "staff_to_pistol")),
			new PlayerClips(WeaponMotion.class, Identifier.parse("ego_equipment:life_for_a_daredevil"),
					Arrays.stream(Daredevil.values()).map(blade -> blade.clip).toList()),
			new PlayerClips(ShootingMotion.class, Identifier.parse("ego_equipment:magic_bullet"),
					List.of("fire1", "fire2", "fire3")),
			new PlayerClips(ShootingMotion.class, Identifier.parse("ego_equipment:solemn_lament"),
					List.of("single_fire_1", "single_fire_2", "single_fire_3", "double_fire_1", "double_fire_2", "double_fire_3")));
	static final WeaponClips CLIENT = new WeaponClips();
	private volatile Library current = BUNDLED;

	record Library(PlayerClips mimicry, PlayerClips staff, PlayerClips daredevil, PlayerClips magic, PlayerClips solemn) {}

	static void register(AddServerReloadListenersEvent event) {
		event.addRetainedListener(KEY, new WeaponClips());
	}

	static Library server(ServerLevel level) {
		return level.getServer().getServerResources().managers().getListener(KEY).current;
	}

	Library current() {
		return current;
	}

	@Override protected Library prepare(ResourceManager manager, ProfilerFiller profiler) {
		try {
			return new Library(BUNDLED.mimicry().withOverrides(manager), BUNDLED.staff().withOverrides(manager),
					BUNDLED.daredevil().withOverrides(manager), BUNDLED.magic().withOverrides(manager),
					BUNDLED.solemn().withOverrides(manager));
		} catch (IllegalArgumentException failure) {
			if (this != CLIENT) throw failure;
			LogUtils.getLogger().warn("Keeping previous player clips after a failed resource reload", failure);
			return current;
		}
	}

	@Override protected void apply(Library library, ResourceManager manager, ProfilerFiller profiler) {
		current = library;
	}
}
