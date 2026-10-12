# AE2 智能工艺（AE2 Smart Crafting）

Applied Energistics 2 附属模组 — 智能样板终端。MC 1.21.1 / NeoForge 21.1 / AE2 19.2.x。

## 功能

- **智能样板编码终端**（线缆部件）：右键打开合成树界面——目标物品的全部配方分支
  （原版 + EMI/JEI 收割的机器配方、流体/化学品材料链），支持分支与机器选择、
  批量编码并自动投放供应器
- **智能样板管理终端**（线缆部件）：按产物模组分组的样板总览图，右键取出、
  双击就地编辑（不耗空白样板），附全局样板缓存空间
- **无线终端**：上述两者的无线版，接入无线通用终端（WUT）循环切换（需 ae2wtlib）
- **终端融合**：与其它样板管理终端合成吸收，界面内一键切换对方界面

交互行为规范见 `TREE_SPEC.md`。

## 前置

| 前置 | 版本 |
|---|---|
| [Applied Energistics 2](https://modrinth.com/mod/applied-energistics-2) | 19.2.0+ |
| [owo-lib](https://modrinth.com/mod/owo-lib) | 0.12.0+ |
| [EMI](https://modrinth.com/mod/emi) 或 [JEI](https://modrinth.com/mod/jei) | 二选一；均未安装时拒绝加载，两者都在时使用 EMI |

## 可选联动

| 模组 | 效果 |
|---|---|
| [ae2wtlib](https://www.curseforge.com/minecraft/mc-mods/ae2wtlib) | 无线终端物品与升级配方 |
| [Mekanism](https://modrinth.com/mod/mekanism) | 化学品材料链（叶子上溯收割） |
| [Applied Mekanistics](https://modrinth.com/mod/applied-mekanistics) | 化学品可编码进样板（需 Mekanism） |
| ExtendedAE / AdvancedAE | 其样板终端自动加入融合清单 |

纯 JEI 环境建议加装 [AE2 JEI Integration](https://www.curseforge.com/minecraft/mc-mods/ae2-jei-integration)（补 AE2 本体分类）和 [FTB JEI Extras](https://www.curseforge.com/minecraft/mc-mods/ftb-jei-extras)（补 ExtendedAE/AdvancedAE 分类）；未装时由本模组内置桥接兜底。

## 开发者 API

`io.github.madoka520.ae2intelligence.api.AE2IntelligenceAPI`，只增不改：

```java
// 注册可融合样板终端（模组构造器调用；菜单延迟求值）
AE2IntelligenceAPI.registerFusableTerminal(itemId, menuSupplier);

// 以 ME 网络上的智能编码终端为锚点打开合成树（服务端；找不到终端返回 false）
AE2IntelligenceAPI.openSmartTree(grid, player, target); // target 为 null 时保持当前目标
```

部件类实现 `IPatternAccessTermMenuHost` 的终端自动检测入表，无需注册；注册用于指定
增强界面菜单，或让未实现该接口的终端入表。菜单必须按 `IPatternAccessTermMenuHost`
解析宿主（AE2 `MenuTypeBuilder.create(..., IPatternAccessTermMenuHost.class)` 构建的天然满足）。

## 构建

需要 JDK 21。

```bash
./gradlew build          # 产物在 build/libs/
./gradlew runClient      # 开发客户端，默认带 EMI
./gradlew runClient -PdevBrowser=jei    # JEI-only 运行时
./gradlew runClient -PdevBrowser=none   # 验证无查看器时的前置报错
```

依赖版本集中在 `gradle.properties`；包结构与各层职责见源码内 `package-info.java`。

## 许可

[MIT](LICENSE)。第三方素材声明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
