# AE2 智能工艺（AE2 Intelligence）

Applied Energistics 2 附属模组（Minecraft **1.21.1** · **NeoForge 21.1** · **AE2 19.2.x** · **MIT** 开源）。

把 AE2 的样板编码、样板管理、终端切换与零散杂物存储整套流程真正“智能”化。

> **English Summary**: An Applied Energistics 2 addon for Minecraft 1.21.1 (NeoForge) that adds a holographic interactive **Crafting Tree & Batch Pattern Encoder**, a **Pattern Cache** block, a visual **Pattern Access Terminal** with in-place editing and terminal fusion, standalone **Wireless Terminals** (with WUT integration), and dynamic-type **ME Smart Deep Storage Cells** (up to 16,384 types). Full in-game documentation is included in **GuideME** (English & Simplified Chinese).

## 介绍视频 / Showcase

**B站**: [【Minecraft】AE2 智能工艺：一棵合成树搞定样板编码，杂物不再占爆类型槽｜1.21.1 NeoForge 附属发布](https://www.bilibili.com/video/BV1HzUczLEwk/)

> 约 4 分半的介绍视频（中文字幕），按章节实机演示合成树、批量编码、样板缓存器、样板管理终端、无线终端与智能深度存储元件。
> A 4.5-minute walkthrough (Chinese subtitles) with in-game footage of every core device, chapter by chapter.

## 作者 / Authors

- **圆环之理鹿目圆 (ultimatemadoka)** — 设计与实现 / Design & implementation
- **GLM (Z.ai)** — 共同创作者，AI 协作开发 / Co-creator, AI-assisted development

> 本项目在开发过程中使用了 AI 辅助（GLM，由智谱 Z.ai 训练）。代码与指南文档由作者主导，AI 参与编写与调试。
> This project was built with AI assistance (GLM, trained by Z.ai).

---

## 核心功能 / Core Features

- **基础材料（Neural Processor）**：智能电路板与智能处理器，沿用 AE2 压印工艺，并兼容 ExtendedAE 电路切割器与水晶装配器高效量产。
- **智能样板编码终端（Smart Pattern Encoding Terminal）**：
  - 将目标物品的全部配方展开为交互式全息**合成树**（原版配方 + EMI/JEI 机器配方 + 流体与化学品材料链；**流体与化学品也可直接设为顶级目标**）。
  - 右上角悬浮 **3D 目标检查卡**（支持拖放换目标、查看旋转模型/存量/节点状态）。
  - 左键选分支与指定机器、右键截断子树、中键拉黑物品/机器、已有样板绿色高亮、重复子链自动折叠为可跳转的“函数”节点。
  - **按需加载**：刚打开时先算目标往下几层（默认 3 层，`autoExpandLayers` 可配），更深的节点显示为橙色“未加载”，左键即加载——再大的树也不会因为超出预算而丢配方。
  - **过滤倒空配方**：“水桶 → 桶”“装着流体的储罐 → 空储罐”这类配方不算获得容器的方式，不进树（ fluids 方向的“水桶 → 水”照常保留）。
  - **一键批量编码与自动投放**：合成样板自动送往分子装配室旁的供应器，处理样板自动送往对应机器旁的供应器；支持一键切回 AE2 原版编码界面并随时返回。
- **样板缓存器（Pattern Cache）**：
  - 接入 ME 网络的实体方块，54 格起步并支持满页自动扩页；暂存批量编码时因缺少机器或供应器满而放不下的样板（不参与自动合成）。
  - 后续补齐机器后再次批量编码会**优先从缓存器取出部署**，绝不重复消耗空白样板；支持离线直接存取，拆除方块时全部样板随方块保留。
- **智能样板管理终端（Smart Pattern Access Terminal）**：
  - 按产物所属模组分框排布全网样板并连线展示依赖关系，顶部支持按名称/材料/ID 实时搜索。
  - **双击就地编辑**：直接修改并覆写回原供应器槽位，**零空白样板消耗**（支持中键快捷改数量），确认后自动返回总览；**右键瞬间取回背包**并平滑补位；支持远程打开样板缓存器。
  - **终端融合**：在合成格与 AE2 原版、ExtendedAE、AdvancedAE 等同类样板管理终端合成即可吸收对方界面，标题栏一键切换与返回。
- **无线终端 & 无线通用终端集成（需 ae2wtlib）**：
  - 无线智能样板编码终端 & 无线智能样板管理终端**完全独立运行**，无需在网络中放置有线版本；目标、黑名单与融合清单均随物品保存。
  - 支持合成/升级并集成进**无线通用终端（WUT）**，新版 ae2wtlib（≥ 19.5.0）在界面左侧弹出全息终端选择小窗，旧版自动回落循环切换。
- **ME 智能深度存储元件（ME Smart Deep Storage Cell）**：
  - 专属智能元件外壳 + `1k ~ 256k`（装 MEGA Cells 扩展至 `1M ~ 256M`）共十档，支持原版风格低阶升高级并退还旧组件。
  - 手持右键自定义数量上限 **Limit**（默认 `1,000`，可设 `0` 进入清空模式），类型上限由容量与 Limit 动态换算，最高可达 **16,384 种类型**。
  - 放入高优先级驱动器自动按规则分流：保护已编码样板原料不被吸走（压印模板等非消耗模具仍可收纳）、低于 Limit 的零散杂物整批吸入、大宗物品流向主存储；配合 ME IO 端口双向整理，并兼容 **MEGA Cells 大宗压缩链**。
- **游戏内完整指南**：内置中英文 **AE2 指南（GuideME）** 文档页，游戏内按 `G` 即可随时翻阅。

交互行为规范见 [`TREE_SPEC.md`](TREE_SPEC.md)；引擎的实现说明（涉及的类与做法）见 [`docs/合成树引擎.md`](docs/合成树引擎.md)。

---

## 前置依赖 / Requirements

| 模组 | 要求 | 说明 |
|---|---|---|
| [Applied Energistics 2](https://modrinth.com/mod/ae2) | `19.2.0+` | 必需（含 GuideME） |
| [owo-lib](https://modrinth.com/mod/owo-lib) | `0.12.0+` | 必需（UI 框架） |
| [EMI](https://modrinth.com/mod/emi) 或 [JEI](https://modrinth.com/mod/jei) | 二选一 | 必需二选一；两者均安装时优先使用 EMI |

## 可选生态联动 / Optional Integrations

| 模组 | 联动效果 |
|---|---|
| [AE2 Wireless Terminal Library (ae2wtlib)](https://www.curseforge.com/minecraft/mc-mods/ae2wtlib) | 解锁无线智能终端、升级配方与无线通用终端（WUT）集成 |
| [Mekanism](https://modrinth.com/mod/mekanism) | 化学品材料链上溯收割与顶级目标支持 |
| [Applied Mekanistics](https://modrinth.com/mod/applied-mekanistics) | 化学品直接编码进 AE2 处理样板（需 Mekanism） |
| [ExtendedAE](https://modrinth.com/mod/extended-ae) / [AdvancedAE](https://modrinth.com/mod/advancedae) | 压印/装配器配方兼容，同类管理终端自动纳入融合清单 |
| [MEGA Cells](https://modrinth.com/mod/mega) | 解锁 `1M ~ 256M` 高阶智能深度存储元件；大宗压缩链识别与防误判 |
| [PackagedAuto](https://modrinth.com/mod/packagedauto) | 封包配方持有器并入合成树 |

> 纯 JEI 环境建议加装 [AE2 JEI Integration](https://www.curseforge.com/minecraft/mc-mods/ae2-jei-integration) 与 [FTB JEI Extras](https://www.curseforge.com/minecraft/mc-mods/ftb-jei-extras)；未安装时由本模组内置桥接兜底。

---

## 开发者 API / Developer API

`io.github.madoka520.ae2intelligence.api.AE2IntelligenceAPI`（向后兼容，只增不改）：

```java
// 注册可融合样板终端（模组构造器调用；菜单延迟求值）
AE2IntelligenceAPI.registerFusableTerminal(itemId, menuSupplier);

// 以 ME 网络上的智能编码终端为锚点打开合成树（服务端；找不到终端返回 false）
AE2IntelligenceAPI.openSmartTree(grid, player, target); // target 为 null 时保持当前目标
```

部件类实现 `IPatternAccessTermMenuHost` 的终端自动检测入表，无需手动注册；注册接口用于指定增强界面菜单，或让未实现该接口的终端入表。

---

## 构建 / Building

需要 JDK 21：

```bash
./gradlew build                         # 产物在 build/libs/
./gradlew test                          # 运行单元测试
./gradlew runClient                     # 开发客户端（默认带 EMI）
./gradlew runClient -PdevBrowser=jei    # JEI-only 运行时
./gradlew runClient -PdevBrowser=none   # 验证无查看器时的前置报错
```

## 许可 / License

[MIT](LICENSE) · 第三方素材声明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
