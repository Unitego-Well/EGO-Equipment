# EGO-Equipment

Mod ID `ego_equipment`。Minecraft 26.1.2、NeoForge 26.1.2.130、JDK 25。依赖 SeedOfLight 0.1.3（同级源码或 Maven Local）与第三方 Curios 15.0.0，不要求 EGO-Curios。`./gradlew classes test` 校验独立注册，开发入口为 `runClient` 和 `runServer`。

独立模式提供 69 件武器的基础属性、63 套整甲的装备槽与属性，以及 `EquipmentDamageEvent` 伤害扩展点。已安装异想体提供者时通过 `GatherBlueprintsEvent` 提供研发蓝图。没有收容模块时仍能注册物品。

独立版不是整合版的完整玩法替代品。专属攻击、远程与技能动作、穿孔表现、护甲分件兼容及高级渲染仍在旧项目。联合安装时由原项目注册完整装备。

独立模式的武器和整甲位于创造栏的战斗分类。28 个缺少原图的武器暂用原版铁剑图标。
