# AE2 Intelligence — 开发记忆（新会话先读本文件，避免重读代码/历史）

> 目标：给新会话最小上下文。按主题速查，细节再看源码（全部类/方法都有中文 javadoc）。

## 项目与环境

- AE2 附属：**智能样板编码终端**（可放线缆部件），右键开纯客户端合成树界面，展示目标物品全部配方分支。
- NeoForge **1.21.1** / Java 21 / AE2 19.2.17 / owo-lib UI / **EMI 必装**（mods.toml required CLIENT）。
- dev 运行时（localRuntime，不进产物）：Mekanism、ExtendedAE+Glodium、EMI。JEI 方案完整留档分支 `backup/pre-emi-jei`。
- 命令：`./gradlew compileJava`（验证编译）；`runClient` 测游戏。**gradle 不转发 stdin**——无头验证用临时 ServerStartedEvent dump，用完删。

## 架构数据流（一屏）

```
服务端: RecipeSource(候选溯源:原版索引缓存+EMI外部配方) → RecipeTreeResolver(递归展开)
        → TreeData(14列分号行格式 + #bl/#sel头行) --S2C 分块30K--> 客户端
客户端: SmartTreeScreenHooks(组装) → SmartTreeScreen(壳) → TreeEntries(行→条目+EMI增强)
        → TreeLayout(两遍保留带) → TreeGraphComponent(绘制/命中/折叠/动画)
交互:   NodeClicks(点击语义) --C2S(部件pos定位)--> SmartTreeHandlers → 重解析重发
收割:   树到达 → EmiRecipeHarvester(未解析物品→EMI byOutput索引) → ExternalRecipes → 服务端合并
```

## 关键设计决定（血泪换来的不变量，勿轻易推翻）

1. **机器行 = 同材料配方分组**（dedupeKey：材料+产物+数量）+ **EMI 分类工作台位并列**（并查本行**全部**类别，如熔炼+高炉，Mek 熔炉只登记在熔炼类别）。默认只显示**选中的那台**机器，悬浮展开：**真实布局推让**（邻居推开）+ 指数缓动 + 500ms 离开宽限，禁用浮层遮挡。
2. **选择双层**：配方级（分支收拢）+ 机器级（`#sel` 第4列，`SelectRecipe.machineId`，协议 v4）。优先级：显式机器选择 > 唯一机器默认/配方级高亮。换配方自动清机器选择。
3. **"收"按钮 = 纯客户端视图折叠**：按配方层收起（物品偶数层/机器行奇数层 → 上限恒落奇数层），不发包不持久化、新树数据到达即复位。**历史上曾做成服务端 viewDepth 截断（持久化+金色截断态+会卡死在0），已整删——勿恢复**。
4. **全局记忆(SmartTreeMemory) = 唯一权威**；部件 NBT 字段只是处理器同步写入的镜像。**禁止恢复"播种"机制**（会把部件旧数据复活进记忆）。截断取消必须按记忆 toggle 结果整体设置两侧（防"取消要按两次"）。
5. **视口**：换目标（根物品变化）→ 重置+整树适配；同树更新 → 携带旧视口；拖拽**完全自由不钳制**（用户要求）。
6. 服务器配方索引全局缓存（按 RecipeManager/RegistryAccess 引用失效，数据包重载自动重建）。

## 已知坑（查过/踩过）

- **Mekanism 配方 getIngredients() 提不出材料**（空材料方法行）→ 依赖收割判定覆盖"hub+空材料方法行"形态，EMI 收割回带材料的同款配方替换（hasReal 淘汰空候选）。改收割判定时**必须**保留此形态覆盖。
- EMI 中文类别名反直觉：smelting=**烧炼**、blasting=**冶炼**。世界交互类别图标=草方块（`category.icon instanceof EmiStack` 兜底）。
- `ae2:inscriber` 配方 **middle 键必填**（top/bottom 可选）；mode "press" 消耗全部材料。
- 树字符串 >32767 会踢连接 → `sendTreeData` 按 30000 分块，`SmartTreeScreenHooks` 组装。
- 外部配方合成 id = `ae2intelligence:jei/<hash>`（`RecipeSource.EXTERNAL_NAMESPACE`）；与原版候选同材料的重复外部条目在 `candidates()` 去重（防机器行双份）。
- Git Bash heredoc 里 `\\n` 会被吞成真换行 → 多行替换**用脚本文件**（Write 一个 .py 再执行），别 heredoc。
- 调试方法论：加定点 LOGGER → 用户复现一次 → 读 `run/logs/latest.log`。存档状态直接 python 解析 `run/saves/*/data/ae2intelligence_smart_tree_memory.dat`（gzip NBT）。

## 状态与下一步

- **已完成**：树解析/序列化/网络分块、EMI 迁移全套（收割/查询/屏幕集成/流体）、机器分组+工作台位+选择记忆、收起按钮视图折叠、机器行折叠推让动画、收割判定修复、神经处理器（贴图+压印配方：上逻辑/中红石/下计算）+终端升级配方、索引缓存。
- **待做**：阶段 C **批量编码样板**（核心下一块：从树生成样板；EMI BOM 的 `divisor` 批次数学 `ceil(amount/divisor)` 逐层传播可参考，催化剂不放大；可用 ME 存储清单做"网络已有量/缺口"进度）；配方书解锁 advancement（可选）。
- 常见验收：`/reload` 后树反映新配方；跨终端选择/截断共享；EMI 未就绪时收割/查询/水渲染走兜底。
