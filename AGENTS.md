# AE2 Intelligence — 开发记忆（新会话先读本文件，避免重读代码/历史）

> 目标：给新会话最小上下文。按主题速查，细节再看源码（全部类/方法都有中文 javadoc）。
> **规范**：树的行为/协议/交互规则以 `TREE_SPEC.md` 为单一权威（SPEC S-n 引用）——改行为先改规范。

## 项目与环境

- AE2 附属：**智能样板编码终端**（可放线缆部件），右键开纯客户端合成树界面，展示目标物品全部配方分支。
- NeoForge **1.21.1** / Java 21 / AE2 19.2.17 / owo-lib UI / **配方查看器二选一：EMI（优先）或 JEI**（mods.toml 双 optional + 模组构造期强制检查报错——NeoForge 依赖声明无"或"语法，见 `AE2Intelligence` 构造器；都装走 EMI）。
- dev 运行时（localRuntime，不进产物）：Mekanism、**Applied Mekanistics**、ExtendedAE+Glodium + 查看器（默认 EMI；`-PdevBrowser=jei` 换 JEI-only、`-PdevBrowser=none` 验证前置报错屏）。JEI 走 CurseMaven 文件 id（Modrinth maven 会解析到 Fabric 版）。Mekanism/AM 另有 compileOnly（联动 API 用）。
- 命令：`./gradlew compileJava`（验证编译）；`runClient` 测游戏。**gradle 不转发 stdin**——无头验证用临时 ServerStartedEvent dump，用完删。

## 架构数据流（一屏）

```
服务端: RecipeSource(候选溯源:原版索引缓存+查看器外部配方) → RecipeTreeResolver(递归展开)
        → TreeData(16列分号行格式 + #bl/#sel头行) --S2C 分块30K--> 客户端
客户端: gui/SmartTreeScreenHooks(组装) → gui/SmartTreeScreen(壳) → gui/tree/TreeEntries
        (行→SmartNodeData+身份键key+NodeKind+查看器增强) → widget/CanvasComponent(画布:
        视口/拖拽/缩放/点击仲裁) + widget/TreeGraph<T>(通用树:布局/绘制/命中/悬停/
        行内选项展开动画/双击窗口)——呈现经 gui/tree/SmartTreePresenter(Presenter)、
        事件经 gui/tree/NodeClicks(Listener)注入
交互:   树组件回调 → gui/tree/NodeClicks(点击语义, 全部用 SmartNodeData.key)
        --C2S(部件pos定位)--> network/SmartTreeHandlers(自描述键路由) → 重解析重发
收割:   树到达 → TreeHarvest(客户端闭包:未解析种子→收割→新材料继续,一次发送) → RecipeBrowsers(EMI byOutput索引
        / JEI 全类目扫描+全量缓存) → ExternalRecipes(含 fluidInputs/chemicalInputs) → 服务端合并
查看器: client/gui/browser/ = RecipeBrowser接口 + RecipeBrowsers分派(EMI>JEI>Noop,
        holder内部类隔离类加载) + EmiBrowser/JeiBrowser/TreeHarvest/MaterialKinds(键空间
        描述符)；流体/化学品图标渲染走接口(renderFluid/renderChemical,查看器自家观感,
        手绘兜底)；屏幕集成在 gui/integration/(SmartTreeEmiPlugin/SmartTreeJeiPlugin/
        Ae2JeiBridgePlugin)，回调汇到 SmartTreeScreen 共用三方法
联动:   compat/AmCompatibility = Applied Mekanistics optional 桥(holder 隔离,
        化学品id+数量 → MekanismKey 的 GenericStack 直接进样板输入格)
```

## 关键设计决定（血泪换来的不变量，勿轻易推翻）

1. **机器行 = 同材料配方分组**（dedupeKey：材料+产物+数量）+ **EMI 分类工作台位并列**（并查本行**全部**类别，如熔炼+高炉，Mek 熔炉只登记在熔炼类别）。机器框**默认收起只显示选中/首台**，悬浮整行展开全部（每 3 个一行折行；宽+高真实布局推让、子树行偏移下移、500ms 宽限、禁浮层）：选择是**两段式（S-43）**：配方未选定时点机器图标或框空白都只发配方级选择（收拢到该组）；#sel 指向本行任一候选后才升级——再点机器图标发机器级选择（`NodeClicks.rowRecipeSelected` 判定）。收起态点击那一台机器 = 第一步选配方（与 S-43 自洽）。**单配方组例外**（`SmartNodeData.singleRecipeGroup` = 父节点带 recipeId）：没有配方可选——机器图标直接机器级选择、空白无事件。
2. **选择双层**：配方级（分支收拢）+ 机器级（`#sel` 第4列，`SelectRecipe.machineId`，协议 v4）。优先级：显式机器选择 > 唯一机器默认/配方级高亮。换配方自动清机器选择。
3. **"收"按钮 = 纯客户端视图折叠**：按配方层收起（物品偶数层/机器行奇数层 → 上限恒落奇数层），不发包不持久化、新树数据到达即复位。**历史上曾做成服务端 viewDepth 截断（持久化+金色截断态+会卡死在0），已整删——勿恢复**。
4. **全局记忆(SmartTreeMemory) = 唯一权威**（配方选择/机器选择/截断/样板展开/机器黑名单）；部件 NBT 字段只是处理器同步写入的镜像。**禁止恢复"播种"机制**（会把部件旧数据复活进记忆）。截断取消必须按记忆 toggle 结果整体设置两侧（防"取消要按两次"）。
5. **视口**：换目标（根物品变化）→ 重置+整树适配；同树更新 → 携带旧视口；拖拽**完全自由不钳制**（用户要求）。用户动作（选配方/选机器/截断/拉黑）触发的重发**不重定位**（`SmartTreeScreen.markUserAction`，各发包点调用）——收割级联标记会在服务端"全部已知不重发"后滞留 true，不区分来源会把每次点选误判成收割重发而拉回居中（用户实锤过的回归）。
6. 服务器配方索引全局缓存（按 RecipeManager/RegistryAccess 引用失效，数据包重载自动重建）。
7. **查看器二选一分派（client/gui/browser）**：EMI > JEI > Noop；`RecipeBrowsers` 的 holder 内部类隔离类加载（缺谁不加载谁的类，防 NoClassDefFoundError）。收割编排 `TreeHarvest` 与查看器无关、两实现**共享一份判定**（备份分支旧版有"物品行无摘要误判"缺陷，勿复活）。JEI 侧无 byOutput 索引 → 首次收割全类目扫描建"产出→配方"全量缓存，由 `RecipesUpdatedEvent` 失效（进世界//reload 重建；JEI reload 不换 runtime 实例，按实例失效不够）。外部配方 id 前缀 `jei/` 是历史命名，EMI 实现也在用，**勿改协议**。
8. **转化配方的流体环境 = AE2 一等流体材料（禁止水桶化）**：AEKey 空间里物品与流体平级，处理样板原生支持流体输入（GenericStack(AEFluidKey.of(fluid), 1000mB)，AE2 样板终端能直接显示/编码）。树协议第 15 列 `fluid` 标记该叶子（stack=空、label=流体id 仅作展示层门控），客户端按真实流体贴图+tint 渲染、tooltip 显示流体名；双击配方节点编码样板时 `PartPatternEditor` 追加流体输入槽。**水就是水流体，与水桶无关——任何"转桶形态/展开桶获取链"的方案都被用户明确否决过，勿再做**。收割的机器配方同样收流体输入（ExternalDef.fluidInputs "流体id 毫桶数"）→ 流体叶子 + 样板输入（如 Mek PRC 的 10mB 水）。
9. **机器配方的材料三分 + MaterialSpec 统一**：非物品材料一律用材料键 `MaterialSpec("键空间:id 数量")` 贯穿全链路（树协议第15列 material/渲染/tooltip/截断/样板编码/收割），键空间目前 fluid/chem。**新增材料类型的契约（三步，事件/协议/handler/记忆零改动）**：1) `MaterialSpec.KINDS` 登记键空间 + `toGenericStack()` 加编码分支（怎么进样板）；2) 客户端 `gui/browser/MaterialKinds` 注册一个描述符（标题/图标绘制/tooltip 附加行/harvestUpstream）；3) 若有生产配方源：收割侧实现 `RecipeBrowser.harvestChemicals` 对应逻辑发 `ChemicalRecipes`（载荷带 kind 列）。流体 → AEFluidKey；化学品需装 **Applied Mekanistics**（modid **`appmek`**，不是包名 mekae2）——它是 AE2 第三键空间（`MekanismKey extends AEKey`），`compat/AmCompatibility`（holder 隔离降级）构造 GenericStack。ATM10 气体进样板靠 AM，与查看器无关。
12. **画布/树 = 通用组件（client/gui/widget），与业务无关**：`CanvasComponent`（视口状态+拖拽输入机+滚轮缩放+点击仲裁，平移零钳制）+ `TreeGraph<T>`（深度序列→父子树→保留带布局→绘制/命中/悬停/行内选项展开动画/双击窗口）。业务注入两接口：`Presenter<T>`（图标/文字/颜色/角标/选项/tooltip/paint 自绘/nodeId/doubleClickCapable）+ `Listener<T>`（左/右/中/双击四手势回调，机器图标点选并入左键 option 参数）。widget 包**零 ae2intelligence 业务 import**（只有 MC/owo），业务适配在 `SmartNodeData`（视图模型+身份键 key+NodeKind）/`SmartTreePresenter`/`NodeClicks`。改组件时不得反向 import 业务；改业务呈现只动 Presenter/Listener。
13. **身份键 + 手势资格 + 合成 id 三个单一权威（防散改漂移）**：`SmartNodeData.key`（TreeEntries 组装时一次算好：物品=物品 id、材料=`spec.truncationKey()`）——截断/选择/解锁/拉黑/双击身份全部消费它，**禁止再在事件代码里重推**；`NodeGestures`（blacklistable/doubleClickCapable/branchSelectable）——点击行为与 tooltip 提示必须共用（历史上 tooltip 双击提示条件与实际资格漂移过）；`ChemRecipeIds`（`ae2intelligence:chem/<hash>` 方案，解析器构建/编辑器反查/客户端嗅探三处共用）。**双击身份 nodeId 对化学品配方机器行 = key+"#"+recipeId**（机器行图标物品相同，不拼配方 id 会误判同节点）。
14. **材料键 = 自描述前缀形态（v7 起）**：`MaterialSpec.truncationKey()` 返回 `"键空间:id"`（如 `chem:mekanism:hydrogen`，≥2 冒号）；物品 id 恒单冒号——服务端凭形态路由物品/材料通道（`MaterialSpec.isMaterialKey`，`ToggleTruncation` 已去 boolean、`handleSelectRecipe`/`applyMemory` 不再注册表嗅探），材料 id 撞物品 id 不会误路由。旧存档未加前缀的化学品截断/选择键按"既非材料键也非注册物品"**一次性作废**（有意为之）。材料配方暂存 = `part.materialRecipes`（键空间→材料键两级分组），`materialNode` 按 `spec.kind()` 查表上溯。
15. **机器黑名单（SPEC S-20，协议 v8）**：交互 = 悬停机器图标中键（`ToggleMachineBlacklist`，键 = 配方 id 或工作台位物品 id）；过滤层三处——服务端 `eligibleCandidates`（整组拉黑 = 配方组消失）+ `materialNode` 化学品机器行 + 客户端 `appendWorkstations`；存储 = 记忆 `machine_blacklist`（#mbl 头行下发）；移除 = 黑名单弹窗 toggle；拉黑**不清**选择记忆（选择回退配方级高亮）。
10. **SmartTreeScreen 必须是容器屏**（`BaseOwoHandledScreen<FlowLayout, SmartTreeDummyMenu>` + 空菜单）：EMI 1.1.24 NeoForge 的侧边栏初始化/渲染/输入全部硬编码只认 `AbstractContainerScreen`（ScreenMixin/ContainerScreenEvent/MouseMixin 都有 instanceof 检查，bounds provider 注册了也白搭——非容器屏 addWidgets 根本不会被调）。（历史坑：基类内部类 `SlotComponent` 曾遮蔽同包的 ours 逼出全限定引用——已改名为 `ItemSlot` 根治。）
16. **函数折叠（S-42，定义组独立于主树）**：同类型物品的子树从主树上摘下（`detachDefinitions` 收尾：定义 fn="d" 作为独立根排在主树后，协议里同为 depth 0 行，客户端多根还原），主树上全部出现（含首次位置）都是引用节点（fn="r"，品红色、无文字标注，左键视口跳转定义、不发包——视口中心对准定义框整个子树包围盒中心，且定义框呼吸灯高亮 3 秒（正弦脉动边框，重建按 nodeId 重绑）。判定源 = `doResolve` 的 expandedOnce（物品）/ `materialNode` 的 expandedMaterials（材料，自描述键）——两通道对称，化学品链（氢气/硫酸）与有配方的流体（热力膨胀熔融末影等——`EmiBrowser.harvestChemicals` 对非化学品键做流体注册表反查）同样折叠；查无配方的流体收割不到自然保持终端叶子。祖先路径重复仍按环处理（visiting 优先）。引用节点不参与选择/拉黑/双击/收割（TreeHarvest 形态1 跳过 fn="r"）。树协议第 16 列 fn；`resolve` 返回 `Result(root, definitions)`。
11. **化学品链上溯 + 材料选择同构**（用户验收"Mek 配方完美兼容"）：材料叶子不是终端——`TreeHarvest` 发现未展开的材料叶子（`MaterialKinds.of(kind).harvestUpstream()` 门控）→ `RecipeBrowser.harvestChemicals`（EMI 经索引反查 EmiStack + getRecipesByOutput；**JEI 暂为空实现**）→ C2S `ChemicalRecipes`（载荷带 kind 列，定义记录 = crafting/`MaterialRecipeDef`）→ `part.materialRecipes`（键空间→材料键两级分组）暂存 → 解析器 `materialNode` 按 `spec.kind()` 查表展开为 材料节点+机器行+材料（物品走 doResolve 正常递归、材料递归带 visitingMaterials 环守卫）。铀链实例：铀晶体→结晶器→纯净浆液→洗矿机(水+脏浆液)→溶解室→铀矿石。材料节点/机器行与物品**同构**：右键截断（同一记忆集合）、左键选择收拢（`materialSelections`，#sel 同格式下发）、selectionLocked 点击解锁、单配方/已选节点带 recipeId 可双击编辑（输出=化学品 GenericStack 经 `toGenericStack`，需 AM；配方行 id `ae2intelligence:chem/<hash>`）。

## 已知坑（查过/踩过）

- **图标渲染几何定稿（SPEC S-44，2026-09 血泪定稿）**：图标尺寸量化整像素（round(16×zoom')，zoom'=max(zoom,0.6) 下限）、**原点 MUST 整数像素对齐**——浮点居中的 0.5 偏移在整倍缩放档（16×zoom 为整数）下 NEAREST 采样恰好丢最右/最下像素行（用户实锤"16 的倍数档都有右下缝"）；材料自绘（流体/化学品）紧框 iconPx+1 贴满、物品/机器宽松帧 iconPx+3（方块 3D 模型 GUI 渲染超出四边形 1~2px，紧框会溢出——分开治）。**历史死案勿复活**：覆盖式过盈裁贴图（用户否决"丑"）、流体手绘替代 EMI 渲染器（否决"太丑"）、滚轮锁 1/8 档（整倍档恰是丢边重灾区）、图标 scissor 裁剪（窗口坐标≠组件 pose 坐标曾整体错位，最终方案不用）。诊断经验：GUI 渲染问题让用户 F2 截图到 run/screenshots/ 自己读像素（聊天裁剪图信息量不足），一次复现一次收敛；改视觉必须让用户重启后再验（latest.log 会证明进程是否换过——曾连续三轮修复从未进过游戏）。
- **Mekanism 配方 getIngredients() 提不出材料**（空材料方法行）→ 收割种子 2026-09-10 起为**物品侧全覆盖**（树上每个物品节点都收割）：历史"三形态"判定（无配方叶子/方法行空材料/crafting-only）只覆盖未解析物品，**已由原版机器配方解析的物品永远不触发收割**——EMI 里的替代机器进不来（实锤：AE2 印刷电路板有压印配方即"已解析"，ExtendedAE 电路切片器的配方收割不到）。全覆盖安全性：服务端稳定键 + candidates() 同材料去重挡住重复（机器行不双份），客户端 `TreeHarvest.KNOWN_ITEMS` 防每次交互整树重发（RecipesUpdatedEvent 清空），物品预算 200 跨树更新渐进覆盖。化学品侧维持"未展开材料叶子"判定。**hasReal 必须三类材料一起判**（物品/流体/化学品任一非空即"真"）：化学结晶器只有浆液输入零物品，只看物品会让原版空候选挤掉带浆液的外部候选。
- **收割合并去重必须用稳定键——物品侧 externalKey 与材料侧 materialKey 双双在案**（物品id/化学品键×数量排序×类别×流体/化学品清单）：`ExternalRecipe`/`MaterialRecipeDef` 都是含 ItemStack 列表的 record，ItemStack 的 equals 不可靠——record 相等去重会把同样的收割每轮当新条目反复合并。**材料侧曾漏用 equals 去重（2026-09 实锤）：同样 18/34 条每轮都判"新增"→ 无限"收割→重发→收割"乒乓（每 15ms 一圈），客户端渲染线程被吃死、开树即冻结**。合并端按稳定键压缩既有列表（清历史重复），解析器 materialNode 按内容哈希 id 再兜底一道。任何新收割载荷 MUST 复用这两个键函数。**hashCode 同罪（2026-09 实锤）**：ItemStack 不覆写实例 hashCode（身份哈希参与 record 哈希）——化学品配方 id 曾用 `def.hashCode()`，部件 NBT 重载/重启后实例全换 → id 全变 → 记忆里的材料配方选择集体失配（收拢成空分支 + 双击发旧 id 查不到配方静默不开界面）。chem id 现走 `ChemRecipeIds.of(def)` = `MaterialRecipeDef.stableKey()` 内容哈希（跨会话恒等），解析器另有失配自愈（选择的 id 匹配不到当前配方 = 按未选择全展开，不收拢成空）。
- **收割 = 客户端不动点闭包（勿恢复轮次级联）**：`TreeHarvest` 从树的未解析集合出发，收割 → 从收割结果发现新材料（输入物品/化学品输入）→ 继续收割，visited 去重 + 内容预算封顶（外部配方 240/物品 64/材料配方 200），一次性发送、服务端一轮合并重发即收敛。历史教训：逐轮级联每轮只向下暴露 2 层（要等服务器重发树才"看见"下一层），轮次上限会把深树掐死在半路（铜链 15 层卡在第 4 棵树），且轮数按根物品记账会被选择/截断交互烧光——整个机制已删。另外**形态2 必须跳过化学品配方行**（`ChemRecipeIds.is`）：其输入是流体/化学品叶子不进物品摘要（空摘要是正常形态），父行又是材料节点，深度回溯会收割到无关物品。
- **节点预算必须计入所有节点类型**（实锤爆炸：材料节点/化学品机器行从未计入 NODE_BUDGET，纯化学品链"材料→机器行→材料…"不含物品节点就永远不触发预算；闭包收割一次性合并大量化学品配方后递归分支爆炸到 114536 行，客户端布局冻结）。现在 `materialNode` 自身+每条化学品机器行都 `nodeCount++`，预算 240→2000；客户端 `SmartTreeScreen.MAX_TREE_ROWS=10000` 是最后防线（超限拒绝重建保住画面，日志定位服务端预算失效）。
- **闭包预算必须逐条检查 + 发送前按实测字节分块**：一批 16 个收割目标能带回几十条配方（一个化学品由多台机器生产），只在批次间检查预算会瞬间冲破载荷列表上限，编码失败直接踢连接（实锤：123 条 > smart_tree_chemical 上限 64，开树即踢）。`TreeHarvest.chunkByBytes` 用暂存 `RegistryFriendlyByteBuf`（3 参构造，2 参已弃用）逐条实测编码字节数，按"条数上限 + 30000 字节"双重约束分块发送。
- **机器槽按图标物品去重**（`TreeEntries.machineSlots` 的 slotByIcon）：同一条配方被查看器登记在多个分类下时，收割稳定键含 category → 多条候选 → 多个机器引用，图标相同对玩家就是同一台机器（用户实锤"两个工作台"）。保留首个引用，被并掉的带选中态则转移。**禁止按配方内容在服务端去重外部候选**——熔炼+高炉同材料同产物是两台机器，内容去重会丢。
- **选择锁定语义**：左键锁定节点 = 恢复全分支（物品/材料同构，材料键=自描述材料键）。用户曾被自己早前点击留下的"锁在合成配方"状态卡住（树只显示合成分支、以为粉碎机配方丢了）——排查"配方不显示"先想到 stale selection。
- **双击编辑链路最终形态**：任何物品节点（hub/样板覆盖/根节点都行——未带配方 id 时服务端按"选择记忆 > 首条收割配方 > 原版非合成兜底"解析）；带配方的材料节点（化学品单配方/已选分支）；化学品配方机器行（`ChemRecipeIds.is` 路由）。**合成配方一律拒绝**（样板由批量生成负责）——生物燃料双击没反应 = 它的唯一已选配方是合成台配方，不是 bug。双击判定不限定按键（历史行为：快速连点两次任意键也触发）；双击资格 = `NodeGestures.doubleClickCapable`（tooltip 提示同一份）。
- **StreamCodec.composite 最多 6 个字段**：7 字段的载荷（如 ChemicalRecipeDef）必须手写 StreamCodec（decode/encode 逐字段），别硬套 composite。
- **"是物品还是树还是样板"先问清**：用户说"两个一样的物品分开了"实际指处理样板输入格未合并（同类物品合并数量叠加，`PartPatternEditor.fillFromExternalDef`）；"为什么不能截断"指树节点。排查前先确认用户看的是哪个界面。
- EMI 中文类别名反直觉：smelting=**烧炼**、blasting=**冶炼**。世界交互类别图标=草方块（`category.icon instanceof EmiStack` 兜底，仅 EMI；JEI 分类图标是 IDrawable 提不出 ItemStack，icon=null 走静态兜底）。
- **纯 JEI 生态限制与桥接补丁**：AE2 本体只带 EMI 插件 → 纯 JEI 环境其配方分类不可见。第三方桥 **AE2 JEI Integration**（modid `ae2jeiintegration`，JEI 作者 mezz 参与维护）补 AE2 本体；**FTB JEI Extras**（modid `ftbjeiextras`，ExtendedAE 作者指路的官方方案）补 ExtendedAE/AdvancedAE——两者分类 uid 都与 RECIPE_TYPE 同构，我们的树查询/收割直接点亮；两个都在 dev 联调的 jei 模式运行时里。都没装时由本模组 `Ae2JeiBridgePlugin`（client/gui）补压印/充电/水晶转化三类。关键点：(1) 分类 uid **必须**用 RECIPE_TYPE id 且走 `RecipeType.createFromVanilla`（equals 比 uid+recipeClass——与附属同构才能把催化剂跨插件挂到它的分类上）；(2) JEI 19 **不会**自动收集 Recipe 子类分类的配方，必须 `registerRecipes` 从客户端 RecipeManager 手动喂（主菜单 Connection 为空跳过，进世界 JEI reload 再回调）；(3) JEI reload 不换 runtime 实例 → JeiBrowser 收割缓存由 `RecipesUpdatedEvent`→`invalidateCaches()` 失效；(4) 无论谁提供分类，桥都把 **ExtendedAE 扩展压印器/充能器**（`extendedae:ex_inscriber/ex_charger`，注册表探测）挂为压印/充电类别工作台位——ExtendedAE 只有 EMI 插件，JEI 侧没人登记（EMI 模式下它登记为 AE2 工作台位）。图标丢失另有**通用兜底**：`Candidate.methodInfo` 的"类型 id 同名物品" + JeiBrowser 的 `CATEGORY_ICON_FALLBACK`（ae2:transform→充能水晶，对齐 EMI 类别图标行为）——改这几处时勿删兜底。
- `ae2:inscriber` 配方 **middle 键必填**（top/bottom 可选）；mode "press" 消耗全部材料。
- 树字符串 >32767 会踢连接 → `sendTreeData` 按 30000 分块，`SmartTreeScreenHooks` 组装。
- 外部配方合成 id = `ae2intelligence:jei/<hash>`（`RecipeSource.EXTERNAL_NAMESPACE`）；与原版候选同材料的重复外部条目在 `candidates()` 去重（防机器行双份）。
- Git Bash heredoc 里 `\\n` 会被吞成真换行 → 多行替换**用脚本文件**（Write 一个 .py 再执行），别 heredoc（本会话又踩：python replace MISS 无告警，看起来像"改了"其实没改）。
- **Mekanism 10.5+ 化学品 API 已去泛型**（`ChemicalStack`/`Chemical` 不带类型参数，写 `<>` 编译报"不带有参数"）；统一注册表 `MekanismAPI.CHEMICAL_REGISTRY`（DefaultedRegistry，查空回空化学品，用 `stack.isEmpty()` 判）。
- 流体/化学品图标的 vanilla `GuiGraphics.blit(sprite, tint)` 在 owo 管线内**不显示**（fill 正常）——所以流体/化学品渲染一律先走查看器渲染器（EmiStack.render / JEI 材料渲染器，pose push+scale 16px 基准），手绘只做兜底且必须先铺 tint 色块保底可见。
- 调试方法论：加定点 LOGGER → 用户复现一次 → 读 `run/logs/latest.log`。存档状态直接 python 解析 `run/saves/*/data/ae2intelligence_smart_tree_memory.dat`（gzip NBT）。**用户规则：未经允许禁止截屏，画面情况只询问用户；不许用 sleep+轮询日志的方式干等（用户等不起）——要用户操作/要读日志就直接说，用户回话后立刻查**。

## 状态与下一步

- **已完成**：树解析/序列化/网络分块、机器分组+工作台位+选择记忆、收起按钮视图折叠、机器行折叠推让动画、收割判定修复、神经处理器（贴图+压印配方：上逻辑/中红石/下计算）+终端升级配方、索引缓存、**EMI/JEI 双查看器**（browser 抽象层 + JEI 复活 + 收割缓存 + 前置二选一强制检查）、**EMI 侧边栏**（容器屏迁移）、**流体材料全链路**、**化学品叶子 + Applied Mekanistics 联动 + 化学品链上溯**（铀晶体全链验收"Mek 配方完美兼容"）、**材料选择/截断/双击与物品同构**（氢气多配方选择+化学品配方行双击编辑）、**JEI 侧化学品/流体上溯收割**（2026-09-09 补齐：全类目扫描时对输出槽的流体/化学品顺手建"材料键→配方"缓存，harvestChemicals 查表，与 EMI 对等——**待 JEI 模式游戏内验收**）、**crafting-only 物品收割** + **收割稳定键去重** + **样板填充同类合并数量叠加**、**画布/树通用组件拆分**（widget 包 CanvasComponent+TreeGraph\<T\>+Presenter/Listener，2026-09-08 重构，提交 06c6563/bf139a2）、**类型分派收敛**（SmartNodeData.key/NodeGestures/MaterialKinds/ChemRecipeIds 单一权威 + 协议 v7 自描述材料键——新增材料类型三步契约成立，**待游戏内验收**）。
- **待做**：重构后游戏内验收（见下方清单）；JEI 的 `-PdevBrowser=none` 报错屏验证；阶段 C **批量编码样板**（核心下一块：从树生成样板——材料配方行也该能编码，AM 在场时化学品输出直接进样板；EMI BOM 的 `divisor` 批次数学可参考）；配方书解锁 advancement（可选）。
- 常见验收：`/reload` 后树反映新配方（收割缓存随 RecipesUpdatedEvent 重建）；跨终端选择/截断共享；查看器未就绪时收割/查询走静态兜底；转化配方流体本体叶子 + 双击样板含流体输入；Mek 配方（基片/铀晶体/生物燃料）树含流体+化学品+机器全分支（crafting-only 物品的机器行在解锁选择后可见），装 AM 后双击样板含气体/浆液；**收割日志无"新增N条"反复重复合并**（稳定键去重后应每内容只新增一次）。
- **重构验收清单（2026-09-08，用户操作）**：右键物品截断/样板节点展开收起/材料节点同语义截断；中键与 Shift+左键拉黑（仅物品节点）；左键分支选用/机器图标点选/锁定解锁（含机器行悬浮展开+推让动画+500ms 宽限）；双击样板编辑（物品/材料节点/化学品配方行，合成配方拒绝）；视口三行为（换目标重置+整树适配/同树更新携带/拖拽零钳制+滚轮缩放）；"收"按钮奇偶层折叠；收割与 /reload；流体/化学品渲染与 tooltip（数量行/可编码性）；旧化学品截断/选择记忆作废一次后重新设置可正常生效。
