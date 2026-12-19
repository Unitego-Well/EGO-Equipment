package org.unitego.egoequipment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.component.CustomData;
import org.unitego.seedoflight.api.containment.WorkRisk.Channel;

import java.util.List;

record WeaponDamageTypes(List<Channel> channels, Selection selection) {
	enum Selection { FIXED, SIMULTANEOUS, RANDOM }

	private static final Codec<WeaponDamageTypes> CODEC = RecordCodecBuilder.<WeaponDamageTypes>create(fields -> fields.group(
			nameCodec(Channel.class).listOf().fieldOf("channels").forGetter(WeaponDamageTypes::channels),
			nameCodec(Selection.class).fieldOf("selection").forGetter(WeaponDamageTypes::selection)
	).apply(fields, WeaponDamageTypes::new)).validate(types -> {
		if (types.channels.isEmpty() || types.selection == Selection.FIXED && types.channels.size() != 1) {
			return DataResult.error(() -> "Invalid weapon damage channel count");
		}
		return DataResult.success(types);
	});

	WeaponDamageTypes {
		channels = List.copyOf(channels);
	}

	// 旧栈保存枚举名，和 WorkRisk 数据包中的小写名称不同。
	private static <T extends Enum<T>> Codec<T> nameCodec(Class<T> type) {
		return Codec.STRING.comapFlatMap(name -> {
			try {
				return DataResult.success(Enum.valueOf(type, name));
			} catch (IllegalArgumentException ignored) {
				return DataResult.error(() -> "Unknown weapon damage value: " + name);
			}
		}, Enum::name);
	}

	CustomData encode() {
		return CustomData.of(CODEC.encodeStart(NbtOps.INSTANCE, this).getOrThrow().asCompound().orElseThrow());
	}

	static WeaponDamageTypes decode(CustomData data) {
		return CODEC.parse(NbtOps.INSTANCE, data.copyTag()).result().orElse(null);
	}

	List<Channel> select(RandomSource random) {
		return switch (selection) {
			case FIXED -> channels;
			case SIMULTANEOUS -> channels.stream().distinct().toList();
			case RANDOM -> List.of(channels.get(random.nextInt(channels.size())));
		};
	}
}
