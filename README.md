# EGO-Equipment

Mod ID `ego_equipment`。Minecraft 26.1.2、NeoForge 26.1.2.130、JDK 25。依赖 SeedOfLight 0.1.3（同级源码或 Maven Local）与第三方 Curios 15.0.0，不要求 EGO-Curios。`./gradlew classes test` 校验独立注册，开发入口为 `runClient` 和 `runServer`。

独立模式提供 69 件武器的基础属性、63 套整甲的装备槽与属性，以及 `EquipmentDamageEvent` 伤害扩展点。已安装异想体提供者时通过 `GatherBlueprintsEvent` 提供研发蓝图。没有收容模块时仍能注册物品。

需要 GeckoLib 5.5.3。已有完整素材的 9 件正式武器保留原 GUI 图标和非 GUI 手持模型，魔弹、以爱与恨之名两套整甲使用原穿戴模型。联合安装时由原项目注册完整装备。

独立模式的武器和整甲位于创造栏的战斗分类。28 个缺少原图的武器暂用原版铁剑图标。
