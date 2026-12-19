# 开发与效果扩展

[返回模组首页](../README.md)

Mod ID `ego_equipment`。Minecraft 26.1.2、NeoForge 26.1.2.130、JDK 25。依赖 SeedOfLight（同级源码或 Maven Local）、Curios 和 GeckoLib 5.5.3。光之种与 Curios 版本见 [gradle.properties](../gradle.properties)。不要求 EGO-Curios。`./gradlew classes test` 校验独立注册，开发入口为 `runClient` 和 `runServer`。

## 事件与蓝图

独立模式提供 69 件武器的基础属性、63 套整甲的装备槽与属性，以及 `EquipmentDamageEvent` 伤害扩展点。已安装异想体提供者时通过 `GatherBlueprintsEvent` 提供研发蓝图。没有收容模块时仍能注册物品。

## 可选特效

切割显示使用光之种的可选 Photon 适配器。资源包可提供 `assets/ego_equipment/fx/slash.fx` 和 `assets/ego_equipment/fx/heavy_slash.fx`。不附送测试特效，缺少后端或资源时继续显示轮廓。表现不参与服务端命中结算。

## 服务端结算

飞行对象由光之种 `VirtualSpace` 推进，绑定施放者实例。魔弹和爱恨星星通过可见轨迹在客户端显示，中途不重复发送同一段粒子；入射、碰撞和资源扣减只在服务端处理。爱恨星星按 0.35 格半径扫掠，每名队友仅恢复一次。旧存档中的实体版星弹仍通过原 ID 加载，沿用原有剩余寿命、通道、伤害和已治疗名单。

`AttackPattern` 处理逐刻多段、概率分支、低生命与理智阈值、随机或同时四色。连续追击绑定原主手栈；同一目标的同类持续效果刷新而非叠加。笑靥的每日击杀数沿用旧附件，跨日移除。霜之碎片、凝视、愉悦、爱慕、失乐园、闪金冲锋和被删节等使用独立结算。

拟态和爱恨动作按栈身份、物理手、开始时间及攻速同步。左右手共用原片段和镜像规则。服务端在命中窗口内对持物骨骼做连续扫掠，拟态五次采样，爱恨四次，同一刻复用粗筛包围盒与窄相碰撞轨迹。推击保留短距离独立判定。客户端按同步姿态绘制第一人称手部和第三人称动作，不上报命中结果。
