package org.unitego.egoequipment;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.unitego.seedoflight.api.containment.GatherAbnormalitiesEvent;
import org.unitego.seedoflight.api.containment.GatherBlueprintsEvent;

@Mod("ego_equipment")
public final class EgoEquipment {
	public EgoEquipment(IEventBus bus) {
		if (!ModList.get().isLoaded("lobecorp")) {
			ArmorSuits.init(bus);
			NeoForge.EVENT_BUS.addListener(ArmorSuits::equip);
			NeoForge.EVENT_BUS.addListener(WeaponClips::register);
			Weapons.init(bus);
		}
		NeoForge.EVENT_BUS.addListener(EgoEquipment::blueprints);
	}

	private static void blueprints(GatherBlueprintsEvent event) {
		for (var profile : GatherAbnormalitiesEvent.collect()) {
			profile.blueprints().forEach(event::register);
		}
	}
}
