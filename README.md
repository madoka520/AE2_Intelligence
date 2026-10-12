# AE2 智能工艺（AE2 Smart Crafting）

Applied Energistics 2（应用能源2）的附属模组，MC 1.21.1 / NeoForge 21.1 / AE2 19.2.x。
核心功能：

- **智能样板编码终端**（可放线缆部件）：右键打开纯客户端**合成树**界面——目标物品的全部
  配方分支（原版 + EMI/JEI 收割的外部机器配方、流体/化学品材料链）、分支选择与机器选择、
  批量编码样板并自动投放供应器；
- **智能样板管理终端**：按产物模组分组的**样板总览图**（右键取出样板、双击就地编辑——
  写回供应器原槽位不耗空白样板）、全局样板缓存空间；
- **终端融合**：与其它样板管理终端合成吸收，一键切换对方界面（见下方开发者 API）。

详细行为规范见 `TREE_SPEC.md`，架构速查见 `AGENTS.md`。

## 模组开发者 API：注册可融合样板终端

智能样板管理终端支持**终端融合**：与其它样板管理终端（原版样板访问终端、
ExtendedAE 扩展样板管理终端等）在合成格里合成——对方被吸收，智能终端界面出现
「切换终端」按钮，点击直达对方的界面。

按 AE2 惯例实现的终端（部件类实现 `IPatternAccessTermMenuHost`）**无需注册**，
自动检测即入表；需要增强界面或特殊宿主时才用下面的 API：

```java
import io.github.madoka520.ae2intelligence.api.AE2IntelligenceAPI;

// 在你的模组构造器里调用：
AE2IntelligenceAPI.registerFusableTerminal(
        ResourceLocation.parse("mymod:my_pattern_terminal"),   // 终端物品 id
        () -> BuiltInRegistries.MENU.get(                      // 切换时打开的菜单（延迟求值）
                ResourceLocation.parse("mymod:my_pattern_terminal_menu")));
```

**两种用法**：

| 场景 | 效果 |
|---|---|
| 物品已被自动检测到，但菜单硬编码在部件 `onUseWithoutItem` 里 | 注册后「切换终端」直达你的真实界面（否则兜底开原版样板终端界面） |
| 物品未被自动检测到（部件类没实现该接口） | 注册后整体加入可融合清单 |

**唯一硬约束**：菜单必须按 `IPatternAccessTermMenuHost`（AE2 公开 API）解析宿主——
用 AE2 的 `MenuTypeBuilder.create(..., IPatternAccessTermMenuHost.class)` 构建的菜单
天然满足。模组不在场时物品/菜单查不到，条目自动缺席，注册无副作用。

API 包：`io.github.madoka520.ae2intelligence.api`（约定：只增不改，已发布签名不做
破坏性变更）。依赖本模组的 Gradle 坐标（发布后）：

```groovy
// CurseMaven 或 Modrinth Maven（模组发布后可用；坐标以发布页为准）
compileOnly "maven.modrinth:ae2-intelligence:${ae2i_version}"
```

## 架构与数据流

智能合成树是纯客户端屏幕（无容器菜单），与服务端部件的全部交互走网络载荷。
一个包一段职责，详细说明见各包的 `package-info.java`：

```mermaid
flowchart LR
    subgraph 服务端
        RS[RecipeSource<br/>候选溯源<br/>原版索引+EMI外部配方]
        R[RecipeTreeResolver<br/>递归展开多配方树]
        TD[TreeData<br/>14列行编码]
        M[(SmartTreeMemory<br/>全局记忆·世界存档)]
        C[(SmartTreeConfig<br/>黑名单/模组屏蔽)]
        SH[SmartTreeHandlers<br/>C2S处理+重发]
        RS --> R
        M --> R
        C --> R
        R --> TD
        SH --> R
    end
    subgraph 客户端
        H[SmartTreeScreenHooks<br/>分块组装]
        S[SmartTreeScreen<br/>界面壳·数据回调]
        EMI[EmiRecipeHarvester<br/>收割未解析配方]
        TE[TreeEntries<br/>行→条目+EMI增强]
        TL[TreeLayout<br/>两遍法布局]
        TG[TreeGraphComponent<br/>绘制/命中]
        H --> S --> TE --> TL --> TG
        S -.-> JEI
    end
    TD -- "S2C 树数据(~30K分块)" --> H
    S -- "C2S 截断/选配方/黑名单..." --> SH
    JEI -- "C2S ExternalRecipes" --> SH
```

一次典型交互的闭环：玩家右键节点 → `NodeClicks` 发 C2S 载荷 →
`SmartTreeHandlers` 定位部件、应用变更（部件 NBT + 全局记忆）→ 重解析整棵树 →
`TreeData` 编码分块下发 → 客户端 `onTreeData` 解码重建（携带旧视口，画面不跳）→
树上出现未解析物品时再触发一轮 EMI 收割（最多 3 轮收敛）。

## 版本规划

| 目标 | MC 版本 | 加载器 | 状态 |
|---|---|---|---|
| 主线 | 1.21.1 | NeoForge 21.1.249 | ✅ 当前工程 |
| 移植 | 1.20.1 | Forge（NeoForge 不存在 1.20.1 版本） | ⏳ 阶段 3，另开分支 |

当前锁定的依赖版本（都写在 `gradle.properties`，升级时只改这一个文件）：

- Minecraft 1.21.1
- NeoForge 21.1.249
- AE2 19.2.17（Maven Central 上的 1.21.1 NeoForge 版本线是 19.2.x）
- guideme 21.1.17（AE2 的必需依赖）
- Parchment 映射 1.21.1-2024.11.17（开发期参数名友好化，不进产物）
- Java 21

## 开发环境

需要 JDK 21。本机已确认安装在 `D:\apps\sdks\java\openjdk-21.0.2`
（PATH 上的默认 Java 是 18，不用改系统 PATH，按下面步骤在 IDEA 里指定即可）。

### 用 IntelliJ IDEA 打开

1. `File → Open` 选择本目录（不是 src 目录），信任项目。
2. 等 Gradle 同步完成（右下角进度条，首次要下载约 1GB 依赖，几分钟到十几分钟）。
3. 如果弹出提示选择 Gradle JVM / SDK，选 `D:\apps\sdks\java\openjdk-21.0.2`；
   也可以在 `File → Settings → Build Tools → Gradle → Gradle JVM` 里改。
4. 同步完成后，右上角运行配置会出现 `client` / `server` / `data`，选 **client** 点运行。

### 命令行方式（Git Bash）

```bash
export JAVA_HOME="D:/apps/sdks/java/openjdk-21.0.2"
./gradlew runClient   # 启动带 AE2 的开发客户端
./gradlew build       # 构建发布用 jar，产物在 build/libs/
```

验证成功的标志：创造物品栏的标签行里出现独立的「AE2 智能」标签页（图标是神经处理器、自带搜索框），
里面能找到「神经处理器」；游戏内 Mod 列表里能看到 AE2 Intelligence 和 AE2。

## 依赖机制说明

`build.gradle` 里 AE2 相关的依赖有三行，各司其职：

```groovy
compileOnly "org.appliedenergistics:appliedenergistics2:${ae2_version}:api"  // 写代码用的 API
localRuntime "org.appliedenergistics:appliedenergistics2:${ae2_version}"     // 跑游戏用的完整模组
localRuntime "org.appliedenergistics:guideme:${guideme_version}"            // AE2 的必需依赖
```

- `compileOnly + :api`：只引入 AE2 的 API 包，代码里可以 `import org.appliedenergistics.api.*`。
- `localRuntime`：只在本地 `runClient` 时把完整 AE2 装进游戏，**不会**传染给别的工程，构建产物也不依赖它。
- 你的模组对 AE2 的"硬依赖"声明在 `src/main/templates/META-INF/neoforge.mods.toml` 里（`modId="ae2"` 那段）。

## 目录结构

```
├── build.gradle                    # 构建脚本：插件、依赖、运行配置
├── settings.gradle                 # Gradle 工程设置
├── gradle.properties               # 所有版本号集中在这里（升级改这里）
├── gradlew / gradlew.bat           # Gradle wrapper 启动脚本
└── src/main/
    ├── java/io/github/madoka520/ae2intelligence/
    │   └── AE2Intelligence.java    # 模组主类：@Mod 入口、物品注册、创造物品栏
    ├── templates/META-INF/
    │   └── neoforge.mods.toml      # 模组元数据模板（构建时替换 ${版本号} 变量）
    └── resources/assets/ae2intelligence/
        ├── lang/en_us.json         # 英文名：神经处理器 = Neural Processor
        ├── lang/zh_cn.json         # 中文名：神经处理器
        ├── models/item/neural_processor.json   # 物品模型：指向材质
        └── textures/item/neural_processor.png  # 16x16 材质
```

## 怎么再加一个物品（五步）

1. `AE2Intelligence.java` 里加一行注册：
   `public static final DeferredItem<Item> XXX = ITEMS.registerSimpleItem("xxx", new Item.Properties());`
2. 把 `XXX.get()` 加进 `MAIN_TAB` 的 `displayItems`：`output.accept(XXX.get());`
3. `lang/en_us.json` 和 `zh_cn.json` 里加 `"item.ae2intelligence.xxx": "名称"`。
4. 复制一份 `models/item/neural_processor.json`，改名并替换里面的材质路径。
5. 放一张 `textures/item/xxx.png`（16x16，透明背景）。

## 常见问题

- **首次构建很慢**：要下载 Gradle、NeoForge、反编译 Minecraft，属正常现象，之后就快了。
- **Gradle 报 Java 版本错误**：确认 `JAVA_HOME` 指向 JDK 21（见上文），IDEA 里确认 Gradle JVM 设置。
- **改了 gradle.properties 没生效**：在 IDEA 里点右侧 Gradle 面板的刷新（Reload All Gradle Projects）。
- **中文乱码**：文件都是 UTF-8；如果控制台乱码，`IDEA → Help → Edit Custom VM Options` 加一行 `-Dfile.encoding=UTF-8`。

## 下一步（阶段 2）

骨架已就绪，接下来是设计真正的功能。AE2 的 API 在 `org.appliedenergistics.api` 包下，
常用于附属模组的扩展点包括：自定义存储元件（Cell）、升级卡、P2P 隧道、自动合成相关。
想好"Intelligence"要做什么之后，我们再往里填内容。

## 许可

本项目以 [MIT](LICENSE) 许可发布；第三方素材衍生与致谢见
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
