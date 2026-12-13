# AE2 Intelligence — 开发记忆（新会话先读本文件，避免重读代码/历史）

> 目标：给新会话最小上下文。按主题速查，细节再看源码（全部类/方法都有中文 javadoc）。
> **规范**：树的行为/协议/交互规则以 `TREE_SPEC.md` 为单一权威（SPEC S-n 引用）——改行为先改规范。

## 项目与环境

- **许可证：MIT**（2026-09-11 定稿；生态惯例+整合包零摩擦）。`LICENSE` + `THIRD-PARTY-NOTICES.md`
  （无线终端贴图像素级衍生自 AE2 MIT 素材/locate.png 为 MDI Apache-2.0——衍生 MIT 素材须保留原声明，
  新增第三方素材时更新该文件）；`gradle.properties mod_license=MIT`（进 mods.toml）。发布平台：
  Modrinth 需开 AI 内容披露标签（2026-08 新规），项目页禁 AI 生成图；CurseForge 无 AI 专项限制。

- AE2 附属：**智能样板编码终端**（可放线缆部件），右键开纯客户端合成树界面，展示目标物品全部配方分支。
- NeoForge **1.21.1** / Java 21 / AE2 19.2.17 / owo-lib UI / **配方查看器二选一：EMI（优先）或 JEI**（mods.toml 双 optional + 模组构造期强制检查报错——NeoForge 依赖声明无"或"语法，见 `AE2Intelligence` 构造器；都装走 EMI）。
- dev 运行时（localRuntime，不进产物）：Mekanism、**Applied Mekanistics**、ExtendedAE+Glodium、AdvancedAE+GeckoLib（2026-09-13 加入兼容性联调：验证融合自动检测/树收割/批量编码对它生效） + 查看器（默认 EMI；`-PdevBrowser=jei` 换 JEI-only、`-PdevBrowser=none` 验证前置报错屏）。JEI 走 CurseMaven 文件 id（Modrinth maven 会解析到 Fabric 版）。Mekanism/AM 另有 compileOnly（联动 API 用）。
- 命令：`./gradlew compileJava`（验证编译）；`runClient` 测游戏；`build` 出生产包。
  **游戏内交互实测由小圆做**（2026-12-13 原话"不需要你帮我操作 我自己会测试"——我为了验证界面修复自己启动
  客户端进了她的测试世界、抢前台准备点界面）：改完把改动和验证步骤交给她，我这边验到编译+单元测试为止，
  NEVER 自己 runClient 进 `run/saves` 的世界去点界面（她的客户端和 300英雄都可能开着）。`./gradlew test` 会
  让 MC 日志在仓库根生成 `logs/`（已 gitignore；其中 `logs/latest.log`、`logs/debug.log` 是早先误提交的 0 字节
  跟踪文件——清理 `logs/` 时勿连带删除，2026-12-13 删过一次已还原）。
  **mods.toml 版本范围与工具链解耦（2026-09-14 生产实锤）**：NeoForge 声明用独立的
  `neo_version_range=[21.1.0,)`，NEVER 把 `${neo_version}`（dev 工具链 21.1.249）直接当范围——
  会把用户环境的旧补丁版（如 21.1.221）拒之门外。**gradle 不转发 stdin**——无头验证用临时 ServerStartedEvent dump，用完删。
  **依赖仓库走本地代理（2026-12-13 实锤）**：maven.neoforged.net 国内直连超时（github 同挂=梯子没开），而
  ModDevGradle 的 `neoForgeConfigOnly` 配置每次配置期要拉 `neoforge-21.1.249-moddev-config.json`（不进 modules-2
  缓存，--offline 也兜不住"No cached version available"）；配置缓存条目一旦被丢弃（序列化错误/daemon 不兼容）
  就触发重解析→联网失败→runClient 挂"Connection timed out"、IDEA 里 Gradle 同步失败连带模块 classpath 破损
  报**"没有 net.neoforged.devlaunch.Main"**（该类是 ModDevGradle init-script 现场编译的启动器，同步坏了模块里就没有）。
  修=gradle.properties 顶部 `systemProp.http(s).proxyHost/Port=127.0.0.1:10808`（本机 http 代理端口，探测
  7890/7897/10809/1080/10808 后命中 10808；只影响 Gradle daemon 的依赖下载，devlaunch 起的游戏子进程不带代理）
  + `./gradlew --stop` 重启 daemon 生效。换代理端口时改这里；bmclapi 镜像
  （https://bmclapi2.bangbang93.com/maven）是断网备胎。

## 架构数据流（一屏）

```
服务端: RecipeSource(候选溯源:原版索引缓存+查看器外部配方) → RecipeTreeResolver(统一遍历引擎 resolveSubject:
        物品/材料同一条策略链,见关键设计决定 21;**顶级目标=目标键**——部件字段 targetKey 字符串
        (物品 id 单冒号/自描述材料键 ≥2 冒号,流体+化学品可作顶级目标 2026-10-23/25 用户定稿
        "液体/化学品可作顶级合成物品":SetTarget 载荷同键空间+畸形键忽略,resolver 入口按 isMaterialKey
         路由材料主体与嵌套材料同构,EMI 拖物品/FluidEmiStack/ChemicalEmiStack 三类→目标格
         (JEI 19 无流体/化学品原料类型只能拖物品),检查卡/换目标视口重置均按根键
         (材料根 stack 恒空,按物品判全是 minecraft:air 会漏重置),旧存档物品 id 直接兼容;
         **材料配方收割闭包把化学品+流体输入都并入队列**——流体输入曾漏队,盐水(锂蒸发配方的
         输入)要等下一棵树挂出叶子才被发现,慢一整轮 2026-10-25 用户实锤"盐水没看到处理机器";
         目标格投放判定 ±8px 容差,18px 裸判定松手点极易脱靶且无任何反馈(同日实锤日志零 SetTarget))
        → TreeData(17列分号行格式[第17列branchGroups配方组数,S-53书签竖条] + #bl/#sel头行) --S2C 分块30K--> 客户端
客户端: gui/SmartTreeScreenHooks(组装) → gui/SmartTreeScreen(壳) → gui/tree/TreeEntries
        (行→SmartNodeData+身份键key+NodeKind+查看器增强) → widget/CanvasComponent(画布:
        视口/拖拽/缩放/点击仲裁) + widget/TreeGraph<T>(通用树:布局/绘制/命中/悬停/
        行内选项展开动画/重建布局滑移动画(relayout按nodeId记旧位置——按数据实例身份记
        在换实例重建时永远接不上;setData恒animate)/双击窗口/组块框Presenter.groupTitle
        ——同组连续根并排为块,块垂直堆叠,框+顶题;无分组的图走原布局零影响)——呈现经
        gui/tree/SmartTreePresenter(Presenter)、事件经 gui/tree/NodeClicks(Listener)注入
交互:   树组件回调 → gui/tree/NodeClicks(点击语义, 全部用 SmartNodeData.key)
        --C2S(TerminalAnchor 锚定位:有线=部件pos/无线=按玩家会话)--> network/SmartTreeHandlers(自描述键路由) → 重解析重发
收割:   树到达 → TreeHarvest(客户端闭包:未解析种子→收割→新材料继续,一次发送) → RecipeBrowsers(EMI byOutput索引
        / JEI 全类目扫描+全量缓存) → ExternalRecipes(含 fluidInputs/chemicalInputs) → 服务端合并
查看器: client/gui/browser/ = RecipeBrowser接口 + RecipeBrowsers分派(EMI>JEI>Noop,
        holder内部类隔离类加载) + EmiBrowser/JeiBrowser/TreeHarvest/MaterialKinds(键空间
        描述符)；流体图标渲染走接口(renderFluid,查看器自家观感,手绘兜底),化学品图标/取名走
        AE2键渲染注册表(AEKeyRendering.drawInGui/getDisplayName,AmCompatibility.chemicalKey注册表反查
        MekanismKey,紫块兜底——任何已注册化学品天然可见,与查看器收割索引无关)；屏幕集成在 gui/integration/(SmartTreeEmiPlugin/SmartTreeJeiPlugin/
        Ae2JeiBridgePlugin)，回调汇到 SmartTreeScreen 共用三方法
联动:   compat/MegaCompatibility = MEGA Cells(大宗存储) optional 桥(2026-10-22 用户定稿'兼容一下mega',compileOnly maven.modrinth:mega——注意 slug 是 mega 不是 megacells): 大宗压缩(锭/粒/块互转)是 MEGA 的运行时服务(CompressionService 扫原版9x合成表攒链,大宗元件自动换算)——无配方对象、无查看器插件,原版索引/收割两通道结构上不可见;联动呈现=TreeEntries.appendMegaBulkMachine: 产物为压缩链非基础档(红石块等)且材料摘要 contains 低档位来源物品的配方行并入'大宗存储元件'机器位(公开静态 API CompressionService.getChain 查询,链有客户端同步副本两端同径;holder 隔离缺库恒空;图标去重+机器黑名单过滤;合成样板投放不看机器清单,选它作机器语义无害);**链感知网络总量 chainAwareTotal(2026-12-01 用户实锤大宗误判后补)**: 大宗元件上报网络的各形态量是 initStacks 的**余数分配**(铁锭展示量恒<9 而真实存量全在高档形态,各形态都可全额取出)——杂物元件的单键读数会把铁锭/铁粒误判成零散、经 IO 端口整批导进元件;修=networkTotal 对链上物品按其单位换算整条链展示量之和(Σ 展示量×unitFactor÷what 倍率,CompressionChain.unitFactor=相对基础档倍率),被动/IO 两搬入/搬出毕业/existsElsewhere 全部经 networkTotal 自动获得链感知,误收存量经端口清空方向自动毕业腾回;链结构 CHAINS 常驻缓存(负缓存同驻,免每次 getChain+逐档 ItemStack 拷贝);无 MEGA 恒等单键值。AmCompatibility = Applied Mekanistics optional 桥(holder 隔离,
        化学品id+数量 → MekanismKey 的 GenericStack 直接进样板输入格)
批量编码: parts/PatternBatchEncoder(阶段C)：客户端 SmartTreeScreen.onBatchEncode 按当前树行组计划
        (闸门:多配方 hub 未选分支=未指定配方→拒绝整个批量并列名提示,先左键点选——用户定稿)
        (TreeEntries 重建全树种子——不收"收"折叠影响;跳过材料/引用fn="r"/截断/环[绿节点不筛,服务端裁决covered/缓存两级——2026-10-18缓存样板变绿],
        定义组照收;配方=节点选定或首分支,机器清单=机器行全部槽位图标(选中/首选排首位,2026-10-18定稿'没有首选机器时自动放入列表里其它机器'——Entry.machineItemIds按序匹配,单提示版本在网络没那台机器时错落缓存)) → C2S BatchEncodePatterns
        (128条/包) → 服务端:craftables判重(与绿节点同口径)→编码(合成:encodeCraftingPattern
        shaped按宽高重排3x3稀疏格;处理:材料合并+流体环境 encodeProcessingPattern,收割配方按
        稳定id反查)→[2026-10-18用户定稿'不足以生成全部样板时拒绝生成并提示':服务端预检 blanksNeeded(逐条按跳过条件数,缓存命中不耗空白扣除) > countBlanks(ME模拟可提取+背包持有,与消耗同源同口径)→整批拒绝红色提示'需N现有M'零编码,执行期竞态仍回落逐条跳过]→耗空白样板(ME网络存储优先extract,背包兜底)→投放(**合成→只进贴ICraftingMachine的供应器**
        [PatternContainer同契约容器,含扩展样板供应器等附属供应器;2026-10-18用户定稿"只能进样板供应器类型的"——**NEVER进分子装配室自带样板槽**,
        AE2源码实证三宗罪:装配室只实现ICraftingMachine不是ICraftingProvider槽内样板网络不可见[不绿点/判重不命中,再跑批量会重复编码]+
        acceptsPlans()=槽空[槽里一旦有样板相邻供应器永远推不了工单给它,装配室被锁死]+它只认手动/漏斗喂3x3格;历史死案勿复活]
        →样板缓存;处理→贴机器供应器[方块扫6邻/部件取正面,方块物品==机器提示]→样板缓存——槽满/无匹配供应器一律进缓存[缓存满自动扩页,2026-10-19用户定稿'没有缓存器则禁止生成样板,NEVER落背包'——网络无缓存器整批拒绝红色提示,报告/去向明细背包类目删除],NEVER乱塞不匹配的供应器;生成前查缓存按产物物品判重(产物→槽位索引):命中且网络里有对应机器(贴机器供应器有空位)→从缓存取出按正常投放链部署(tryPlaceCrafting/tryPlaceProcessing 无兜底版——失败留在缓存NEVER掉背包,统计"缓存取用N条"并计入去向明细);网络无对应机器→留在缓存跳过("缓存已有N条")
        →聊天栏统计→重发树
无线终端: item/WirelessSmartTerminalItem(编码)/item/WirelessSmartAccessTerminalItem(管理,2026-09-12)
        extends ae2wtlib ItemWT(可选联动,缺库条件注册整体缺席——
        物品类引用 ItemWT,WT_ITEMS/两个无线DeferredItem/AddTerminalEvent/GridLinkables 全住
        compat/WirelessTerminalHooks 引导holder(2026-10-12崩案修复,见已知坑"链接期校验"),主类构造器
        isLoaded("ae2wtlib") 守卫后触碰——创造页展示走注册表反查不经类引用)。
        open() 覆写为自研载荷屏(2026-12-07 **物品自持会话**改造,用户实锤定性"凭啥一定要有个有线的?
        简直是在侮辱我的智商"+定稿"禁止保留部件依赖"——旧"链接网络→找第一台对应部件复刻其右键"
        是实现偷懒不是技术约束,ae2wtlib/AE2 原版无线终端全是物品自持先例):
        链接校验(getLinkedGrid)→compat/WirelessTerminalSessions 建/覆盖按玩家的会话→发无线锚开屏包,
        **不扫网络不找部件,网络里零智能部件也能用全部功能**(树交互/收割/批量/缓存/总览/取出/编辑/切原版/
        融合切换)。会话双实现与部件同构:TreeTerminalSession/ManagerTerminalSession 接口(handler 只认接口,
        定位器 withTree/withManager 锚感知)——树序列化/解析/样板状态/存储收集纯逻辑在 parts/TreeSerialization,
        管理侧扫描/匹配/签名/分块在 parts/PatternGraphs,两实现共享零复制。**锚点对象化**:全部 C2S/S2C 载荷的
        (pos,side)并成 network/TerminalAnchor(null 坐标=无线哨兵,协议 v9)——附带消除旧"pos 锚无维度字段,
        量子桥跨维度静默失败"隐患(无线网格每次交互经 WIRELESS_LINK_TARGET 组件重解析,跨维度天然支持)。
        **持久状态随身进物品组件**(对齐 ae2wtlib 惯例/部件 NBT 语义):smart_target(树目标)/
        smart_blacklist(物品黑名单)/pattern_editor_state(编辑器编码槽 NBT 往返);WUT 场景组件落 WUT 堆
        (与会话 locateStack 同口径:优先 CURRENT_TERMINAL 指向本终端的 WUT,回退第一台本物品)。
        会话清理:PlayerLoggedOutEvent+轮询顺带清离线(viewerSignatures 范式)。
        **菜单宿主物品化(原"菜单路径不可达"结论翻案——AE2 宿主解析走公开接口,部件只是实现者之一)**:
        compat/WirelessEditorMenuHost extends SmartTerminalMenuHost implements IPatternTerminalMenuHost+
        IPatternTerminalLogicHost+IPatternAccessTermMenuHost(编码/管理两契约一次实现,接口面正交)——内持 AE2 原生
        PatternEncodingLogic(编码引擎,槽状态经 pattern_editor_state 组件往返:构造载入/markForSave 落盘,
        ae2wtlib 同款范式);两物品 getMenuHost 由恒 null 改为双端返回宿主(**客户端菜单构造同样经
        locator.locate→getMenuHost 解析宿主,限 ServerPlayer 返回 null 会让客户端菜单 NPE——实锤坑**),
        getMenuType 返回原版编码/访问菜单类型。双击就地编辑 openFor 改吃 MenuHostLocator(部件 forPart/
        无线 forInventorySlot);replaceInNetwork 的网格来源从 instanceof AEBasePart 改 IActionHost.
        getActionableNode()(部件与 WTMenuHost 统一,量子桥跨维度白送);树屏切原版编码/融合切换部件类条目
        以无线物品堆为宿主 MenuOpener 代开;返回按钮 TerminalBackButtonHook 加无线识别(反射 itemMenuHost
        字段 instanceof WirelessEditorMenuHost,返回目标按最近自研屏 noteSelfScreen 分派)。
        WUT 分派走 tryOpen 同样进 open。**common 代码判别无线管理终端一律走 item/WirelessSmartAccessTerminals
        (零 ItemWT 类型引用——只经注册表/DeferredItem+isLoaded 守卫,未绑 Holder NEVER 触碰)**;
        WirelessTerminalSessions 住 compat 只被方法体级引用(同 WutCycling 先例,缺库不触发类加载)。
        依赖:modmaven.dev de.mari_023:ae2wtlib(_api) **19.6.1**(1.21.1 线,compileOnly+localRuntime;**2026-12-14 小圆定稿"帮我把测试的无线终端改成新的版本进行测试"后由 19.2.6 升上来**——升级须她点头,下面那次误升是教训——勿擅自升级:
        曾误升 19.5.1,ExtendedAE 崩溃照旧(那是 ExtendedAE 宿主侧的锅,两版皆崩),反而引入行为变化
        [终端切换按钮从"直接切下一台"变成"弹选择列表",用户实锤——机制:19.5.0 新增 TerminalSelectionButton(2026-12-14 jar 实测更正,此前记成 19.5.1),
        onPress 逻辑=无其它已装配终端→旧式直接切换,有→弹列表;我们的 ensureInstalled 自动装配恰好把
        "有"这个条件触发了,与用户观察"装了两个智能无线后才出现"吻合——版本改的交互+我们装配的触发,
        两半成因],已回退 19.2.6,回退后自动装配照常且按钮恒直接切换(2026-12-14 补:她明确以新版"弹选择列表"为准,我们的切换按钮按 ae2wtlib 版本号分流——新版弹选择小窗、旧版循环切换,见下文"旧版兼容";dev 已于同日按她的要求升到 19.6.1))。
        **已修死案(2026-09-12 用户对照实验实锤"不装本模组智能终端就不崩"后定位,此前误判纯上游)**:
        WUT 循环切进 ExtendedAE 无线样板管理终端后崩溃的真正根因在**本模组**——自研载荷屏 open()
        不走 openMenu,**不关玩家当前容器**:循环路过本模组终端时前一个 AE2 菜单成僵尸继续服务端 tick,
        其 host.getConfigManager()=item.getConfigManager(当前堆)→WUT 按"当前终端"转发到本模组物品,
        而本模组物品没注册 AE2 菜单查询的 show_pattern_providers→UnsupportedSettingException→服务端线程死。
        修复双管:①两个无线物品 open() 服务端分支先关容器(杀僵尸,治根);②物品覆写
        getConfigManager 注册 TERMINAL_SHOW_PATTERN_PROVIDERS(镜像 ae2wtlib 自家 WAT,防御残留查询)。注册时机坑:构造器 NEVER 直接 .get() DeferredItem(unbound NPE 启动崩溃实锤)——AddTerminalEvent 的 lambda 延迟到 ae2wtlib_api 的 ITEM RegisterEvent(run() 在那里执行),GridLinkables 放自家 ITEM RegisterEvent 监听;mods.toml 必须 ordering=BEFORE(物品先于库绑定)。
        **无线通用终端切换接入(2026-09-12,术语必须叫"无线通用终端"——用户实锤"哪来的万能终端")**。
        **宿主工厂 NEVER 返回 null**(同日崩溃实锤):AddTerminalEvent 注册的 WTMenuHostFactory 返回过 null,
        WUT 切终端时客户端 UpdateWUTPackage 按宿主定位堆打组件补丁——null 宿主=补丁落空=CURRENT_TERMINAL
        不同步=打开下一终端菜单时客户端解析宿主失败→"Couldn't find menu host...踢连接";
        修复=compat/SmartTerminalMenuHost(WTMenuHost 最小子类,只为堆定位/组件同步,无菜单生命周期)ae2wtlib 自带的切换包（CycleTerminalPacket / 新版 SelectTerminalPacket）服务端要求
        当前菜单=AE2菜单且宿主=WUT物品——本模组两个自研界面是空壳菜单,在其 GUI 里切换会静默失效
        (用户实锤"没法切换成别的终端");自有链路=C2S SelectWutTerminal→compat/WutCycling(holder隔离)。**2026-12-14 定稿=切换按钮跟场上那版 ae2wtlib 自家按钮一致,按版本号分流(新版≥19.5.0 点开终端选择小窗 / 旧版按之前的代码循环切换)**:
        用户要求"切换无线终端的那个按钮的逻辑改成和别的无线终端的那个按钮一样, UI不需要改",我先对着 dev 当时钉的旧版 19.2.6 对齐成
        "直接切下一台"(CycleTerminalPacket),被纠正"不对吧 新版本的无线终端是可以点开一个小窗口自行选择的"——**她要对齐的是新版
        ae2wtlib(≥19.5.0,她真实环境在用;dev 当时钉的 19.2.6 是旧版,它自家按钮还是直接切换)。教训:对齐第三方行为前先确认她实际运行的版本,
        dev 钉的版本≠她眼前的那个;**modmaven.dev 对 HEAD 请求回 404(主 jar/pom 都这样),GET 正常——探测可用性用 GET(带 Range),别被 HEAD 的 404 骗了;Python urllib 走 127.0.0.1:10808 代理访问它稳定,curl(schannel)经代理握手偶尔失败**;要看别的版本就按坐标从 modmaven 拉 jar(走代理)放进项目 build/ 下用 IDEA 反编译(19.5.1/19.6.1 的 pom
        都依赖 AE2 19.2.17,同一条 1.21.1 线;IDEA 只肯反编译项目/库根里的类)**。新版机制(反编译实证):按钮=包私有
        TerminalSelectionButton(图标=当前终端;点一下 toggle 面板——面板=这台 WUT 已装终端的图标网格,≤3 行超出折列,悬浮报终端名,
        点一格→AE2wtlibAPI.selectTerminal→SelectTerminalPacket[定位器→那台 WUT→装了才 setCurrentTerminal+open(…,true)];点别处收起;
        config alwaysShowTerminalSelector=面板常显);面板类包私有且长在 AE2 界面体系里,点选发的包同样要求"当前菜单是 AE2 菜单"→不能直接复用。
        **分界版本=19.5.0(2026-12-14 拉真实 jar 实测;此前凭印象记成 19.5.1,错了一版)**:1.21.1 线各版本
        (19.1.3-beta…19.6.1)的 jar 逐个比类清单——主 jar 的 SelectTerminalPacket/AE2wtlibClientConfig 与内嵌 API 子 jar 的
        TerminalSelectionButton/AE2wtlibAPI.selectTerminal 都是 19.4.1→19.5.0 之间加的,19.2.6/19.4.1 的 WAT/WCT/WET 界面
        只引用 cycleTerminal(注意 TerminalSelectionButton 在内嵌的 ae2wtlib_api 子 jar 里,只比主 jar 会漏掉;版本清单走 Modrinth
        API project pNabrMMw 的 version 列表,jar 从版本条目的 files[0].url 拉——modmaven.dev 的目录/metadata 经常超时;
        javap 用 ~/.gradle/jdks/ 下的 JDK 21,PATH 上的 18 读不了新 class)。
        **新版路径的实现(与新版同逻辑;只用 19.2.6 与新版都有的 API,不依赖升级)**:按钮(WutCycleUi,图标/位置不变)点击(左右键同)→
        client/gui/WutSelectPanel(**2026-12-14 用户实锤旧 UI.Modal 版两宗罪"悬停提示词被终端图标遮挡 + 弹窗该在按钮边上而不是正中间"后重写**:
        不再走 UI.Modal 居中暗遮罩/无标题栏;透明全屏捕获层 backdrop[Surface.BLANK,Absolute(0,0),**zIndex=240**] 挂在 uiRoot 上,
        内部全息卡片 card[POPUP_BG+PANEL_BORDER+HoloPanelDecor] **紧贴切换按钮右侧、顶边对齐**[按钮在面板树区左缘内侧,右侧正对画布、
        不跨面板左边框也不撞 EMI/JEI 左侧书签栏;右侧放不下翻左并按屏幕边界钳制];网格对齐 TerminalSelectionButton:每列最多 3 行、超出向右折列、
        末列 VerticalAlignment.CENTER 自动居中,当前终端主题青描边,tooltip=终端名;点一格→close+C2S SelectWutTerminal(终端注册名+manager 发起侧);
        再点按钮/点卡片外(任意键)/ESC 关闭——ESC 在两个屏幕的 keyPressed 消费,resize 自动关窗防坐标残留,开着时 NodeClicks/管理屏的画布点击与滚轮让位
        + TreeGraph.setHoverBlock 整屏阻断 + InspectorCard 强制收起;在格子回调里摘掉整个弹层是安全的:owo 派发先子后父、子组件消费后父级立刻 return;
        **zIndex=240 根因实证(owo-lib 反编译)**:owo `ItemComponent.draw` 把物品模型抬 `+100`(模型深度 `zIndex+104±16`),而 owo
        `ParentComponent.drawTooltip` 从 `hoveredDescendants` 移除 `root` 后沿父链累加 `zIndex` 时遇到前方有悬停兄弟(主面板)会提前终止,
        弹层 `zIndex` 漏加→原版 tooltip 固定画在 `z=400`;旧 UI.Modal `zIndex=300` 把图标抬到 `404..420 > 400`,GPU 深度测试直接把 tooltip 剔除!
        改 `zIndex=240`:底框 `242 > 204`(盖住树画布所有元素含数量角标),图标最高 `360 < 400`(严格低于 tooltip);纯几何与深度不变量锁在
        `WutSelectPanel.Layout` + `WutSelectPanelLayoutTest`[零 owo 引用,避免 compileOnly 依赖在单测类加载 NoClassDefFoundError]);
        服务端 WutCycling.select=SelectTerminalPacket.processPacketData 逐行对应(多一道
        WTDefinition.exists 守卫)。数据源:WutCycleUi.installedTerminals(wutSlot)=WTDefinition.wirelessTerminalList 里 hasTerminal 的
        终端(含当前,注册序),图标取 ItemStack(definition.item())。定位器=**打开当前界面的那台 WUT**(ae2wtlib 取
        AEBaseMenu.getLocator();本模组自研界面无服务端菜单→无线会话 open 时把 open(player,locator,..) 收到的 locator 留在
        TreeSession/ManagerSession.wutLocator,C2S 带 manager 标明发起侧;槽位随 OpenScreen/OpenPatternManager 的 wutSlot 下发
        (协议 v12;编辑回切经 EditSession.wutSlot 带回)——客户端按钮 tooltip 与小窗据此取同一台 WUT)。open 的 true=从子界面返回:
        新终端恢复上次搜索词、不清 EMI/JEI 搜索栏。新版按钮 tooltip=物品名+已装终端(✔ 当前)。
        **旧版兼容(2026-12-14 用户定稿"兼容性考虑一下 对于以前版本的无线终端 就按之前的代码来吧 做个判断兜底")**:
        compat/WutCycling.hasTerminalSelection()=ModList 读 ae2wtlib 版本号(getModInfo().getVersion() 返回 Maven 的
        ArtifactVersion,取 getMajorVersion/getMinorVersion 数值段比 ≥19.5.0;只用接口,不碰 DefaultArtifactVersion)。true=上面的
        新版路径;false=daa83eb 那版代码原样——按钮左键下一个/右键上一个,发 C2S CycleWutTerminal(backward+manager)→
        WutCycling.cycle=旧版 CycleTerminalPacket.processPacketData 逐行对应(WUTHandler.cycle→open(…,true)),tooltip 用 ae2wtlib
        自家的两条键(gui.ae2wtlib.cycle_terminal.desc/desc1,"打开 %s/单击右键打开 %s")。两个载荷都注册(协议 v12),客户端按版本
        二选一地发,服务端两个入口各自守卫。**兜底方向=读不到版本号/主版本号解析不出数字按新版**(开发期版本号可能是没展开的
        占位符,而开发期跑的一定是新代码)。判断错了也不会崩:两条路径调用的 API(WUTHandler.cycle/nextTerminal/open/
        hasTerminal/setCurrentTerminal、WTDefinition.*)与两条语言键在 19.2.6~19.6.1 全部存在(javap 逐版本实证),只是行为与
        那版自家按钮不同。回归测试 compat/WutCyclingVersionTest(锁分界 19.5.0 与兜底方向)。dev 现钉 19.6.1(同日她定稿升级)走新版选择小窗路径,与她的真实环境同一条路径;
        要回归旧版循环路径时把 gradle.properties 的 ae2wtlib_version 临时改回 19.2.6(19.2.6 的两个包仍在 modmaven 与 Gradle 缓存里),验完改回——"勿擅自升级"仍在)。
        **废弃做法勿复活**:扫背包猜 WUT(2026-09-12 启发式)、"背包里没有无线通用终端"提示(定位不到时同 ae2wtlib 静默);
        "直接切下一台"与"打开 %s/单击右键打开 %s"文案只属于旧版路径,ae2wtlib ≥19.5.0 的环境里不出现(新版没有循环动作)。
        接入位置终稿(2026-09-12 三轮用户定稿)=**左侧**——树屏=悬浮"收"按钮正下方(2,22 同列)、
        管理总览=悬浮画布左上角(2,2),对齐 ae2wtlib 自家终端的左侧按钮位。**用户指图曾被误读成右侧
        挪过右上角/标题行最右,均实锤否决"谁让你放右边"——用户说"左边"就是左边,勿再自行换侧**;
        搜索行尾[162px 行宽]放不下(挤溢出)。画布悬浮位 **ItemSlot 自带 tooltip 不显示**——外包
        18×18 tooltip 容器(WutCycleUi.floatingTooltip)才出提示;输入让位守卫:NodeClicks.insideCollapseButton
        覆盖 wutBtnRef + PatternManageScreen.mouseClicked 判包围盒,画布不吞该区域。
        **收/禁=GlyphSlotButton 自绘单字槽位按钮**(client/gui,无子件:悬停归自己+drawText 显式
        坐标居中,与 owo 布局解耦)——容器装 label 的两版分别实锤偏右下/杀悬停,见已知坑。**循环只遍历"已装进 WUT"的终端**(nextTerminal 检查物品组件 Unit——注册≠装配,只注册会被
        循环跳过,"切得出去切不回来"根因,2026-09-12 实锤):经 WUT 分派打开本模组终端时
        WutCycling.ensureInstalled 自动补装组件(等价 ae2wtlib:upgrade 升级配方结果,幂等,灰字提示)。
        **可见性=仅经 WUT 打开的会话**
        (用户定稿"普通终端不应有"):无线物品 open() 里判定定位器指向物品 instanceof ItemWUT→viaWut 随开屏
        载荷下发(OpenScreen/OpenPatternManager 均加 bool 字段);部件 openTree/openManager(player,viaWut) 统一
        入口,管理侧按玩家记 viaWutViewers(返回按钮/编辑回切重开沿用);有线右键/直连无线物品恒 false。
        配方镜像 ae2wtlib:竖排[无线接收器+智能终端+致密能量元件]；升级=库对应无线终端+智能处理器
        (编码=ae2wtlib:wireless_pattern_encoding_terminal/管理=wireless_pattern_access_terminal)；
        万能终端集成走库自定义配方类型 ae2wtlib:upgrade(terminalName=smart_pattern_encoding|smart_pattern_access,
        Icon.PATTERN_ENCODING|PATTERN_ACCESS)；**"两台无线终端直接合成 WUT"=ae2wtlib:combine 数据配方,
        库只给自家三对发了 JSON(ae/ca/ce)——第三方终端不补配方就永远合不了(2026-09-12 用户实锤"为什么
        我的没法参与合成")**：我们 7 对全配于 data/ae2intelligence/recipe/wireless_universal_terminal/combine_*
        (sse/ssa × ae2:wireless_crafting_terminal[crafting]/ae2wtlib:wireless_pattern_encoding_terminal
        [pattern_encoding]/ae2wtlib:wireless_pattern_access_terminal[pattern_access] + sse×ssa)；格式=
        type/terminalA/terminalB(物品)+terminalAName/terminalBName(注册终端名),matches 只查两件在场且网格恰 2 件；
        **全部 13 条依赖 ae2wtlib 的配方 JSON 首键带 `neoforge:conditions: mod_loaded ae2wtlib`(2026-12-14 用户"补一下吧"——两条无线终端的直接合成+两条升级+9 条 WUT 数据配方;照 MEGA 条件配方同款写法)——缺库时整条不加载、零日志错误(此前数据配方因类型未知报加载错误、合成配方因产物未注册报解析错误;新增依赖 ae2wtlib 的配方照此加条件)**；管理终端模型 parent ae2wtlib:item/wireless_pattern_access_terminal
        (零新贴图,与有线版 parent AE2 模型同惯例)。样板缓存按钮的容器有效性不设距离/维度限制
        (stillValid=锚点部件在即可,2026-09-12 用户定稿"放开"——无线远程可用;跨维度服务端按锚点维度反查)
样板缓存(最终形态**2026-10-13 用户定稿"加个样板缓存器的机器"=缓存实体化**:样板缓存器方块 block/PatternCacheBlock
        (+BlockEntity)——缓存内容即方块自身库存(一页54格起步,满页growByPage扩页无上限,setSize清空陷阱同款),
        右键直开缓存屏(无终端锚不显示返回按钮)/管理终端缓存按钮远程代开(双锚:终端锚=返回总览+缓存器锚=库存与
        stillValid,打开包含维度);批量编码判重/取用/兜底全走 cacheMachines(grid)(getMachineNodes 精确类,
        owner=BE自身,坐标稳定排序),无缓存器→兜底进背包;配方=智能处理器+箱子+福鲁伊克斯水晶;旧形态全废弃——
        **历史死案勿复活**:①全局单份SavedData(2026-09-12,多网络共享被否);②每网络一份SavedData+终端NBT存UUID
        收敛键(2026-09-19,AE2无网络id的妥协)——该方案两连死:collect()成员收集恒空(getOwner()对部件=部件自身
        而非IPartHost,instanceof恒假→每台终端各铸钥匙各看各的缓存)+即便修好也有异源UUID拽键/拆光终端失联等
        结构性边界,修复期间还实证了 IGridNode.getOwner 语义(GridHelper owner javadoc"方块实体或IPart";
        Grid#add按owner精确类建索引/getMachineNodes精确类查找——**查网络成员的正确姿势**)与"数据优先裁决"加固;
        **不做旧数据迁移,PatternCaches/PatternCacheData 两类整体删除**(2026-10-13 用户定稿
        "一次性的代码,模组还没发布"——未发布无存量用户,旧格式存档文件留档无害;PAGE_SIZE 移住
        PatternCacheBlockEntity,两台终端的 Anchor/cacheUuid 字段与 NBT 全删);
        **拆方块内容随行走(2026-10-14用户实锤"拆掉后样板全消失")**:战利品表只掉方块本身,BE库存无人兜底——
        PatternCacheBlock.getDrops把库存序列化进掉落物的BLOCK_ENTITY_DATA组件(空缓存不带组件保持可堆叠),
        放置时vanilla BlockItem经loadAdditional→loadTag原样恢复(AE2 BE载入链源码实证);
        **门禁2026-10-14再定稿:直开缓存器=箱子语义只看方块在场,离线(无电/无频道)也能开(用户定稿"离线状态也应该可以打开");
        终端按钮入口仍看终端自身isActive;占1频道(REQUIRE_CHANNEL)但缓存不参与网络服务,离线仅影响组网发现;只显示缓存自己的样板,不混网络工作样板;存进去的样板不参与自动合成) =
        crafting/PatternCacheData(全局SavedData,一页54格起步,满页growByPage自动扩页无上限——setSize会清空须
        拷贝回填;存档键"Slots"/id ae2intelligence_pattern_cache) ← menu/PatternCacheMenu(真实容器:
        mayPlace=可解码样板,quickMove双向;stillValid=部件在[距离/维度不设限];**返回总览=界面右上图标返回按钮**
        [TerminalBackButtonHook.backButton:AE2 Icon.BACK 图标按钮,与对方界面注入按钮同工厂同观感;C2S
        ReturnToManager→closeContainer+reopenManager;关闭本身只回游戏,removed自动回已删勿复活]) ←
        PatternManageScreen"样板缓存"按钮 → C2S OpenPatternCache → openMenu带pos/side →
        client/gui/PatternCacheScreen(自绘面板,原版物品栏语义;固定6行窗口+右侧滚动条[拖拽/滚轮,整行滚动]——
        滚动用CacheView视图容器:菜单54可视槽映射底层[偏移=滚动行×9],偏移双端一致[clientScrollTo即时+
        C2S SetCacheScroll同步,服务端serverScrollTo+broadcastChanges];总格数经DataSlot自动同步;
        缓存槽图标=产物物品[CacheSlot.getDisplayStack显示替身,按栈实例缓存decode])。
        **历史死案勿复活**:①"聚合供应器样板槽"版(缓存格=网络全部样板槽的滚动视图)被用户实锤
        "滑一下滚轮就能看到管理终端的样板"——展示必须只含缓存自身;②"纯网络列表"版(右键取/双击编的
        虚拟网格)被否决"缓存是用来存样板的";③"终端自带样板槽"版被否决"应和网络绑定、所有终端共用"
存储分流: **智能深度存储元件**(2026-12-10 用户定稿改名,致敬旧模组"深度物品存储磁盘驱动器";更早 2026-10-25 曾定稿"智能物品存储元件/Smart Item Storage Cell"被本定稿覆盖;英文 Smart Deep Storage Cell;
        id 仍 misc_storage_cell/smart_storage_cell_*——注册键不动,仅显示名/指南文本改名;2026-10-25 用户五轮定稿:①先做"动态存储分流器"
        线缆部件当晚被否——"算了不要这个物品了改成杂物存储元件"+"取巧实际上是多个元件合并的",部件已
        整删勿复活;②合并页规格 1k 被否——"改成16k"真义=**合并用页从 1k 元件换成 16k 元件**(曾被误读成
        总容量缩到 16k 改成 16×1k 被用户实锤"你是不是听不懂",已纠正);⑤观感定稿——**tooltip 只留数据行**（阈值/已用字节/
        已存类型，使用说明一律进 AE2 指南页 ae2guide/smart_item_storage_cell.md——"不要在物品gui上写
        物品的使用说明,你做个那个guideme就行了"）、**阈值配置屏加 ±1000 档**（两行步进：上负下正
        ±1/±10/±100/±1000）**+ EditBox 手动输入**（回车应用 GLFW_KEY_ENTER/KP_ENTER，纯数字过滤，
        聚焦时 E 键不关屏）、**图标换 AE2 元件同系列**（像素级衍生 item_storage_cell_16k.png：外壳/高光
        原样，仅 19 个核心色像素 34,176,174→智能紫 150,70,200——AE2 五档核心色蓝/长春花蓝/青绿/绿/浅绿
        无紫档一眼可辨；THIRD-PARTY-NOTICES 已登记；InputConstants 无 NUMPAD_ENTER 常量须用
        GLFW.GLFW_KEY_KP_ENTER，编译实锤）；⑥**tooltip 换 AE2 原生同款**（用户实锤"你的tooltip
        应该和ae系列同类型物品相同"）——直接调 appeng.core.localization.Tooltips.bytesUsed/
        typesUsed（AE2 元件 tooltip 的同一助手：文案/数字格式/比率配色/本地化逐字节继承），
        阈值一行专属数据排在其后不加样式色；配置屏的用量两行同款处理；自有 bytes_used/
        stored_types 语言键删除（语言精简为 名称/标题/阈值/输入提示 四键）；**系列一致性铁律
        已写入个人 skill mc-scifi-gui §四并推送到 skills 仓库**（本地第三方 minecraft-modding
        skill 的 checklist 也补了检查项）——**当前=256 页 × 16k 原生元件**)——
        item/MiscStorageCellItem+cell/MiscCellHandler+cell/MiscCellInventory: **256 个 16k 原生元件合并**的
        单一元件物品(261×16384B=4,276,224 字节≈4.28M,类型上限精确 16384(逻辑值,路由闸门;页槽 261×63=16443 富余供跨页溢出);每页=BasicCellHandler.INSTANCE.
        getCellInventory(合成16k元件堆) 原生引擎,页数据以
        16k 元件物品堆形态存进本物品 misc_cell_pages 组件(List<ItemStack>,逐页 AE2 原生 STORAGE_CELL_INV,
        驱动器/箱子/端口/工作台全兼容,拆下随身带零丢失);**规则**(阈值=物品网络总量判定线,组件
        misc_cell_threshold 缺省取配置 miscCellDefaultThreshold=1000,手持右键开 MiscCellConfigScreen 调):
        ⓪合成链原料一律不收(2026-12-01 用户场景定稿:铁精华持续少量进网被元件吸走/合成又取走
        来回拉锯闪烁;**例外 2026-12-10 用户定稿"压印模板这些非消耗性合成材料允许进入元件"**:
        AE2 压印器源码实证 INSCRIBE 型配方完成只清中间槽、上/下槽模具留存不消耗(PRESS 型才
        连上下槽消耗)——非消耗输入无拉锯(取出进机器后留在机器里不回流),放行安全;实现=
        PatternInputs.collectNonConsumedMolds 收集 ae2:inscriber INSCRIBE 型上/下槽候选(标签
        ingredient 全展开,含数据包自定义模具,ExtendedAE 扩展压印器同配方类型自动覆盖;
        InscriberRecipe.TYPE/TYPE_ID 均已过时,按字面 id 经注册表反查 RecipeType);未来其它
        机器的非消耗槽语义按需追加来源)——网络任何已编码样板的输入物品(含 fuzzy 替代输入)被动/IO 搬入两口径同判,
        键集缓存=cell/PatternInputs(按 grid weakKeys,惰性重建间隔 100 刻=新样板生效≤5s;重建遍历 pattern
        列表+分子装配室样板槽[装配室不是 ICraftingProvider,网络样板索引看不见它的槽,但槽内样板在被
        真实使用——同日用户实锤"铁精华→铁样板插装配室里,铁精华照旧被收";getCurrentPattern 服务端
        零解码成本,getMachineNodes 精确类查找],纯内存读不碰 NetworkStorage,不受 mountsInUse 守卫影响;
        解析不到网格开闸兜底);
        ①被动入库=网络其它存储已有该物品→不收;没有→**零散/大宗单批判定**(终稿 2026-12-01
        用户确认"shift 存一组=单次 insert(amount=整组)"后定稿): 本批入库后网络总量
        (缓存读数+本批)≥阈值=大宗→整批拒收流主存储,<阈值=零散→整批收。公式 cached+amount
        (缓存已含本元件持有,NEVER 再加 mine——6a4a29c 旧版重复加 mine 会误拒"元件持有+单批
        未达线"的加量);amount 自身≥阈值时不依赖缓存读数即拒,大单批天然抗读数挡空残余竞态;
        分批入口(漏斗逐个)跨线批仍分裂,流式无全局视野,IO 搬出可腾退。**语义反复史**:
        2026-11-30 第一版整批判定(公式有重复加 mine bug)→2026-12-01 早用户定稿退回 room
        截断→同日晚用户问明"存入是单次动作"后再定稿回整批判定——根因是两轮讨论把"缓存
        挡空bug"与"语义"混在一起,终稿=预热修读数+整批判定定语义,勿再反转;
        ②IO 端口搬入(从网络取方向)=网络总量(含本元件持有)<阈值才收;
        ③IO 端口搬出(清空到网络方向)=总量≥阈值才放行(杂物"毕业"回主存储)。**IO 方向识别=动作源
        machine() instanceof IOPortBlockEntity 且本库存无宿主**——端口取元件不传 ISaveProvider,挂载中的
        元件被网络间接触达(端口经 NetworkStorage 提取/插入其它杂物元件)永不套端口条件;两方向都会以端口
        自身 MachineSource 调元件的 insert/extract(IOPortBlockEntity.transferContents 源码实证)。
        **网格获取**(判定网络总量必需,元件库存本身拿不到网格):从动作源反查 machine().getActionableNode()
        .getGrid()——AEBaseMenu 实证终端玩家动作者是 PlayerSource(player, 终端宿主)带 via;解析不到→开闸
        兜底(当作不存在,物品绝不因此丢失)。**缓存挡空坑(2026-11-30 首报"网络已有 64 圆石再放入
        64 依旧收 50";2026-12-10 用户再实锤"放进扩展驱动器后物品无视 Limit 远超"后二轮破案)**:
        AE2 缓存惰性重建(onServerEndTick 无 watcher 只标脏有 watcher 才刻末重建,IStorageWatcherNode
        仅满量发射器/监控器实现——终端不注册,纯驱动器网络缓存恒脏),而被动判定读在 NetworkStorage
        .insert 的 mountsInUse 守卫窗口内——脏时首次读触发「clear 后被守卫挡空」重建读到恒 0 空表
        →existsElsewhere 恒"网络没有"开闸+单批判定恒"零散"整批收下→每批都收,持续灌入远超 Limit。
        **2026-11-30 的预热修复从未生效过(教训:修复部署必须验证生效,该坑二连踩)**:驱动器(原版与
        ExtendedAE 同罪,后者直接继承前者)挂载元件传的 ISaveProvider 是 **lambda**(字节码 invokedynamic
        saveChanges 捕获 DriveBlockEntity)——lambda 合成类只实现单方法接口**不是 IActionHost**,旧预热
        按 `saveProvider instanceof IActionHost` 反查 grid 恒 false 空转(当时实测走了 IO 端口路径不受
        守卫坑,未暴露)。真修(2026-12-10)=挂载节点反射拆宿主:MiscCellInventory.resolveMountedNode
        遍历宿主捕获字段找 AENetworkedBlockEntity(驱动器 BE 本身就是 IActionHost——IGridConnectedBlockEntity
        继承它)取 getActionableNode 存弱引用,挂载当刻即知网络(首窗消除);warmNetworkCache 双径
        (宿主直连/反射节点)+**KNOWN_GRIDS 交互登记兜底**(gridOf(source) 解析成功顺带登记,刻末
        warmAllNetworkCaches 遍历预热,覆盖反射失败的宿主形态);IO 端口路径不受此坑(其 insert 在
        网络 extract 返回后调用,不在守卫窗口)——这也是 IO 搬入判定一直准的原因;残余竞态=刻中
        mount/unmount invalidateCache 与同刻插入相撞(超窄,可接受)。**IO 搬出返回备忘**:端口清空方向网络塞不下的部分经
        src.insert 无返回值检查塞回本元件(拒收=吞物品)——同刻提取备忘无条件放行(serverTick 同刻校验)。
        **处理器缓存**=MapMaker weakKeys(身份相等)按物品堆实例缓存合并库存:IO 端口每刻重取库存/嵌套元件
        检查(BasicCellInventory.innerInsert 的 canFitInsideCell)/tooltip 都会以 null 宿主调
        getCellInventory——**attach(null) 不覆盖宿主**(否则洗掉驱动器回调);**IO 操作区段标志 ioOperation**:
        期间页变更不通知宿主(宿主可能已过期=元件刚从驱动器移入端口,对卸载区块 BE 触发 blockEntityChanged
        有加载区块风险),落盘由端口路径显式 persist() 负责(端口不 persist-on-access,AEBaseInvBlockEntity
        .saveAdditional 走原始栈列表)。**落盘链路两形态**(实证):驱动器=saveAdditional→getStackInSlot→
        AppEngCellInventory persist-on-access→元件 persist;ME 箱子=宿主回调 onCellContentChanged 直接
        element.persist()——两者 MiscCellInventory.persist()(逐页 page.persist→组件整体重写,空元件
        remove 组件保持可堆叠)都天然兼容。**构造期页归一化**:存档页数据(历史 1k 页)原样搬进全新 16k
        元件堆(STORAGE_CELL_INV 格式跨档通用,数据预算只大不小=无损升级,不需迁移代码)。路由=已持有页
        优先(类型不分裂,pageAmounts 逐页镜像 O(1) 查页)→任意有余量页;状态灯聚合(任一页可收新类型=
        NOT_EMPTY/任一页有余量=TYPES_FULL/否则FULL);待机功耗报 3.0(原生阶梯 256k=2.5 之上外推一档,
        不是 256 页之和——页功耗是内部虚构);canFitInsideCell=空才可嵌套。**注册**:
        StorageCells.addCellHandler 在主类 FMLCommonSetupEvent(契约:须在 AE2 自身 setup 后;认领集与
        BasicCellHandler 不相交=物品不实现 IBasicCellItem,顺序无关);数据组件 DATA_COMPONENTS
        (misc_cell_pages List<ItemStack>=ItemStack.CODEC.listOf()+OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()),
        misc_cell_threshold=Codec.intRange);配方=4×16k元件+智能处理器。**容量数学(用户两轮质疑后源码实证)**:
        物品 8 个/字节=AEKeyType 基类默认(AEItemKeys 未覆写);**每类型字节成本随页档位走**(AEItems 实证:
        1k 元件 8 字节/类型,16k 元件 128 字节/类型——tier 缩放,tooltip 字节计算 usedBytesOf 按页堆物品
        IBasicCellItem.getBytesPerType 实时取):16k 页单类型上限 (16384−128)×8≈13 万个(1k 页只 8128,
        用户"1k存储空间不大"的关切正解);**16k 页恰好圆上最初规格**:阈值1000 时 16384 槽全部可满额
        (16384×(128+125)≈4.15M≤4.28M);类型数×每类型数量仍是 4.28M 字节固定蛋糕,tooltip/配置屏已用字节行
        让预算看得见。**历史死案勿复活**:①分流器部件(PartDynamicStorageSplitter/SplitterStorage/
        SplitterMenu/SplitterScreen 已删,当日晚被用户否决);②自写 16384 类型元件引擎(BasicCellInventory
        构造器私有+硬钳 63,自绕=重写全套字节运算——用户"多个元件合并"取巧方案绕开);③"总容量缩到 16k
        (16×1k 页)"版——对用户"改成16k"的误读,被实锤后纠正为 256×16k 页
        ;**演化补记(2026-10-25~27 第十二~二十二轮,此前各轮 python 补丁因锚点漂移未入库——本段为重建)**:
        ⑫16k 页定稿后'自写引擎'死案被正式推翻(用户"还是很不实用而且逻辑也很复杂")——弃页合并换**自研
        扁平引擎**(KV 表+统一规则);⑬补齐 MEGA 三档 16m/64m/256m(当时在页架构下做了页懒加载重构——扁平
        化后随页架构一并删除);⑭补齐低档 1k/4k(当时靠页规格参数化,扁平化后页规格参数全删);⑮五处清单
        教训(注册/创造页/配方两套/指南表/指南 item_ids——加档要过一遍,汇总表不为省行合并档位);⑯类型
        门槛 2 的幂轮→⑰物理满额轮("类型这么少+造价这么贵很没意义")→**扁平引擎定稿**(一句话规则: 每种
        8B+每 8 个 1B,类型上限=KB×64 封顶 16384,与原版平价)→⑱Limit 驱动轮("类型根据设定的数量上限来
        决定,并且不能超出上限": 类型上限=物品位÷Limit 动态导出)→⑲定死轮("禁止玩家修改类型上限直接
        定死": 回归档位固定参数——教训: 旋钮联动是复杂度之源)→⑳**v5 动态+空置锁定轮**("允许修改物品
        上限,类型动态跟着变,但只允许空置时改": 动态导出回归+hasStoredData 门禁双侧[客户端 locked 只读
        态/服务端拒改红字],存续期间 tooltip x/N 稳定——教训: 两难正解=加状态门禁,'何时可调'与'值是多少'
        分开管)→㉑**清空模式轮**(2026-10-27"物品上限可设 0 用于清空元件": Limit=0=只出不进——被动
        room=0 全拒/IO 搬入恒拒/IO 搬出恒过,配 IO 端口清空方向整件倒空;空置门禁例外'非空仅允许设 0'
        [value>0 才拦];组件 codec intRange 下限 0;getStatus 的 0 特例=FULL 亮灯;客户端锁定态给'设为 0'按钮——**红字提示/聊天提示随后按用户定稿'不需要给提示 不是有guideme吗'删除**(拒改静默,使用说明一律在指南页;同轮补上清空轮断言失败丢失的 apply/adjust 下限 0);㉒b **空置门禁整体废→动态钳幅**(2026-10-27 用户实锤"误设清空模式没法恢复,必须先清空?")——
        空置门禁+拒改是钝器,产生误设陷阱家族(设0后非空锁死/下调后想调回同锁死);精确约束=maxLimitOf
        (物品位÷已存类型数,保证新 Limit 的类型上限≥已存类型数,存量永不被设置失效): 上调受钳幅/下调与0
        恒可随时改——误设清空模式直接改回原值即可(stored≤cap(原值)⇒原值≤maxLimit 恒成立);载荷 locked
        字段删(编辑器恒可用),hasStoredData 删,清空按钮删(步进/输入直达 0),flush 语言键删;客户端 apply 与
        服务端 handler 同口径钳幅(client 算手持 maxLimit,server 权威钳);教训: **门禁类设计先找'状态失效'
        的精确谓词,别用'先清空'这种一步到位的钝门**——误操作回退路径必须无成本;㉓ **Limit 恒 ≤ 元件字节数**(2026-10-27 用户定稿"物品数量上限不应该超过元件的字节数吧")——
        maxLimitOf 加字节上限(双重钳幅: min(字节数, 物品位÷已存类型数)),thresholdOf 读取即钳(历史超设值
        自动收敛零迁移);不变量: Limit≤字节 ⇒ typeCap=8×字节÷Limit ≥ 8——元件永远至少 8 类(超字节 Limit 会把
        typeCap 压成 1,杂物抽屉退化成单类仓),默认 1000 在最小元件 1k(=1024 字节)上恰好合法。
        **当前架构终态**: item/SmartStorageCellItem(props,totalBytes 单参)+cell/MiscCellHandler(weakKeys
        实例缓存,attach(null) 清宿主——IO 端口判定 ioDirect=动作源是 IOPortBlockEntity 且无宿主)+
        cell/MiscCellInventory(扁平 KV 表 amounts+totalItems 增量,物品位=字节×8,类型不占字节;typeCap=
        物品位÷Limit 至少 1 封顶 16384;Limit=0 清空模式;AEItemKey 闸;旧 misc_cell_pages 读入摊平迁移+
        persist 清旧组件;数据=AE2 原生 STORAGE_CELL_INV 扁平组件)。十档家族 1k→256m(bytes 单参);
        配方: 直接=智能外壳+对应组件(≤256k 用 AE2 组件,1m+ 用 megacells 组件 mod_loaded 条件),
        升级全走 AE2 原生 ae2:storage_cell_upgrade 十级旧组件退还;智能外壳=原版外壳底排金属换紫水晶
        ;**㉔服务器崩服修复(2026-11-30 LAN 服务器 192.168.10.11 /mnt/data/server/minecraft/madoka-mc,
        两轮定位)**: 看门狗冻结(单刻 60s)——堆栈 ExIOPort(ExtendedAE 反射调原生 transferContents:356)
        填充方向→NetworkStorage.extract→存储总线→无尽贪婪无限无尽箱 InfinityChestTile.getStackInSlot→
        ItemStack.copy。**第一轮误诊**:以为缺原生嵌套元件守卫(BasicCellInventory.innerInsert 拒收非空
        元件而本元件照单全收)——守卫(isNonEmptyCell,StorageCells.getCellInventory+canFitInsideCell,
        原生同款;备忘返回路径绝不过守卫)部署后**崩溃循环依旧**(每 2 分钟一崩),作为防御保留但不是根因。
        **第二轮实锤(读世界 NBT+反编译三方源码)**: 端口里是一颗**空** 64k 元件(Limit 默认 1000),
        无尽箱 1502 种小数量物品(1556 虚拟槽,每槽 getStackInSlot 两次 copy),Ex 端口 5 满速卡预算
        65,536 物品/刻;端口循环**每搬一种就 break 重扫列表**,每种小 type 一次提取=存储总线
        extractExternal 对源库存**全槽位扫描**——空杂物元件一 tick 吸干全箱 ~1500 种=200 万+物品拷贝
        +GC 风暴→单刻 60s;原生元件 63 类型且大宗批量(2048 物品/次提取)天然踩不到此放大器,杂物
        语义(专收小 type)恰好是病理模式。修=**io-direct 主动搬入的新类型每刻限流 32 种**(已持有
        类型加量不受限;SIMULATE 只查不计数/MODULATE 实收才计数,单线程顺序保证预演与实插一致
        不弹跳;闸门放最前被限候选连网络读数都不做;1502 种摊 47 刻≈2.4s;**2026-12-01 多元件
        审计后配额改 per-network 共享[RATE_LIMITS 按 grid weakKeys]——按元件计时端口 6 槽=6×32
        种/刻,限流被槽位数打穿扫描风暴回归;per-network 后无论几颗元件每刻试探总次数恒定**)
        +**无宿主 markDirty 改
        待落盘队列每刻末统一 persist**(此前每次 MODULATE 全量重编码组件 O(类型数)×次数;
        ServerTickEvent.Post+ServerStoppingEvent 双冲刷,crash 至多丢当刻不劣于原生惰性);部署后
        服务器稳定(首载窗口限流导入落后追赶 ~15s 一次,之后零警告)。教训: ①**看门狗冻结的单次
        堆栈采样≠根因**——采样点在成本发生处不在放大器处,要量化乘法规模(次数×每次成本)再定论;
        ②**修复部署必须验证生效**(崩溃循环是否随部署改变);③**绝不在运行中的服务器上覆写 jar**
        (类加载器按需读 zip,覆写触发 NoClassDefFoundError 二次崩溃,先停进程再换);④仿原生引擎时
        守卫与主逻辑同权重,但守卫挡的是"收什么",限流挡的是"收多快"——两者都要想
公开 API: api/AE2IntelligenceAPI——①registerFusableTerminal(融合菜单注册)；②openSmartTree(IGrid,ServerPlayer,Item)
        (2026-09-13 新增:以网络第一台智能编码终端为锚点开树,可换目标,状态与手动操作同源——任务/指南/查看器集成入口;
        机器类按父类注册进机器表,须遍历 getMachineClasses 过滤子类)。API 面保持最小:只收 MC/AE2-api 类型,
        内部 record(物料配方 SPI 等)不冻结进 API。
终端融合: compat/FusableTerminals(可融合样板终端注册表,**两层构成注册单一路径**:
        ①注册层REGISTERED[物品id→菜单供给,覆盖式;公开入口 api/AE2IntelligenceAPI.
        registerFusableTerminal(其它模组在模组构造器里调——为自动解析不到增强界面的
        终端补菜单,或把不走自动检测的终端整体入表;自家ExtendedAE特例也经此自注册;
        模组不在场物品/菜单查不到条目自动缺席)]②自动检测层(遍历物品注册表,[2026-10-20补:ae2wtlib无线样板管理终端经注册层入表——物品形态不走部件契约自动检测收不到,用户实锤'没看到可添加的同类型管理终端合成表';其WATMenu是物品宿主,Entry加itemHosted标记,switchTerminal对itemHosted条目以玩家背包里的无线智能管理终端堆为宿主MenuOpener代开(纯有线融合无堆时兜底原版访问界面),ExtendedAE等部件类恒false])
        IPartItem.getPartClass()实现IPatternAccessTermMenuHost——AE2公开API的样板
        访问终端宿主契约,原版/ExtendedAE/未来模组全实现它——即入表,自家智能终端除外;
        菜单解析:临时createPart()反射问getMenuType(Player)[getMenuType不是IPart接口
        方法,各类部件自定义;AbstractTerminalPart默认返回MEStorageMenu.TYPE是通用终端
        占位视作未解析]→兜底AE2原版PatternAccessTermMenu[对方至少是样板终端,宿主接口
        兼容功能完整,只是观感原版];清单构建时打一行"[终端融合] 可融合终端清单构建"诊断日志——融合不生效先看它;
        resolveMenu 兜底 catch 已放宽到 RuntimeException[available 现会在查看器注册期更早触发])
        ← 查看器展示(2026-09-12 补,同日按用户定稿改原版合成类别):CustomRecipe 特殊配方 EMI/JEI
        都不自动渲染(原版合成类别只认形状/无序;ae2wtlib 的无线终端升级能看是它自带 recipeviewer
        三插件手动注册——拆 jar 字节码实证引用 VanillaEmiRecipeCategories.CRAFTING)——展示数据统一在
        integration/FusionDisplays(零查看器类型引用):EMI 侧 SmartTreeEmiPlugin 直接 addRecipe(
        EmiCraftingRecipe(inputs,output,id,shapeless=true))进原版「合成」类别,JEI 侧 SmartTreeJeiPlugin
        喂合成版 ShapelessRecipe(RecipeHolder id=/smart_terminal_fusion/<终端id>,与真实 JSON id 不同形
        不判重)到 createFromVanilla(CRAFTING)——两查看器都与 ae2wtlib 升级配方同观感;展示跳过内置
        原版终端(不可融合);**EMI 开发模式合成 id 惯例=路径以/开头**:展示配方 id 不在配方管理器且
        path 不带前导斜杠时,EmiRecipes$Manager 的 devMode 分支判"not synthetic"→配方页红边框+
        红角标警告(2026-09-12 用户实锤,悬停可见"使用合成的ID [namespace]:/[path]"提示)——合成展示
        id 一律 /smart_terminal_fusion/<终端id>;勿用 new EmiShapelessRecipe(合成配方)——其 id 走
        EmiRecipes.recipeIds 侧表反查,配方不在 RecipeManager 里会拿 null
        ← crafting/SmartTerminalFusionRecipe(特殊配方,SimpleCraftingRecipeSerializer,
        AE2Intelligence.RECIPE_SERIALIZERS 注册):智能管理终端(**有线或无线**——无线判别走
        WirelessSmartAccessTerminals.isWirelessSmartAccess,缺库恒 false 不碰未绑 Holder)+可融合终端
        →仍是智能终端(对方被吸收:融合清单追加进物品CUSTOM_DATA[FusableTerminals.TAG],保留既有组件;
        已融合过的不再匹配) → 有线:放置时部件importSettings(DISMANTLE_ITEM)从物品组件读入/
        拆除时exportSettings写回(AE2放置/掉落链路自动调用),世界里走部件NBT;无线:清单留物品组件
        **随身生效** →
        OpenPatternManager载荷携带**可切换清单**(switchableTerminalsFor(player)=内置AE2原版样板访问终端
        [免费切换能力,部件继承自它;byItem对内置id返回null不可融合] + 部件融合所得 + 玩家背包里
        无线智能管理终端携带的融合清单——按玩家视角合并,无线远程打开与部件右键同语义;恒非空)
        (编辑菜单切回总览也带:EditSession存了它) → PatternManageScreen 标题行两枚 18px
        ItemSlot 图标按钮(切换终端[常驻——未融合也能切到AE原版样板访问终端;图标=下一目标
        终端物品,tooltip列清单,点击轮换发C2S SwitchPatternTerminal]+样板缓存[空白样板图标];
        **坐标各管各变量**——曾 cacheX 一变量两用致两按钮重叠实锤)
        → 部件switchTerminal校验∈玩家视角清单(switchableTerminalsFor)后**以本部件为宿主代开对方菜单**(MenuOpener.open(
        entry.menu, forPart(本部件))——本部件继承AE2样板访问终端部件天然满足。**对方界面的返回按钮=注入**:
        client/gui/TerminalBackButtonHook 经 ScreenEvent.Init.Post(ClientSetup 订阅)往初始化后的屏幕塞
        AE2 风格 IconButton(Icon.BACK)——识别"由本部件代开"靠反射读 AEBaseMenu 私有 part 字段
        (AE2 无公共宿主访问器;客户端菜单持有客户端侧部件实例,instanceof 本部件即命中,别家终端/原版部件
        不出现),定位贴对方头部图标按钮排左侧、无则面板右上;点击发 C2S ReturnToManager(2026-09-12 用户
        定稿"加返回按钮",关闭自动回总览已删勿复活)
        IPatternAccessTermMenuHost,ExtendedAE的ContainerExPatternTerminal同样按此接口
        解析宿主故可直接挂;切回=关对方界面重新右键本部件)
编码切原版: 树屏标题行常驻"切换终端"按钮(2026-09-12 用户定稿"参考管理终端的切换",固定单一目标无融合清单,图标=ae2:pattern_encoding_terminal)
        → C2S SwitchEncodingTerminal → 部件 switchToVanillaEncoding 以本部件为宿主 MenuOpener 代开原版
        PatternEncodingTermMenu(部件继承 PatternEncodingTerminalPart,宿主契约天然满足——补"手动自由挑输入做
        自定义样板"缺口,树屏双击/批量只覆盖已解析配方);返回=原版界面注入的返回按钮(TerminalBackButtonHook
        按宿主部件类型分派:管理终端→ReturnToManager/编码终端→ReturnToTree→closeContainer+reopenTree 重走
        开树三连,WUT 会话标记经 viaWutViewers 记忆保持按钮可见性)或关掉重右键;**自家 SmartPatternEditMenu
        必须排除**(宿主同为智能编码终端但有专属会话回切语义,注入会劫持编辑流程)。
关系图:   PatternManageScreen(样板管理终端,2026-09-10 定稿)：**函数折叠(2026-09-19 补,S-42 同语义——
        DAG 展开成树时同一条样板作为多条链的输入会重复出现)：rebuild 两遍法——countChain 先数出现次数,
        occurrence>1 的样板原地全部换引用节点(fn="r",品红/左键 focusDefinition 跳定义/无子树/无取出编辑操作),
        其模组组内额外挂一条定义根(fn="d",boxed 定义框+完整输入链,Presenter.boxed=true);nodeId 追加 fn 后缀
        (引用身份=基础id+"r",定义=基础id+"d",左键按定义 id 跳转),tooltip 复用树屏 FUNCTION 文案键;
        跳转/落地增辉/返回按钮经 TreeGraph 通用机制(Session 后退栈)自动获得**。**定义组常显(2026-09-20 用户定稿'管理样板用的界面所有样板都该显示出来,函数也不该点击才出现')**:TreeGraph.setBoxedAlwaysVisible(true)——常显模式下 relayout 不做未揭示 boxed 根的惰性过滤(树屏语义不变,默认关闭);引用节点左键跳转/落地增辉/后退栈两模式照常。**节点=每条样板**(图标=产物,
        tooltip 类型/输入/产物)，**分组=产物模组**(每模组一框,框顶只画图标=该模组创造
        物品栏注册序号getId最小的iconStack——NEVER用Registry.entrySet取首(底层HashMap
        哈希序,AE2曾取错facades);原版=草方块;无自建栏回退logo(ModLogos懒加载
        logoFile,强制线性过滤防噪点)再回退名字;悬停框顶出模组名tooltip)，
        **连线=同模组 产物→输入**(consumer上/feeder下,与合成树"产物上材料下"同构)。
        服务端scanPatterns判型(合成系instanceof;处理样板不存配方id,经crafting/
        PatternTypeInference按产物+输入物品集合反查RecipeSource,类型只进tooltip)
        →PatternDef/PatternLink载荷(按产物+类型排序稳下标,offset分块,links随末块)。
        活性刷新:开界面每2s轮询(refresh=true;tick是final→render时间检查),服务端按
        签名比对未变不重发;刷新携带视口(firstData);离线查看者随请求清理。
        双击就地编辑(2026-09-11,用户定稿"编辑原来的样板"):C2S EditExistingPattern(节点def+
        全序列下标)→部件重扫(scanPatterns现保留与defs对齐的样板定位PatternRef[容器+槽位+
        堆拷贝])按下标命中且内容一致匹配,失配回退按def内容匹配(内容相同的多条样板对编辑等价)→真实样板堆 setItemDirect 进
        同网络样板编码终端的"已编码样板槽"(getEncodedPatternInv——AE2原生编辑链路,槽位变更
        自动loadEncodedPattern装载编辑器;智能编码终端优先,AE2原版编码终端兜底;让位时输出槽
        原有内容placeItemBackInInventory还给玩家)→打开 menu/SmartPatternEditMenu(继承
        PatternEncodingTermMenu,MenuTypeBuilder.buildUnregistered 自建TYPE;屏幕=client/gui/
        SmartPatternEditScreen[AE2编码终端界面原样,两处差异:①init后从children按首行文案
        识别encode按钮换tooltip为"确认编辑/写回供应器原样板不耗空白"——按钮实例在
        WidgetContainer私有映射不可直取;MEStorageScreen的init是public勿降权限;
        ②中键设数量(2026-10-19用户定稿"滚轮调数量是按下而不是滑动"——AE2原版编码终端
        无此交互,滚轮只接滚动条,属本模组增补):中键点处理输入/输出FakeSlot弹自管EditBox
        数量输入框(回车确认/Esc取消/框外点击取消,预填当前数量;手工接管keyPressed/charTyped/
        render不进AE2屏幕子件树),服务端走AEBaseMenu client action setSlotAmount(载荷
        amount<<6|output<<5|idx)写ConfigInventory.setStack(GenericStack)——GenericStack
        API顺带兼容流体槽,数量夹取1..99999;合成3x3(hideAmount恒1)与锁定样板槽不参与],
        样式用AE2原版JSON,原版界面原样——**用户定稿"用它自己的"**:
        两个样板槽正常显示[输出槽全程展示正在编辑的原样板],锁定走**菜单服务端层拦截**
        (clicked覆写:指向两槽的下标全拒+PICKUP_ALL双击收集整个编辑器禁用[会从任意
        mayPickup槽间接抽走];isValidQuickMoveDestination覆写:两槽不作Shift移入目标;
        槽本体保持原版实例,位置/渲染/同步/编码读写全原生。**血泪教训:槽实例NEVER按下标
        替换**——AEBaseMenu的slotsBySemantic语义表仍指旧实例,新槽拿不到样式定位,样板
        画到(0,0)左上角实锤;也别用setSlotEnabled(false)——getItem回EMPTY会让原版encode
        读到空槽去耗空白甚至空转) :encode()覆写=①槽空先回注original占位(连续
        编码也不耗空白)→②原版编码(槽里已是样板→原地替换)→③新样板按内容匹配写回供应器原槽位
        +**立即清空输出槽**(同一动作内完成,客户端同步前——全程样板数不变NEVER多出第二条;
        写回后original更新为最新版连续改连续写;找不到原样板→黄字提示+新样板留输出槽给玩家+
        退回原版行为不切回)→④**编码成功自动切回样板管理总览**(returnToManager:会话带发起方
        部件位,closeContainer关编辑菜单[removed此时槽已空无副作用]→OpenPatternManager重开
        总览,打开即全量拉取新样板立刻可见;编码失败留编辑器继续改)(中途ESC放弃=只回游戏,removed自动回总览已随"改返回按钮"定稿删除);removed()
        覆写=关界面时输出槽内容匹配original或是空白(编码失败原版"退款"产物)就撤回——
        槽锁定只在本次菜单会话生效,拷贝留在部件槽里会被之后开原版菜单的玩家拿走;
        原样板经服务端 PENDING_SESSIONS(UUID→会话记录,菜单构造取走)传入。匹配不到/无编码终端→
        红字聊天提示。
        客户端doubleClickCapable恒true+tooltip "[双击] 就地编辑此样板"。
        左键取出(2026-09-12,定稿:无聊天提示,物品入背包即反馈):C2S TakePattern(同def+index
        匹配语义)→takePattern=matchPatternRef定位→供应器槽setItemDirect清空→
        placeItemBackInInventory入背包(满则掉落;**传入堆会被就地清空**,取名字须在它之前,
        提示恒"空气"实锤——已按用户定稿删除提示)→**立即sendPatternGraph(player,true)重发
        总览**(签名已变→全量推送,节点即刻消失不等2s轮询;视口保持不拉回中心)——移除经供应器
        库存监听自动存档+网络即刻停供。tooltip "[右键] 取出此样板"(黄字)。
        **取出=右键(2026-09-12定稿)**:左键取出须经400ms双击判定窗口挂起(与双击编辑
        同节点并存必然有一方等待,用户实锤"还是需要花点时间");右键不参与双击判定、
        onNodeRightClick立即送达——延迟只剩网络往返;左键改无动作。
        **重建布局滑移动画(2026-09-12)**:setData 恒走 relayout(true),旧位置按 nodeId 接续
        →总览复用同一TreeGraph实例,取出/清单变化后存活节点从旧位滑向新布局(补位动画);
        PatternNode.nodeId 从"清单总索引"改为"产物+类型+同内容序号ordinal"(总索引增删后
        全体移位,身份断裂动画接不上;ordinal按全序列顺序计数,增删只影响同内容组内后续)。
        合成树屏幕重建换组件实例(携带视口机制),无旧位置自然不动画,行为不变。
        手势配对:右键立即取出/双击就地编辑(左键无动作)
        **搜索(2026-09-12,验收期后新需求)**:标题行右侧搜索框(按钮组左边=AE2"搜索在右上"惯例位,
        树屏同款裁剪容器防 EditBox 边框溢出)→过滤是纯视图层(matchesQuery=产物/任一输入的显示名+物品 id,
        小写,nameOf 缓存)——**defs/ordinals 恒全序列**(样板下标与 nodeId 身份不变,编辑/取出/补位动画不受
        影响),连线只留两端可见,空词=全量;文本变化 rebuildFromStore 重筛+requestCenterRoot;2s 轮询照常
        复用同一过滤;E 键守卫(搜索输入中不关屏,树屏同款)。
```

GUI 科幻化(2026-09-13,验收期后用户主动发起的视觉改版;参考 cosmicbroth.com 全息青终端风):
        主题=UiStyle 全换全息青(FLUIX 0xFF00E5D0/PANEL_BG 近实底 0xF00A0E14/PANEL_BORDER 青暗
        0xFF0E7A72/LINE/HOVER_TINT/DIM_TEXT 青灰;**节点状态色是信息层不动**——绿样板/黄hub/
        金截断/品红函数等语义色保留)。标题=`::`前缀+加粗+主题青;图例行尾带 ::NODES:n BLANK:n
        ::BOOT 式状态流(statusLabel,真实数据;SYNC-OK 后缀 2026-09-18 用户定稿删除);批量按钮 tooltip 尾行 `::encode_all(batch)`。
        **图例行定宽=innerW+状态标签缩字号一行(2026-09-18 用户实锤横向溢出面板右缘,次轮定稿"不会缩小字体吗,必须在一行内")**:
        行原为 Sizing.content 自适应,构建时占位::BOOT 刚好放下,树数据到达换成 ::NODES:n BLANK:n(长约3倍)整行溢出——legendRow(screen,innerW)
        行宽定死,legendPair 返回实测宽,状态标签=client/ui/ScaledLabel(自绘无子件,同 GlyphSlotButton 范式;放得下原字号,溢出等比缩小
        drawText scale,NEVER 截断省略号丢数据)吃余量 fixed 定宽(全定宽模式同标题行,NEVER fill 弹簧)。
        **面板背景=Surface 链 flat+outline+HoloPanelDecor.holo()**(owo Surface.draw 保证铺满整个
        组件——组件子件方案因布局/覆盖问题实锤失败多层,勿再用;绝对定位装饰层会被 vanilla 容器屏
        背景层盖住)。HoloPanelDecor=checkerboard 网格交互(1:1 复刻 cosmicbroth/checkerboard 的
        /_nuxt/B4JBhoPa.js 算法):静态 4% 暗青网格线(GRID=18)+鼠标经过新格子触发 3×3 邻域随机
        点亮(Math.random()>0.5)+每帧 alpha 衰减,**无持久足迹**;亮格峰值 alpha=0.3(用户四轮调淡
        1.0→0.6→0.45→0.3),边框画在格线整数位(相邻格子共享一条线,画在格内会出双线);屏幕 render
        每帧喂 HoloPanelDecor.mouse(x,y)。**静态网格交叉点勿双重叠加**(同日实锤"网格端点有点":
        横竖两条半透明线整条叠画,交叉点亮一档成点)——横线整宽+竖线分段(跳横线已占的 1px 行)。
        树屏布局重排(同日,"这块区域的组件布局重新设计"):旧版搜索行+存储网格挤 162px 窄列居中
        (搜索框仅 65px,宽面板两侧大片留白)——新版:**工具行全宽**(搜索框吃满左侧余量=innerW-88,
        65px 保底;目标格/空白样板/禁/批量 4 枚 18px 按钮贴右缘)+**底部作业坞 bottomDock**(网络
        存储+玩家背包移到底部并排,各带 ::区块标签;innerW≥332 并排否则堆叠回退)+页脚分隔线与
        header 分隔线对称(holoDivider 共用);树画布换来约 50px 高度。fixedBudget 同步重算:
        并排 157/堆叠 226(总值;代码注释里 83/152 是其中底部坞分项)。并排判定已收敛为
        SmartTreeScreen.wideBottom(innerW) 单一权威(build 预算与 bottomDock 共用,2026-09-13
        评审整改——此前两处谓词重复须人工同步,失谐是实锤过的回归类别)。
        检查卡(InspectorCard,同日用户构想的 inspector hover card):树视口右上角绝对定位悬浮——
        收起 26px 小方框(目标缩略图),悬停展开为旋转 3D 模型+参数五行(名称/ID/网络存量/树节点/
        配方锁定,全真实数据,SmartTreeScreen.refreshInspectorData 在 onTreeData/onStorageItems 刷新)。
        **命中区=isInBoundingBox 覆写按可视框算**(owo ParentComponent.childAt 与 NodeClicks 让位守卫
        都走它,两处口径天然一致——组件本体尺寸恒为展开尺寸,不覆写则收起态透明区会挡树画布交互)。
        3D 渲染走 owo ItemComponent 同款管线:renderBuffers().bufferSource()+立即 endBatch,
        链=translate(x,y,100)→scale(s,s,1)→translate(8,8)→**旋转插这里(此平移点是物品16px空间的
        中心,旋转绕它)**→scale(16,-16,16)→renderStatic(GUI 上下文,0xF000F0);**链首平移点语义=物品
        视口左上角,不是中心**(首版当中心传→模型右下偏 sizePx/2 压住参数行,实锤;居中须传
        cx-sizePx/2);方块 BlockItem 用 3D 光照自转(25°/s),扁平物品平面光照静置(侧对不可见);
        Lighting 结束态复位 setupFor3DItems。引线标注 drawCallout=模型外接圆扇形锚点(-75°..+75°,
        2px 实心青点)→Bresenham 斜段→弯点水平段→文字(示意图核心形态);tooltip(List.of()) 有重载
        歧义——须 Collections.<Component>emptyList() 显式类型见证。v3 精修(用户实锤"太简陋"):
        取景环(Bresenham 圆+四向刻度)+扫描线底纹替代色块光晕;引线统一 45° 斜段(锚点=弯点沿45°
        步进与环外接圆首个交点——anchorOnCircle,行与中心同高走水平段),锚点3px实心青+白心,文字端
        竖刻线;页眉=加粗::标题+脉冲指示灯(正弦呼吸260ms)+TGT-xxx 序列号(id哈希稳定);页脚=
        ::SCAN OK/NO TARGET+ROT 实时自转角;参数两段式(暗标签0xFF5F7480+亮值),ID 去 minecraft:前缀。
        **目标格并入检查卡(同日用户定稿"重复的合并掉")**:工具栏目标格(targetItem 字段已删)删除,
        检查卡收起框=新目标格——EMI/JEI 拖放投放区 getTargetSlotBounds→card.targetDropBounds()(收起框
        26px);**拖放期间(按住左键且非画布平移)draw 强制收起**——投放目标稳定不因悬停展开而移动;
        搜索框随之加宽(按钮 4→3,searchW=innerW-3*(18+4))。**收起框两个实锤修(同日)**:①缩略图
        没显示=收起态把屏幕绝对坐标 bx 当组件内坐标传 renderModel(内部再加 this.x)=两倍偏移出屏;
        ②收起框越出面板右边框(截图像素实测:框顶/底边线跨过面板右边框~64物理px)——几何重构:
        收起框画在**组件左上角**(不再"168宽组件右上角再减26"的心算),定位从 treeArea 实际宽度
        反推(contentW+2-WIDTH-1,右缘贴树区右边留1px不压边框线,用户定稿"贴着右边");renderModel 的 cx/cy 恒为组件内坐标。
        **树区悬浮件 NEVER 套全尺寸覆盖层**(2026-09-14 双实锤定稿):owo 的 tooltip 候选链按
        isInBoundingBox 遍历(非 childAt,childAt 穿透无效),盖在画布上的全尺寸层永远排链末端把链
        截断,树节点 tooltip 全部渲染不到;悬浮件(收/WUT/检查卡)各自绝对定位直接挂 treeArea 即可
        (覆盖层唯一用途"流式右对齐检查卡"早被否决改绝对,层已纯遗留拆除)。**定位终稿=树区悬浮控件覆盖层**(2026-09-13 实锤链:手算 absolute x 两版越界/不贴边→
        relative(100,0) 更飘出面板到屏幕角落[截图像素实测 673,16 逻辑,与任何推算都不符,根因未明]→
        终稿:treeArea 里放一个**占满树区+锚原点(absolute(0,0))的覆盖层**,"收"/WUT 照旧绝对定位住层里
        [原点相同视觉不变],检查卡作**流式子件由布局引擎右对齐贴右**(同标题行按钮贴右机制)——
        覆盖层不挡画布:树视口输入全走 NodeClicks 屏幕级直路由不经 owo childAt;悬浮件贴边
        NEVER 手算坐标,FlowLayout 构造器 protected 不可匿名继承)。**"怎么改都不动"真相(同日四轮实锤后破案)**:
        四版定位(absolute contentW-168/±2px/relative100/overlay流式右对齐)数学等价——动的从来只是 168 宽
        组件的整体右缘,而**可见的收起小框画在组件哪个角**才是决定它离右边多远的真变量:曾误把小框从
        组件右上角挪到左上角→小框恒悬在离右边~142px 处(组件右缘仍贴边,肉眼只见小框);终稿=小框恒画
        **组件右上角**+组件由 overlay 流式右对齐,小框贴面板右边(差~4px 内边距)。首张"越界"截图的真凶
        =图标双重偏移飞出面板(框本身一直没越界)。**教训:改"位置不动"类 bug 先确认可见元素相对组件的
        偏移,再怀疑挂载定位;多版方案先验证是否数学等价再上**。**终稿架构=拆分(用户问"非得同一个组件吗"点破)**:
        组件本体**就是 26px 小方框**(真实边界=可见边界,普通按钮无异,isInBoundingBox 覆写/双态/expanded
        标志全删),展开检查卡=draw() 里的**纯绘制层**(悬停小框时向左下画,只画不收输入,卡片右上角=小框
        右上角);悬停判定直接用 draw 的 mouseX/mouseY 对自身 26px 取内含(不依赖 owo mouseEnter);
        拖放期间(左键按住且非画布平移)不画卡,投放区=自身边界恒稳。renderModel 带 baseX/baseY 绘制基点参数(小框/卡各传各的基点)。
        **悬浮件绘制层抬升 z=300(2026-09-18 两连实锤:检查卡展开①被节点物品盖住②数量角标浮在卡上)**:树画布的物品
        3D 模型写深度(前向面 z>0),悬浮件的 2D 填充/文字在 z≈0 会被底下重叠的节点图标穿透压住("物品靠 3D 深度幸存"
        教训的背面);数量角标 StackSizeRenderer 固定 z=200(沿袭原版/AE2"装饰文字在物品上方 200"惯例)——抬 200 会
        与之撞层(同深下文字后落盘,角标反浮卡上)。GuiGraphics.fill/drawText 都吃 pose 矩阵(含 z 平移,源码 301 行实锤),
        draw 开头 pushPose+translate(0,0,300) 全组件生效。**GUI z 层表:0=2D 树内容 / 150~166=物品模型（原版 GuiGraphics.renderItem 把物品平移到 150 起画——不是早先记的 ±30，2D 填充想盖住图标必须抬到 166 之上；GUI 填充 RenderType.GUI = LEQUAL<b>且写深度</b>，之后更低的绘制在已画区域被剔除）/ 200=数量角标 /
        300=树区悬浮件 / 400=tooltip**。树区其它悬浮件(收/WUT 按钮)若同症状照方抓药(角标压不到它们,但物品模型会)。
        **展开卡交互占位(2026-09-18 用户实锤"卡底下的组件还能交互"后补上,评审遗留项清账)**:纯绘制层的卡没有组件边界,
        占位由 InspectorCard.interactBounds() 对外声明(展开=卡矩形,收起=18px 小框)——①NodeClicks.insideCollapseButton
        (点击让位守卫)与 mouseScrolled 都改用该区域(展开时卡底下不可点/不可缩放,顺带"收"/WUT 上滚轮也不再瞎缩);
        ②TreeGraph.setHoverBlock(屏幕供给矩形,复用 branchNav 同款阻断模式)卡底下不触发节点悬停/机器框展开/分支导航/tooltip。
        拖拽从卡外起手拖过卡区照常平移(拖拽状态由起点点击建立,起点已被守卫挡住)。
        **小框尺寸终稿=ItemSlot.SIZE 18px**(用户实锤"框比按钮大一圈还放同样位置肯定出去了"——26px 独大是
        越界观感根源):图标 16px 内缩 1px 同 ItemSlot 观感,小框括号缩短(5px,大卡 8px——drawFrame 按宽自适应);
        右边距 6=小框右缘对齐工具行最右按钮右缘(treeArea 比 innerW 宽 6)。**overlay 流式右对齐实锤失效**(拆分后
        框作 overlay 唯一流式子件被排到左上角压"收"按钮,截图+日志双确认;成因未明,centered() 同款 alignment 正常
        ——勿再对本场景用流式贴边);终稿=小框绝对定位 x=树区宽-6-18(组件=可见框本体,定位即所见)。定位诊断 info
        日志一行(排障期临时,定稿后删)。**全息装饰推广到全部界面(同日)**:HoloPanelDecor 抽出
        paint(GuiGraphics,x,y,w,h)(GuiGraphics 是 OwoUIDrawContext 父类,Surface 路径/vanilla 屏直调
        一份实现两用);管理总览=panel.surface 链追加 holo()+render 喂 mouse;样板缓存(vanilla 容器屏,
        无 owo Surface 通道)=自持 HoloPanelDecor 实例 renderBg 直调 paint(槽位框之下)+render 喂 mouse;
        黑名单弹窗 content.surface 追加 holo()。**点亮状态每面板实例自有,勿改回静态共享**(2026-09-13
        评审实锤:弹窗是挂 uiRoot 的 OverlayContainer,与宿主面板同帧共绘——共享数组每帧两次重建互相
        清空、衰减失效恒亮,"同刻只有一屏可见"对弹窗场景不成立;holo() 返回 HoloPanelDecor、paint 为
        实例方法,仅鼠标坐标保持全局静态喂入)。
        **收/禁按钮图标化(同日用户定稿"文字替换为图标")**:GlyphSlotButton 重构为矢量图标版——
        IconPainter 画师接口+CHEVRON_UP(实心像素三角▲=折叠向上,9宽4高)/PROHIBIT(Bresenham 圆环+45°
        斜杠=禁示🚫)两个内置画师,槽位底/描边/悬停换肤逻辑不变;收=青三角(悬停白),禁=红禁示(悬停亮红)。
        像素图元(Bresenham 线/圆/描圈/矩形描边 outline)已收敛单一权威 **client/ui/PixelShapes**(2026-09-18;旧"各自私有副本勿合并"的顾虑
        是防 widget→业务反向依赖,纯 MC/owo 工具类无此问题——LoadingIndicator/InspectorCard/GlyphSlotButton 三份副本已删,
        ARGB alpha 合成同理收敛 **client/ui/Argb**;后续像素画法/颜色合成的修正只改这一处;**NEVER 开泛用 utils/ 大杂烩目录**,
        定向工具类进 client/ui 与按目的分包惯例一致)。
        **2026-09-24 死代码/重复清理**(compileJava 验证,零行为变更):LawOfCyclesData 整类删(旧"圆环之理"加载动画数据,
        2026-09-19 换彗星点环后成孤儿——FINAL_SPEC.md 仍是历史规格权威)、multiRecipes 写-only 参数链整删(RecipeOption record
        随之消失,resolve 现为 8/12 参——"9 参陷阱重载"小债部分了结)、TreeGraph.lastClickAnchor/PixelShapes.traceCircle/
        Argb int 重载删;**AmCompatibility.materialSpecOf 保留**(AGENTS 已载明"API 保留备树/收割侧将来用",误删已回退)。
        重复收敛新权威:RecipeSource.mergedInputs/representativeItems/findExternal(样板输入组装六处+收割反查双胞胎)、
        SmartTreeHandlers.withAccess(五个管理终端 handler 定位骨架)、ScreenWidgets.searchBox/clipSearch/guiBounds/eKeyClose
        (三屏搜索框/两屏面板边界/E 键守卫)、PixelShapes.outline(槽位框/面板框描边四处)、PartPatternEditor.openEditorMenu/
        writeInputs、SmartTreeScreen.blankPatternCount、ScreenWidgets.holoDivider 转发 UI.Divider。
        收起图标=**轮廓折叠箭头∧**(1px细线顶点2px双臂外扩,10x5)——实心三角版被用户实锤"太丑"已弃。
        **搜索框画布失焦(同日实锤"取消聚焦有问题")**:画布点击走屏幕层直路由绕过 super.mouseClicked
        里的 updateClickFocus,owo 焦点系统不知道点击发生——搜索框恒持焦点吸键盘(E 关不掉界面);修=
        画布消费的点击后 rootComponent.focusHandler().focus(null,MOUSE_CLICK)(focus(null) 是
        updateClickFocus 点空处的官方路径;BaseOwoHandledScreen 无 focusHandler() 访问器,经
        Component 接口公开的 rootComponent.focusHandler() 取共享实例)——树屏/管理总览两处同修。
        **评审整改(2026-09-13,code-review 五轴评审后修 4 项 Required)**:①HoloPanelDecor 点亮状态
        实例化(见上);②wideBottom 收敛单一权威(见上);③检查卡 26px 陈旧注释×3 清正为 18px
        (COLLAPSED=ItemSlot.SIZE),build() 里废弃的"流式右对齐"注释段与 overlay 无效的
        horizontalAlignment(RIGHT) 一并删除——矛盾注释堆叠会误导下个会话,本项目注释即单一权威;
        ④PatternCacheScreen/HoloPanelDecor 内同包类全限定名改短名。**评审遗留 Optional(未做,见此勿重复
        发现)**:空白样板/存量计数三处近重复(updateBlankPatternSlot/refreshInspectorData/状态行)+
        状态行 BLANK 不随 2s 存储轮询刷新(槽位图标每 2s 变、状态行滞后);InspectorCard.draw 每帧重设 tooltip
        (小分配,可改为状态变化时更新)。
        本地发布包:./gradlew build → build/libs/ae2intelligence-0.1.0.jar(localRuntime 联调依赖
        不进产物已验证);定位诊断日志已随定稿删除,勿再往发布构建里留临时日志。

## 关键设计决定（血泪换来的不变量，勿轻易推翻）

1. **机器行 = 同材料配方分组**（dedupeKey：材料+产物+数量）+ **EMI 分类工作台位并列**（并查本行**全部**类别，如熔炼+高炉，Mek 熔炉只登记在熔炼类别）。机器框**默认收起只显示选中/首台**，悬浮整行展开全部（每 3 个一行折行；500ms 宽限、禁浮层；**展开 = 位移覆盖而非重排，2026-09-18 用户实锤"节点乱飞/线乱跳闪烁"后定稿**：布局恒为收起态规范几何——`TreeLayout` 已删展开参数，展开/收起 NEVER 触发 relayout；位移场 `TreeGraph.expandAnims`（ExpandAnim：ΔW/ΔRows + 右翼/后代两个集合）由单一进度 p（160ms ease-out）驱动——右翼邻居 x+=ΔW·p、展开行后代 rowOffset+=ΔRows·p、其余节点零位移，框体宽高（boxWidth/boxHeight 插值）与格位可见性（slotVisible）同一 p——空间腾多少框长多少，任意瞬间几何自洽：不压邻居、框底与子行永不倒挂（连线倒挂守卫不触发）；悬停换行=旧场回收+新场铺开同帧纯函数叠加；carry 命中重建 p=1 稳态场不播过渡。**勿复活重排方案**（对称重定心级联=大量无关节点移动、框体瞬跳 vs 邻居缓动=过渡期压叠、子行在框内起步=连线被倒挂守卫藏掉闪烁——三重乱源两轮实测实锤；锚定坐标架的第一版修补也不够，已随重排一起删）；参考 Moen 轮廓法/incremental layout（yFiles/GoJS 的 partial layout 同思想，无可引入的 Java 库——ELK 是全量 Sugiyama 反而更乱））：选择是**两段式（S-43，2026-12-13 用户三轮定稿=遮罩、四轮去色）**：**未选分支的机器行整行盖遮罩**（**无色透明、不绘制**，只拦点击——经 `Presenter.optionsInteractive` 注入，SmartTreePresenter 覆写为 `NodeGestures.machineSelectable`；遮罩带色版已撤：首版用 0x96 面板底压暗图标，被否"遮罩不要加颜色 应该无色透明"）——机器**照常悬浮展开**（玩家要看得见有哪些机器才好判断分支合不合适），tooltip **照常报出悬停的机器名**（同轮实锤"鼠标悬浮在机器上应该可以看到机器的名字"——首版把被遮罩行的悬停目标整个掐掉是错的：TreeGraph 只拦 hitOption 与图标级悬停高亮，hoveredOption 照常记，NodeTooltipTest 守着），但图标不可点/不可中键/无图标级悬停高亮，**点击遮罩任意位置=选用此分支**；分支选定后遮罩撤走，**机器图标=机器级入口**；**"分支已选定"= 父节点带 recipeId**（资格单一权威 `NodeGestures.machineSelectable`=pickParent 非空 && singleRecipeGroup：树已收拢到该分支或本就单配方组，两种情况都没有分支可选）。**NEVER 用"任一槽 selected"判分支已选**（2026-12-13 实锤"没选择分支的时候还是可以交互"——我上版就是这么写的：`TreeEntries.machineSlots` 对单配方引用行的槽恒标 selected[onlyMachine 默认选用：只有一条熔炼配方、框里却并列熔炉/Mek 熔炉的行]，多分支 hub 下未选分支的行照样全亮→被放进机器级→点图标=本地翻机器+服务端把分支和机器一起写进记忆并整树重发，客户端却按"纯本地不重发"处理没有视口准备→"未选分支还能交互+视图错乱"两个现象同一根因）。未选分支的单机器行同样盖遮罩（点击=选分支）；tooltip 列出该分支全部机器+"[左键] 选用此配方"。**被否决的中间版勿回退**（同日）：①图标无动作但照常展开、要求点框内空白——实锤"没法选择多机器的分支了 依旧会展开 但是没法点击了 悬浮会有高亮"；②"未选分支只显示第一台不展开"（她自己提的替代方案，随即自己否决"如果我不知道机器有哪些的话 我怎么知道这个分支是否合适"）。回归测试 `client/gui/tree/NodeGesturesTest`。**单配方组例外**（`SmartNodeData.singleRecipeGroup` = 父节点带 recipeId）：没有配方可选——机器图标直接机器级选择、空白无事件。
2. **选择双层**：配方级（分支收拢）+ 机器级（`#sel` 第4列，`SelectRecipe.machineId`，协议 v4）。优先级：显式机器选择 > 唯一机器默认/配方级高亮。换配方自动清机器选择。**单配方组 NEVER 写配方选择**（空语义；点机器只记机器选择，写了节点会误挂"左键恢复全部配方"提示——2026-09-10 实锤，`RecipeSource.groupCount` 判组）。
3. **"收"按钮 = 纯客户端视图折叠**：按配方层收起（物品偶数层/机器行奇数层 → 上限恒落奇数层），不发包不持久化、新树数据到达即复位。**历史上曾做成服务端 viewDepth 截断（持久化+金色截断态+会卡死在0），已整删——勿恢复**。
4. **全局记忆(SmartTreeMemory) = 唯一权威**（配方选择/机器选择/截断/样板展开/机器黑名单）；部件 NBT 字段只是处理器同步写入的镜像。**禁止恢复"播种"机制**（会把部件旧数据复活进记忆）。截断取消必须按记忆 toggle 结果整体设置两侧（防"取消要按两次"）。
5. **视口**：换目标（根物品变化）→ 重置+整树适配；同树更新 → 携带旧视口；拖拽**完全自由不钳制**（用户要求）。用户动作（选配方/截断/拉黑）触发的重发**不重定位，结构变化类才锚定到被操作节点**（`markUserAction(anchorViewport)`——**机器级选择 2026-10-18 起根本不重发**：行集合不变、节点不动，重发的整树重建反而害——悬浮展开框收回再弹出（闪烁）、视口被拖动、高亮变化被闪烁吞掉像"点了没反应"（用户实锤三连"选择机器没反应/视图跳动/展开框闪烁"）。现链路=客户端 `applyMachineChoiceLocal`（更新 machineChoices + 就地 replaceAll 该父全部机器行 MachineSlot.selected + `TreeGraph.refreshOptions()` 重建行内选项快照——选项个数不变几何不动零动画）+ 服务端 handleSelectRecipe 同条件（记忆里配方选择==载荷配方 id——单配方组选择恒空语义同理）只写记忆跳过 resendTree，两端口径必须配对改；结构变化类锚定 2026-10-22 收敛为[选配方首击/拉黑/解锁]——截断与样板展开/收起改纯携带视口(markUserAction(false)：删的是本节点下方子树、节点自身不动，锚定拉回点击位反而整屏平移观感即'视图重置'，用户实锤)；分支导航下拉(分支导航列表)触发条件 2026-10-22 加 Presenter.childrenAreBranches 守卫(默认 true 不伤管理屏；SmartTreePresenter 覆写排除配方/机器行——其子行全是材料，材料恒全显后 >6 格配方悬停必弹'材料→材料'垃圾列表，用户实锤'分页的列表预览根本没法看')。锚定保留类：收拢后布局坐标大漂移，裸携带旧 pan 指向空白——`TreeGraph` 记最近点击锚点 ClickAnchor[nodeId+点击屏幕坐标，onMouseClicked 全部真实点击路径 recordClick]，rebuildTree 在 !rootReset && pendingUserAnchor[只窥读，消费仍在 onTreeData] 时把旧实例锚点交新实例 `requestAnchorViewport`，下一帧 draw 平移补偿把节点中心拉回点击位置；锚点不在新树=保底携带 pan）——收割级联标记会在服务端"全部已知不重发"后滞留 true，不区分来源会把每次点选误判成收割重发而拉回居中（用户实锤过的回归）。**居中语义（2026-12-13 用户定稿，`SmartTreeScreen.centerOnNode`+`TreeGraph.requestCenterNode`，优先于点击锚定）**：①选中分支（点击未选分支机器行的遮罩 / 分支节点——配方级选择）→ 重发后当前分支（被点行）对齐**视口中心**——收拢后它是视线主体，拉回点击位会偏在角落；②中键拉黑机器预判分支消失（`machineBlacklistKillsBranch`：行内同图标槽外无别的机器，与 TreeEntries 槽过滤同口径；无图标槽退配方 id 键走服务端过滤、组内候选客户端不可见保守判消失）→ 重发后**上级物品节点**（pickParentItemId）居中；分支保留维持点击锚定。居中目标坐标在 draw 施放时按 canvas.originX/Y+width/height 算（TreeGraph 非组件无自身 x/y——首版编译实锤）；节点不在新树保底携带 pan。
6. 服务器配方索引全局缓存（按 RecipeManager/RegistryAccess 引用失效，数据包重载自动重建）。**候选排序 S-54（2026-12-11 用户定稿"原版与模组自身的合成表优先"）**：多分支物品节点的候选序=层级(千位)+模组亲和(个位,同 ns 输入材料数)降序稳定排序(RecipeSource.candidateScore→eligibleCandidates L.sort)——2000=原版配方(recipeId ns=minecraft);1000=本家(判据 a:typeUid[vanilla=配方类型 id/收割=查看器分类 id] ns==产物 ns 即模组自家机器,或判据 b:全部输入 ns∈{minecraft,产物 ns});0=跨模组桥接。组内机器并列/分支导航/批量"首分支默认"全吃候选序自动跟随;同分保序;化学品链机器行不在此列(MaterialSubject.branches 按收割表序)。
7. **查看器二选一分派（client/gui/browser）**：EMI > JEI > Noop；`RecipeBrowsers` 的 holder 内部类隔离类加载（缺谁不加载谁的类，防 NoClassDefFoundError）。收割编排 `TreeHarvest` 与查看器无关、两实现**共享一份判定**（备份分支旧版有"物品行无摘要误判"缺陷，勿复活）。JEI 侧无 byOutput 索引 → 首次收割全类目扫描建"产出→配方"全量缓存，由 `RecipesUpdatedEvent` 失效（进世界//reload 重建；JEI reload 不换 runtime 实例，按实例失效不够）。外部配方 id 前缀 `jei/` 是历史命名，EMI 实现也在用，**勿改协议**。
8. **转化配方的流体环境 = AE2 一等流体材料（禁止水桶化）**：AEKey 空间里物品与流体平级，处理样板原生支持流体输入（GenericStack(AEFluidKey.of(fluid), 1000mB)，AE2 样板终端能直接显示/编码）。树协议第 15 列 `fluid` 标记该叶子（stack=空、label=流体id 仅作展示层门控），客户端按真实流体贴图+tint 渲染、tooltip 显示流体名；双击配方节点编码样板时 `PartPatternEditor` 追加流体输入槽。**水就是水流体，与水桶无关——任何"转桶形态/展开桶获取链"的方案都被用户明确否决过，勿再做**。收割的机器配方同样收流体输入（ExternalDef.fluidInputs "流体id 毫桶数"）→ 流体叶子 + 样板输入（如 Mek PRC 的 10mB 水）。
9. **机器配方的材料三分 + MaterialSpec 统一**：非物品材料一律用材料键 `MaterialSpec("键空间:id 数量")` 贯穿全链路（树协议第15列 material/渲染/tooltip/截断/样板编码/收割），键空间目前 fluid/chem。**新增材料类型的契约（三步，事件/协议/handler/记忆零改动）**：1) `MaterialSpec.KINDS` 登记键空间 + `toGenericStack()` 加编码分支（怎么进样板）；2) 客户端 `gui/browser/MaterialKinds` 注册一个描述符（标题/图标绘制/tooltip 附加行/harvestUpstream）；3) 若有生产配方源：收割侧实现 `RecipeBrowser.harvestChemicals` 对应逻辑发 `ChemicalRecipes`（载荷带 kind 列）。流体 → AEFluidKey；化学品需装 **Applied Mekanistics**（modid **`appmek`**，不是包名 mekae2）——它是 AE2 第三键空间（`MekanismKey extends AEKey`），`compat/AmCompatibility`（holder 隔离降级）构造 GenericStack。ATM10 气体进样板靠 AM，与查看器无关。
12. **画布/树 = 通用组件（client/gui/widget），与业务无关**：`CanvasComponent`（视口状态+拖拽输入机+滚轮缩放+点击仲裁，平移零钳制）+ `TreeGraph<T>`（深度序列→父子树→保留带布局→绘制/命中/悬停/行内选项展开动画/双击窗口）。业务注入两接口：`Presenter<T>`（图标/文字/颜色/角标/选项/tooltip/paint 自绘/nodeId/doubleClickCapable）+ `Listener<T>`（左/右/中/双击四手势回调，机器图标点选并入左键 option 参数）。widget 包**零 ae2intelligence 业务 import**（只有 MC/owo），业务适配在 `SmartNodeData`（视图模型+身份键 key+NodeKind）/`SmartTreePresenter`/`NodeClicks`。改组件时不得反向 import 业务；改业务呈现只动 Presenter/Listener。
13. **身份键 + 手势资格 + 合成 id 三个单一权威（防散改漂移）**：`SmartNodeData.key`（TreeEntries 组装时一次算好：物品=物品 id、材料=`spec.truncationKey()`）——截断/选择/解锁/拉黑/双击身份全部消费它，**禁止再在事件代码里重推**；`NodeGestures`（blacklistable/doubleClickCapable/branchSelectable）——点击行为与 tooltip 提示必须共用（历史上 tooltip 双击提示条件与实际资格漂移过）；`ChemRecipeIds`（`ae2intelligence:chem/<hash>` 方案，解析器构建/编辑器反查/客户端嗅探三处共用）。**双击身份 nodeId 对化学品配方机器行 = key+"#"+recipeId**（机器行图标物品相同，不拼配方 id 会误判同节点）。
14. **材料键 = 自描述前缀形态（v7 起）**：`MaterialSpec.truncationKey()` 返回 `"键空间:id"`（如 `chem:mekanism:hydrogen`，≥2 冒号）；物品 id 恒单冒号——服务端凭形态路由物品/材料通道（`MaterialSpec.isMaterialKey`，`ToggleTruncation` 已去 boolean、`handleSelectRecipe`/`applyMemory` 不再注册表嗅探），材料 id 撞物品 id 不会误路由。旧存档未加前缀的化学品截断/选择键按"既非材料键也非注册物品"**一次性作废**（有意为之）。材料配方暂存 = `part.materialRecipes`（键空间→材料键两级分组），解析器材料主体（`MaterialSubject.branches`）按 `spec.kind()` 查表上溯。
15. **机器黑名单（SPEC S-20，协议 v8）**：键 = **机器物品 id**（2026-12-13 用户两轮实锤后定稿"拉黑的实际上是当前分支而机器没被拉黑"——旧键配方 id（配方路径槽）/物品 id（工作台位槽）混用：中键配方槽发配方 id=连分支一起拉黑，且黑名单弹窗按物品渲染配方 id 解析不出物品、图标显示不对；现中键一律发 `NodeGestures.machineBlacklistKey`=槽图标物品 id，拉黑熔炉后熔炼分支保留高炉等其它机器，无图标槽退回原键兜底）：交互三处——机器图标/机器行整体（**均须分支已选定** `machineSelectable`——未选分支的机器行整行盖着遮罩，只允许点遮罩选分支，见设计决定 1；2026-12-13 定稿"未选择之前应该给节点区域加一层遮罩 点击遮罩就不会有任何问题了"）/单配方组物品节点（`singleRecipeMachineBlacklist`，拉黑键=`SmartTreeScreen.firstMachineKeyOf` 从 rows 找子机器行首个非空 methodIcon[recipeId@typeUid@icon 第三段]，无图标退配方 id——2026-12-11 定稿"对单机器的节点拉黑机器"）；过滤层——客户端 `TreeEntries.machineSlots` **配方槽+工作台位槽都按图标物品过滤**（行内还有别的机器则分支保留；行槽全黑→整枝跳过[复用 S-52 skipDeeperThan]，父 hub 分支计数服务端算的极端时虚高可接受）+ 服务端 `eligibleCandidates`/化学品机器行（配方 id 键历史兼容保留）；存储 = 记忆 `machine_blacklist`（#mbl 头行下发）；移除 = 黑名单弹窗 toggle（顶部搜索框按物品名/id 即时过滤，纯视图层）；拉黑**不清**选择记忆（选择回退配方级高亮）；**物品黑名单通道保留**=hub/叶子中键或任意物品节点 Shift+左键，tooltip 两提示互斥分派防错误提示。
10. **SmartTreeScreen 必须是容器屏**（`BaseOwoHandledScreen<FlowLayout, SmartTreeDummyMenu>` + 空菜单）：EMI 1.1.24 NeoForge 的侧边栏初始化/渲染/输入全部硬编码只认 `AbstractContainerScreen`（ScreenMixin/ContainerScreenEvent/MouseMixin 都有 instanceof 检查，bounds provider 注册了也白搭——非容器屏 addWidgets 根本不会被调）。（历史坑：基类内部类 `SlotComponent` 曾遮蔽同包的 ours 逼出全限定引用——已改名为 `ItemSlot` 根治。）
20. **函数定义组惰性渲染 + 返回钮移位（2026-09-14 用户定稿；2026-09-20 补例外：管理总览走 boxedAlwaysVisible 常显——管理界面职责是陈列全部样板，不隐藏；树屏语义不变）**：定义组（boxed 根）默认**不渲染**
        （relayout 过滤未揭示的 boxed 种子——布局/绘制/命中全无，主树独占画面），**首次点击其引用**
        （focusDefinition）才放行+重排+飞过去（revealedDefs 按 nodeId 记忆——**住在 TreeGraph.Session 跨重建存活**（2026-09-19 起 Carry 机制整体废除,见下）,2026-09-18
        用户实锤"在函数块里选机器配方导致函数块隐藏":树屏重发换新 TreeGraph 实例,reveal 集合不带走=定义组全部回到未揭示
        被藏掉,与 expandedHubs 同款携带,须在 relayout 前就位）；**首次揭示=场景变化:
        relayout(false) 整段落位不播推让动画,下一帧立即起飞(2026-09-18 用户实锤"首次点函数画面乱跳"——
        播变形动画时 lerp 与展开位移场各写各的 x 互相覆写,layoutAnimating 完成检测被叠加量糊住永不收敛,
        pendingFly 死等到宽限过期+展开收回才起飞,画面三段乱跳;配套统一收敛:draw 头部先算 overlayDx/overlayRow
        叠加量(TreeNode 字段),lerp 朝"规范+叠加"逼近,非动画但叠加在场则直写合成位,relayout(false) 显式终止在途动画)**；
        返回按钮（←图标）改画在**跳转落地定义框的右上角**（HUD 定位钮左侧版已删;锚=jumpTargetNodeId 跨 relayout
        重绑,后退栈空清锚）,Alt+← 仍在。**后退定位 2026-10-19 修正(用户实锤"函数里再跳函数后点返回定位不对")**: goBack 退回定义框时按该框**当前**包围盒重定心(animateCenterToBounds,与跳转落地共用)而非恢复原始 pan 快照——二级跳转首次揭示新定义组,定义带按种子序垂直堆叠,新组排在当前框之前时把当前框整体推移,快照 pan 指向旧布局位置恢复即错位;主树恒在定义带最前不动,fromBoxId=null 快照仍精确恢复。**后退按钮随落点重锚(2026-09-18 用户实锤"二级跳转后退按钮该出现在一级函数框上")**:
        后退栈条目 JumpBackEntry=视口快照{zoom,panX,panY}+跳转前所在定义框id(null=主树)——goBack 弹栈后按条目的
        fromBoxId 重锚按钮(退到哪个框锚到哪个框;退回主树清锚),多级 A→B 后退一步按钮正确落在一级框 A 上。
        **返回按钮终稿=10px小角标住定义框header带右端(2026-09-18用户明确要求"函数块里要有header块,把返回按钮放在里面")**:
        header带=functionHeaderH(≥12px,空间取组件间隙行,框内节点不让位)+本色稍浓底(**无底缘分隔线——2026-09-18用户定稿删,
        浓淡对比分隔即可;无文字标签,用户否决"::定义"字样——自作主张加的,谁让加的删了;Lesson:装饰性文字标签别自作主张加)**;
        16px满按钮住隐形题条带版/挂框外版/无header骑框角版均被否。
        **落地高亮终稿=框体自增辉 drawHighlightFlash(前4秒恒亮+最后1秒淡出,共5秒,2026-09-18用户定稿"持续5秒")**:框底叠本色
        增辉(~40%透明)+描边叠白(白热),GitHub锚点闪高形态——不加任何新形状/动效。**被否决史勿回退**:①2px粗品红满框矩形脉动(错位+丑
        ——错位根因是三处各算各的框几何,已收敛单一权威functionBoxScreenBounds:绘制/按钮锚定/高亮三方共用);②对齐后1px外沿光环正弦呼吸
        (仍丑——脉动本身的问题);③目标锁定角标收拢+扫描线(丑——新形状+动效是<b>加戏</b>;Lesson:高亮只改"已有元素的亮度",NEVER引入新形状);
        ④1600ms短衰减自增辉("和没有一样根本看不出来")。
19. **分支导航下拉（2026-09-14 用户新增，同日升级 JEI 风格；2026-09-20 补关闭延时分定稿）**：子分支 > 6 的节点悬停时右侧弹出
        全部分支列表（BRANCH_NAV_THRESHOLD）——行 = **JEI 风格迷你合成表**[机器图标][材料图标…]→[产物]，
        机器取分支首选项/材料取子节点物品/产物取 hub（无图标信息的分支回退文字行）；点击条目
        flyToSubtree 飞到分支子树中心；列表矩形=顶层冻结区（下层节点不悬停不展开,画布 tooltip 让位）。
        **关闭延时(2026-09-20 用户实锤'列表没办法移动上去会消失'+定稿'移出之后加个关闭延时,移入列表就取消')**:
        节点与列表间有空隙,鼠标穿越时既不在节点(悬停丢失)也不在列表矩形(保持判定失败)列表当场销毁;
        现 drawBranchNav 头部状态机 branchNavCloseAt(System.currentTimeMillis)——离开排定 300ms 后关,
        窗口内移入列表本体即取消;几何桥接带方案(节点右缘到列表左缘直线带)同日先做后废:只覆盖直线,
        鼠标绕路仍丢,勿复活。
16. **函数折叠（S-42，定义组独立于主树）**：同类型物品的子树从主树上摘下（`detachDefinitions` 收尾：定义 fn="d" 作为独立根排在主树后，协议里同为 depth 0 行，客户端多根还原），主树上全部出现（含首次位置）都是引用节点（fn="r"，品红色、无文字标注，左键视口跳转定义、不发包——视口中心对准定义框整个子树包围盒中心，且定义框落地增辉 5 秒（自增辉定稿见设计决定 20 的否决史）；**跳转前视口入后退栈**（TreeGraph.jumpBack,上限16）——HUD"返回"按钮(定位钮左侧,栈空不画)+Alt+← 飞回跳转前视口(2026-09-14 用户实锤"跳转后没法返回")（正弦脉动边框，重建按 nodeId 重绑）。判定源 = 统一引擎的 `expandedKeys`（物品/材料同表，键=物品 id/材料自描述键；2026-09-19 前为 doResolve 的 expandedOnce 与 materialNode 的 expandedMaterials 两份平行表）——两通道同构，化学品链（氢气/硫酸）与有配方的流体（热力膨胀熔融末影等——`EmiBrowser.harvestChemicals` 对非化学品键做流体注册表反查）同样折叠；查无配方的流体收割不到自然保持终端叶子。祖先路径重复仍按环处理（visiting 优先）。引用节点不参与选择/拉黑/双击/收割（TreeHarvest 形态1 跳过 fn="r"）。树协议第 16 列 fn；`resolve` 返回 `Result(root, definitions)`。
11. **化学品链上溯 + 材料选择同构**（用户验收"Mek 配方完美兼容"）：材料叶子不是终端——`TreeHarvest` 发现未展开的材料叶子（`MaterialKinds.of(kind).harvestUpstream()` 门控）→ `RecipeBrowser.harvestChemicals`（EMI 经索引反查 EmiStack + getRecipesByOutput；**JEI 暂为空实现**）→ C2S `ChemicalRecipes`（载荷带 kind 列，定义记录 = crafting/`MaterialRecipeDef`）→ `part.materialRecipes`（键空间→材料键两级分组）暂存 → 解析器材料主体（`MaterialSubject.branches`）按 `spec.kind()` 查表展开为 材料节点+机器行+材料（物品/材料递归都进统一引擎，环守卫共用）。铀链实例：铀晶体→结晶器→纯净浆液→洗矿机(水+脏浆液)→溶解室→铀矿石。材料节点/机器行与物品**同构**：右键截断（同一记忆集合）、左键选择收拢（`materialSelections`，#sel 同格式下发）、selectionLocked 点击解锁、单配方/已选节点带 recipeId 可双击编辑（输出=化学品 GenericStack 经 `toGenericStack`，需 AM；配方行 id `ae2intelligence:chem/<hash>`）。
21. **解析器统一遍历引擎（2026-09-19 重构）**：物品路径（旧 doResolve）与材料路径（旧 materialNode）两条平行递归
        收敛为单引擎 `RecipeTreeResolver.resolveSubject`——六套策略（截断/环/选择/函数折叠/节点预算/分支分页）各只实现
        一份，只消费统一节点键（物品=注册 id 恒单冒号/材料=自描述键 ≥2 冒号，形态互斥不撞——Params 在 resolve 入口把
        物品键 Map 一次性转字符串键，记忆层本就按这一字符串空间存储）；键空间差异收敛在两个适配器：`Subject`
        （ItemSubject/MaterialSubject：叶子与节点形态工厂+候选源+样板折叠+失配日志）与 `Branch`（ItemBranch=同材料
        候选组聚簇/ChemBranch=一行一机：matches/head/emit 分支发射器）。RecipeNode 协议行模型与对外 resolve 签名不变。
        **保留的键空间口径差异（有意为之勿"顺手统一"）**：物品配方输入的环判定在 appendInputs 先于截断/样板折叠
        （环优先），化学品机器行输入直接进引擎（截断/折叠优先）——两处历史行为不同；深度口径物品层每级 +2
        （methodNode 在 depth+1）、材料层每级 +1（机器行与材料节点同 depth）；物品配方行不计节点预算（物品节点数已
        封顶）、化学品机器行计（纯化学品链无物品节点，漏数曾爆 11 万行）；材料多分支节点形态=朴素材料叶子
        （recipeId=null）。**新增键空间 = Subject+Branch 各一实现，引擎与策略零改动**。

## 已知坑（查过/踩过）

- **物品格 tooltip 过滤"死按键提示"行（2026-09-13 定稿）**：出问题的位置是树屏的网络存储
  物品栏（用户第三次纠正才定位对——**先问清/看准是哪个界面的哪个元素再动手**，按钮改了三轮
  全是白改）。物品 tooltip 里的"按住 [G]/[Shift] 打开指南·完整列表"等按键提示行（AE2 指南/
  AE2 Shift 展开/Mekanism 描述等，随物品 tooltip 组装进来）在本模组界面里按键全部无效——
  ItemSlot 覆写 updateTooltipForStack 组装时过滤（isDeadKeyHint：含"按住"+[ 或 Hold 开头）。
  **按钮 tooltip 保持原样勿动**（noStackTooltip 方案已整体撤销）。
- **tooltip/聊天文案定稿（2026-09-18 用户实锤"废话全删，用最简单的语言写"+次日"专业一点,什么叫网络已有"）**：NEVER 写机制说明句
  （"xx联动""双击可自动填入样板""可与物品一同编码进样板"全删——双击动作提示由 NodeTooltip 的
  [双击] 行统一给且随资格出现）；统一格式：状态行"[标签] 完整事实"（如"[样板] 此配方已编码"）、
  动作行"[按键] 动词+宾语"（如"[左键] 选用此配方"），禁止解释为什么/怎么实现的句子；**最简≠截肢——
  主语/宾语不能丢（"网络已有"这种没主语的残句实锤不专业），用本领域的准确术语（"已编码"而非"已有"）**；
  依赖提示只说事实（"[化学品] 无法编码（需 Applied Mekanistics）"、批量报告"跳过 N 条（需 Applied
  Mekanistics）"——"缺联动"这类词勿用）。
- **查看器底部预留（2026-09-12 响应式定稿）**：EMI 的搜索条贴屏幕底部渲染，两个终端面板做满窗口高
  会把底部内容顶进它（"底部UI错乱"实锤）——`ScreenWidgets.viewerBottomReserve()`：EMI 在场=24px、
  JEI/无查看器=0（JEI 搜索在自家右侧栏不占共享空间）；面板高=guiHeight-4-预留，树视口/画布从面板高
  推导自动吸收。EMI 侧栏贴真面板靠 addScreenBoundsProvider（树屏+管理总览都注册了 getGuiBounds）。
- **视口剔除/懒渲染（2026-09-14 用户定稿"屏幕外先不渲染"）**：drawNode 对视口外节点（40px 余量）跳过
  本体绘制与悬停收集（物品 3D 渲染是大头）；**子树恒在父节点下方——底部出界整枝剪递归**，上/左/右出界
  仍递归（子节点可能进屏）；可见父节点照画到屏外子节点的连线（线的可见段不丢）；定义框按子树包围盒
  与视口相交剔除；悬停目标每帧复位（draw 头部），剔除不产生残留悬停。
- **owo 运行时尺寸动画此路不通（2026-09-14 实锤）**：AnimatableProperty<Sizing>.animate 在已挂载
  组件上不触发父容器重排——聚焦变长搜索框做了整版无视觉效果，已整体回滚勿再试；要动效只能像
  TreeGraph 那样自绘每帧重算。
- **锻造台配方 getIngredients 是空表（2026-12-11 用户实锤"锻造台配方没有被识别到"）**：
  原版 Recipe.getIngredients() 是 default NonNullList.create()（空），切石 SingleItemRecipe/
  熔炼系都覆写它，唯独 SmithingTransformRecipe 不覆写——template/base/addition 三字段包私有
  无 getter，toCandidate 通用循环提不出任何材料 → 空输入候选被 candidates() 空候选过滤整类丢弃
  （索引层它是在场的：getResultItem 真产物通过、 SmithingTrimRecipe 模板复制无固定产物被空产物
  过滤自然缺席）。修=toCandidate 对 instanceof SmithingTransformRecipe 走反射分支（SMITHING_SLOTS
  静态字段缓存三槽，标签成分照走 bestTagRepresentative 选源头代表）；recipeId ns=minecraft，
  S-54 排序天然 2000 原版级最前。**教训：提材料的通用循环遇到"整类配方集体缺席"先查该配方类
  有没有覆写 getIngredients——default 空表不报错只吞配方**。
- **机器级选择"不重发"两端必须配对（2026-12-13 实锤服务端漏了半边）**：客户端点机器图标走 `applyMachineChoiceLocal`（纯本地翻高亮，不设任何视口准备），前提是服务端 `handleSelectRecipe` 判定"配方未变只换机器"后只写记忆不重发。旧判定 `effective.equals(memory.getSelection())` 在**单配方组**上恒 false（effective 恒 ""，记忆无条目时 getSelection 返回 null）→ 每点一次机器都整树重发，到达时客户端 `pendingUserUpdate=false`→ 纯携带视口，若 `harvestCascade` 滞留 true 还会 `requestCenterRoot()` 拉回根居中。修=按规范化后的选择比（无条目≡空串）。材料分支（handler 第一段）仍是旧比较：单配方材料首次点机器会重发一次（未报过，未动）。**教训：凡客户端按"服务端不会重发"写的本地路径，服务端判定必须逐条对照——任何一端失配都表现为"视图跳动"，且只在特定节点形态（这里是单配方组）复现**
- **纯 JVM 单元测试跑不了 MC 引导（2026-12-13 实锤）**：`Bootstrap.bootStrap()` 在 `Blocks.<clinit>` → `FeatureFlags` 处 NPE（NeoForge 的 FeatureFlagLoader 要 `LoadingModList.get()`，没有模组加载器）；`ItemStack` 类初始化本身就要 `isBootstrapped`。所以测试里**不能构造带注册表物品的行模型**（`TreeData.Row`+`ItemStack`），也跑不了 `TreeEntries.build`。可行做法=直接构造 `SmartNodeData`（stack/icon 传 null）测纯判定函数（`NodeGesturesTest` 范式：槽位选中态按 TreeEntries 真实产出手工复刻）。`SmartTreeMemoryTest` 那种纯 SavedData 不受影响。**载荷类同样碰不得（2026-12-14 实锤）**：`OpenScreen`/`SelectWutTerminal` 等的 `TYPE` 在 `<clinit>` 里经 `AE2Intelligence.id(...)` 触发主类初始化 → `NoClassDefFoundError: appeng/api/storage/cells/ICellHandler`（AE2 是 compileOnly，不在 test 运行期类路径上）——载荷的编解码往返测试（哪怕只用 ByteBufCodecs、不查注册表）因此跑不了，只能靠编译期保证：`StreamCodec.composite` 的取值/构造顺序靠类型对齐，**同类型字段（如两个 boolean）要人工核对顺序**。
- **材料键空间按"解析到的栈类型"定，NEVER 按"哪条查找路径命中"定（2026-10-25 盐水实锤）**：
  EmiBrowser.harvestChemicals 的 chemicalStack 索引回退会扫 EMI 全量索引表按 id 找栈——
  盐水是<b>流体</b>但在 EMI 索引里在场，经该路径命中时旧代码保持默认 kind=化学品，产出配方
  （水→盐水蒸发）存进 chem 键空间，而流体根/流体叶子在解析器里按 fluid 键空间查——错位
  查无、机器行全部消失（气态盐水是真化学品不受影响才露出马脚）。修=target.getKeyOfType
  (Fluid.class)!=null ? fluid : chem，两条查找路径统一收口；JEI 侧扫描时按原料类型分类
  （NeoForgeTypes.FLUID_STACK）本来就对。部件 materialRecipes 是会话级暂存不落盘，
  错键空间条目重启即清，无需迁移。
- **owo ScrollContainer 整体重建子件会把滚动偏移钳回顶部（2026-10-23 用户实锤"自动滚动回顶部"）**：
  布局期钳位 `scrollOffset=clamp(…,0,maxScroll)`，清空子件瞬间内容高度塌 0 → 偏移归 0，重填不会恢复
  ——存储网格 2s 轮询/搜索过滤/树交互重发都会走 rebuildGrid 整体重建，全中招。修=ScreenWidgets.
  OffsetScrollContainer（子类透出 protected scrollOffset/currentScrollPosition，owo 无公开访问器）
  +屏幕 rebuildGrid 重建前捕获/重建后恢复（两字段一起钉，只钉目标是渲染位的回弹动画）；偏移存屏幕
  字段 storageScrollKeep，resize 重建 UI 时 bottomDock 用它种子新容器（否则 build 后的 rebuildGrid
  捕获到新容器的 0 把存档冲掉）。**数量角标长数缩写 = AE2 同款 ReadableNumberConverter.format(n,4)**
  （AEKeyType.SLOT 同口径）：直印整数的版本 5 位以上向左溢出格子被右邻格底色盖住，看着像"只能看到
  9999"——缩写后 ≥1 万在 ItemSlot tooltip 追加精确数量行（AE2 终端同款语义，缩写只进角标）。
- **通用 UI 组件包 client/ui（2026-09-14 定稿，Vue 式）**：ItemSlot/GlyphSlotButton/HoloPanelDecor/
  UiStyle 从 gui 迁入，widget/（画布+树）一并归位——一组件一文件；`UI` 门面提供 props+slot 声明式
  构造（Panel/Modal/Row/Col/Divider，签名如 `UI.Modal(slot, width, onClose)`），业务屏幕经门面组装。
  **owo 链式坑**：通用方法（surface/padding/gap/zIndex）返回接口类型会截断链，容器专属方法
  （closeOnClick 等）须在前或配置分语句（BlacklistPanel 曾踩）。BlacklistPanel 已迁移 UI.Modal 做范式；两大终端屏幕面板亦走 UI.Panel（build() 只算布局量+挂载,主体在 buildBody slot 方法里,局部量经 lambda 传参——slot 签名单参,方法引用带不动参数）。
- **LoadingIndicator 加载动画（2026-09-16 视频复刻定稿，圆环之理）**：首开空窗过渡指示器。
  **定稿规格唯一权威 = docs/loading-analysis/final/FINAL_SPEC.md**（含最终 HTML 效果、生成器
  video_replica.py、几何数据、全部用户定稿语义与被否决项清单——移植组件时照它实现，勿凭记忆）。
  要点速览：16 同心圆簇完整正圆无缺口；中心圆=最小簇 G9 整体淡入；波次=连线图 BFS 从 G9 三紧邻
  [G6,G12,G11] 外扩(320ms/波)，各环从面向中心角顺时针 sweep；**簇间线 53 条=SVG 原样几何，
  "寻找"动画=每条由较早的圆在成形六成时(wave+230ms)向空白处勾勒 420ms，线尖到哪下一波圆在哪
  绽开**；圆内线 9 条(两端点同簇且在最外环 80% 内)随圆同步出现并 45° 刚体旋转入位(easeOutCubic
  1100ms)；**到达 SVG 终态全幅静止**(无呼吸)，静止 1s→淡出 400ms→循环 4300ms；渲染均色无渐变，
  线与圆同亮度(用户实锤"颜色不能暗淡")，粉 255,92,150/白芯 255,236,244。
  **被否决项(勿再犯)**：断弧、车轮辐条、骑环亮弧、呼吸、环境渐变光晕、线沿程渐变、曲线化/删线、
  线暗于圆、旋转幅度≠45°、线中起笔、中心区先画线。
  **过程教训**：①参考图跑偏根因=无法亲眼看图——后经 Read 工具上传 CDN+视觉模型分析视频联系表
  破局；②等间距辐条+匀速旋转=频闪伪静止(差分实测仅 1.3%)，均匀结构+连续运动会互相抵消；
  ③"路径打错自动建影子目录"(madoka-law-cycles 少 of)曾引发"文件全丢"乌龙——同名长路径要 ls 验证；
  ④MC 移植验证走 Python 模拟器复刻 draw 渲染帧条(PIL 分层必须 alpha_composite；MC fill 是真 ARGB)。
 **首开卡顿已拆帧（2026-09-19 用户实锤"打开会卡一下,应先开面板放加载动画"）**：openTree 三连曾在
        同一服务器刻发出并同帧到达客户端——冷索引构建+建屏+TreeEntries 浏览器查询+图标烘焙叠在同一客户端帧
        （动画没有渲染窗口,整帧冻结）。修复=树解析/发送推迟下一服务器刻（server.tell TickTask；玩家离线跳过,
        部件被拆 serializeTree 返回空串自然兜底）——本刻只到开屏包,面板+动画即刻可见,动画覆盖等待期。
        客户端数据到达帧的组装开销仍在（EMI 冷查询/图标烘焙）,渲染线程冻结时动画同样冻结——根治需分帧/预取,未做。
 **挂载与显隐**：SmartTreeScreen 开屏挂树画布
        中央一次常驻（绝对定位单元素悬浮件——NEVER 套覆盖层，tooltip 候选链实锤），显隐走组件自管的
        setLoading(boolean)（false 时 draw 直接返回），首棵树数据到达即关闭；**到达标记落屏幕字段
        treeLoaded（2026-09-18 实锤"树渲染后动画还在"）——resize() 置空适配器整体重建会 new 新指示器
        （默认 loading=true），首棵树的 onTreeData 早已消费不会再发，不带状态动画就在已渲染的树上复活
        （搜索文字同款跨重建携带模式，build 时 setLoading(!treeLoaded) 恢复）；**不可见也必须不命中
        （同日实锤"节点提示没了"）——loading=false 只是 draw 不画，130×180 组件包围盒仍压在树画布正中央，
        owo tooltip 候选链按 isInBoundingBox 纯几何遍历会把画布的节点 tooltip 截断（root 恰居中央重灾区）；
        覆写 isInBoundingBox 非加载态恒 false（同 2026-09-14 全尺寸覆盖层教训一族）**；游戏内预览=测试物品
        ae2intelligence:loading_test 右键开 LoadingPreviewScreen（三档尺寸 44/66/110px 常驻循环，
        **本模组首个非容器屏** BaseOwoScreen——树屏走容器屏是 EMI 只认 AbstractContainerScreen 所迫）。

- **GUI 行内对齐：流式 + 全定宽，NEVER 手工 Positioning.absolute 算坐标、NEVER 用
  Sizing.fill() 弹簧占位**：owo FlowLayout 本就是 flexbox（行/列+gap+对齐），但
  `ScreenWidgets.spacer()`（fill 宽空容器做 space-between）2026-09-12 实锤翻车——
  PatternManageScreen 标题行加 fill 子件后同排两枚 ItemSlot 按钮在游戏里被推出面板外
  消失（反编译 0.12.15.5-beta.1 的 MountingHelper.inflateWithExpand/FlowLayout$Algorithm
  逐条核验：fill 子件确实只拿"扣掉内容子件和 gap 后的剩余宽"，算法无缺陷——真实成因
  未定，勿再引入）。现行定稿：**右侧贴边 = 标题 horizontalSizing 定宽占满左侧余量**
  （labelW = innerW - 按钮数×(18+gap)），按钮组顺序排到行右缘，全 fixed/content sizing。
  右缘心算两次实锤：PatternManage 两按钮重叠（cacheX 一变量两用）、BlacklistPanel
  208-14 硬编码。绝对定位仅限画布角落悬浮这类单元素覆盖场景（"收"按钮 2,2）。
- **owo 悬停判定只认 childAt 最深层命中（2026-09-12 字节码实锤）+ 单字槽位按钮的正确形态**：
  BaseComponent 的 hovered 判定是 `childAt(x,y)==this` 才成立——**容器只有在鼠标落在无子件
  覆盖的区域才触发 mouseEnter**，盖满按钮的子件（label 定 18×18）会把悬停整个吃掉=高亮失效
  （"收"按钮实锤）；内容尺寸子件也只剩边缘环能触发（批量按钮 1px 环半死不活）。单字槽位
  按钮正解＝**GlyphSlotButton**（client/gui，自绘组件）：无子件、悬停状态归自己、底/描边/
  文字全 draw() 显式坐标（drawText 居中+**墨迹补偿+1**：CJK 墨迹在 9px 字格内贴左上，像素实测缩放3下墨迹在
  54px 框内 左13/右19/上13/下17＝偏左上1逻辑px；字格取中+向下取整永远落同一位，
  是"三轮修复依旧不居中"的真根因——(SIZE-字宽+1)/2 补偿后偏差<0.2px），
  与 owo 布局/对齐完全解耦——容器 alignment 居中 label 的两个方案（容器 CENTER、label 等大
  +TextAlignment）分别实锤偏右下/杀悬停，均勿再用。容器+子件结构的悬停换肤须容器与子件
  **双侧订阅** mouseEnter/mouseLeave（批量按钮图案标同款）。
- **"关容器后立刻开自研载荷屏"一律用 doCloseContainer()（2026-09-12 实锤鼠标瞬移）**：
  closeContainer() 会发客户端关闭包 → clientSideCloseContainer → setScreen(null) →
  grabMouse 把光标 glfwSetCursorPos 到窗口中心，再开新屏 releaseMouse 又设一次中心——
  切换终端/返回总览/编辑回切时鼠标自动瞬移到正中的根因。doCloseContainer 同语义
  （menu.removed+transferState+复位 inventoryMenu）只是不发那个包；随后开屏载荷直接
  顶替旧屏（AbstractContainerScreen.removed 只做本地清理，无 C2S 回声；服务端 C2S
  关闭处理本身也走 doCloseContainer，幂等）。全部调用点：两个无线物品 open()、
  handleReturnToManager/handleReturnToTree、SmartPatternEditMenu.returnToManager。
- **render 覆写签名笔误 = 静默失效（2026-09-12 实锤）**：PatternManageScreen.render 的
  partialTick 写成 `int`（1.21.1 是 `float`）——编译能过的唯一可能是不带 @Override；
  带 @Override 立刻编译报错。后果是覆写从未被调用：2s 轮询、自绘背景全部静默不跑，
  且无任何运行期征兆。**新建/改 render 一律对照同包其它屏幕签名（float partialTick）。**
- **PartItem 物品图标必须注册 ItemColor**：AE2 终端类物品模型（display_base）的
  bright/medium/dark 分层是灰白底、乘色才有颜色——AE2 的 InitItemColors 给每个 PartItem
  自动注册 StaticItemColor；我们的智能样板管理终端漏注册，图标从加入起一直纯白
  （2026-09-12 实锤补上，与编码终端同一处 ClientSetup 注册，勿再漏）。**染色家族与
  原版区分（同日用户定稿"不要完全一样"）**：AE2 全部 PartItem 统一 fluix/TRANSPARENT——
  同染同贴图=完全同貌；我们编码终端染 AEColor.PURPLE（树屏主题紫）、管理终端染
  AEColor.GREEN（界面"已有样板"绿），仍走 getVariantByTintIndex 色阶+补不透明 alpha。
- **图标渲染几何定稿（SPEC S-44，2026-09 血泪定稿）**：图标尺寸量化整像素（round(16×zoom')，zoom'=max(zoom,0.6) 下限）、**原点 MUST 整数像素对齐**——浮点居中的 0.5 偏移在整倍缩放档（16×zoom 为整数）下 NEAREST 采样恰好丢最右/最下像素行（用户实锤"16 的倍数档都有右下缝"）；材料自绘（流体/化学品）紧框 iconPx+1 贴满、物品/机器宽松帧 iconPx+3（方块 3D 模型 GUI 渲染超出四边形 1~2px，紧框会溢出——分开治）。**历史死案勿复活**：覆盖式过盈裁贴图（用户否决"丑"）、流体手绘替代 EMI 渲染器（否决"太丑"）、滚轮锁 1/8 档（整倍档恰是丢边重灾区）、图标 scissor 裁剪（窗口坐标≠组件 pose 坐标曾整体错位，最终方案不用）。诊断经验：GUI 渲染问题让用户 F2 截图到 run/screenshots/ 自己读像素（聊天裁剪图信息量不足），一次复现一次收敛；改视觉必须让用户重启后再验（latest.log 会证明进程是否换过——曾连续三轮修复从未进过游戏）。
- **Mekanism 配方 getIngredients() 提不出材料**（空材料方法行）→ 收割种子 2026-09-10 起为**物品侧全覆盖**（树上每个物品节点都收割）：历史"三形态"判定（无配方叶子/方法行空材料/crafting-only）只覆盖未解析物品，**已由原版机器配方解析的物品永远不触发收割**——EMI 里的替代机器进不来（实锤：AE2 印刷电路板有压印配方即"已解析"，ExtendedAE 电路切片器的配方收割不到）。全覆盖安全性：服务端稳定键 + candidates() 同材料去重挡住重复（机器行不双份），客户端 `TreeHarvest.KNOWN_ITEMS` 防每次交互整树重发（RecipesUpdatedEvent 清空），物品预算 200 跨树更新渐进覆盖。化学品侧维持"未展开材料叶子"判定。**hasReal 必须三类材料一起判**（物品/流体/化学品任一非空即"真"）：化学结晶器只有浆液输入零物品，只看物品会让原版空候选挤掉带浆液的外部候选。
- **标签成分代表物 = 原版优先 + 源头变体（2026-10-18 用户实锤"加天境后石英玻璃材料只有速沙玻璃没有普通玻璃"）**：标签成员序随模组加载序漂移，机械取首个会随机选中冷门模组变体——选代表物必须"minecraft 命名空间成员优先"（对玩家永远更标准；石英玻璃的 `c:glass_blocks/cheap` 里原版玻璃和速沙玻璃都是"源头"，旧逻辑按标签序谁先谁赢）。三处同一权威口径：`RecipeSource.bestTagRepresentative`（原版索引配方，原版+源头双准则，保留照明面板"避开组内纯转换"的源头判定）、`EmiBrowser.representativeStack`、`JeiBrowser.representativeStack`（收割侧，原版命名空间优先）。**矿辞替换默认已启用**（`allowTagSubstitution=true`）：编码的样板带 AE2 替换标志，自动合成收任意标签成员——树上显示的代表物只是展示层选择，不影响样板可用材料范围；配置注释曾虚诺"Tree rows show 任意<物品>"（从未实现），已改口为"显示原版成员作代表"。
- **收割合并去重必须用稳定键——物品侧 externalKey 与材料侧 materialKey 双双在案**（物品id/化学品键×数量排序×类别×流体/化学品清单）：`ExternalRecipe`/`MaterialRecipeDef` 都是含 ItemStack 列表的 record，ItemStack 的 equals 不可靠——record 相等去重会把同样的收割每轮当新条目反复合并。**材料侧曾漏用 equals 去重（2026-09 实锤）：同样 18/34 条每轮都判"新增"→ 无限"收割→重发→收割"乒乓（每 15ms 一圈），客户端渲染线程被吃死、开树即冻结**。合并端按稳定键压缩既有列表（清历史重复），解析器 materialNode 按内容哈希 id 再兜底一道。任何新收割载荷 MUST 复用这两个键函数。**hashCode 同罪（2026-09 实锤）**：ItemStack 不覆写实例 hashCode（身份哈希参与 record 哈希）——化学品配方 id 曾用 `def.hashCode()`，部件 NBT 重载/重启后实例全换 → id 全变 → 记忆里的材料配方选择集体失配（收拢成空分支 + 双击发旧 id 查不到配方静默不开界面）。chem id 现走 `ChemRecipeIds.of(def)` = `MaterialRecipeDef.stableKey()` 内容哈希（跨会话恒等），解析器另有失配自愈（选择的 id 匹配不到当前配方 = 按未选择全展开，不收拢成空）。
- **收割类别黑名单（2026-09-14 生产实锤"从任务获取"）**：任务模组把任务奖励登记成 EMI/JEI
  "配方"会被收割成假分支——`SmartTreeConfig.harvestCategoryBlacklist`（id 前缀或本地化标题包含,
  大小写不敏感,默认 ftbquests/heracles/betterquesting/quest/任务）；EMI 侧在 harvestRecipe 逐配方
  判、JEI 侧在 harvestCategory 整类入口判（共用 EmiBrowser.isBlacklistedCategory）。
- **收割 = 客户端不动点闭包（勿恢复轮次级联）**：`TreeHarvest` 从树的未解析集合出发，收割 → 从收割结果发现新材料（输入物品/化学品输入）→ 继续收割，visited 去重 + 内容预算封顶（外部配方 240/物品 64/材料配方 200），一次性发送、服务端一轮合并重发即收敛。历史教训：逐轮级联每轮只向下暴露 2 层（要等服务器重发树才"看见"下一层），轮次上限会把深树掐死在半路（铜链 15 层卡在第 4 棵树），且轮数按根物品记账会被选择/截断交互烧光——整个机制已删。另外**形态2 必须跳过化学品配方行**（`ChemRecipeIds.is`）：其输入是流体/化学品叶子不进物品摘要（空摘要是正常形态），父行又是材料节点，深度回溯会收割到无关物品。
- **多分支收纳（S-51 已撤销 + S-52 客户端化分页）**：**S-51"分支>5 默认收起材料子树"整体撤销**
  （2026-09-18 用户实锤"我没有这么要求过"，折叠机制死代码已整删）——材料恒随分支显示。
  **S-52 分页已客户端化（2026-09-19 用户定稿"一般不会有太多分支，服务端分页属过度设计"）**：
  服务端只管 NODE_BUDGET 防爆、**全量发送**；行级过滤与展开节点合成在 TreeEntries.paginateEntries
  （BRANCH_PAGE/BRANCH_STEP 客户端单一权威；条目 DFS 序按父键收集直接子行，超页分支连同子树剔除，
  末位合成 EXPAND 条目，全显超页挂 amount=0 收起态按钮常驻）；展开/收回 = 屏幕会话级 branchPages
  映射 + 本地 rebuildTree **瞬时生效不发包**（NodeClicks 直调 expandBranchesLocal/collapseBranchesLocal，
  全显态左键无操作）；分页状态不持久化不跨终端（与视口/悬浮展开同级的瞬态视图态）。
  **服务端分页机器整体拆除**：branchExpands 记忆表/NBT 标签、ExpandBranches 载荷+handler+注册、
  resolver 分页参数与 paginateBranches、branchTotals 收敛回传、部件拆表——全删；旧存档 branch_expands
  标签不再读取（留档无害）。其记忆状态机两日三 bug（首击基线/全显空涨/超额空点击）随之消灭。
  批量编码/收割/拉黑全跳过该伪节点（身份键 父键#expand/pickParent 指父 hub，物品/化学品两域同径）。
  **材料不参与分页（2026-10-22 用户实锤"一个物品底下多个材料为什么也分页？注意是材料不是分支配方"）**：预遍历/主循环同加 isMethodRow(父)守卫——配方/机器行(label非空+machines非空)的子行=材料恒全显；材料按格数展开(8线缆=8行)，>5格配方几乎必超阈值，旧的无差别按父计子行数属误伤；分支类父子(hub分支/化学品机器行)分页照旧。
  语义再动手——"超过 N 个默认收起"既像 bug 描述又像功能请求**。
- **定义组惰性渲染的装配死案（2026-09-14 当晚破案，勿重蹈）**：relayout 跳过未揭示 boxed 根时
  **必须整段子树一起跳过**（skipBelow 状态机）——只跳根行会让子树行成孤儿，TreeLayout 深度栈
  把整棵定义子树**嫁接到主树根下**：树上凭空多出别的物品的配方分支（石砖挂食物链、"配方错乱"
  的真正根因；当晚曾误判服务端/收割/合并，三层取证全干净——脏在客户端装配层）。开树首帧
  （定义组全未揭示）必炸，是最高优先回归项。
- **节点预算必须计入所有节点类型**（实锤爆炸：材料节点/化学品机器行从未计入 NODE_BUDGET，纯化学品链"材料→机器行→材料…"不含物品节点就永远不触发预算；闭包收割一次性合并大量化学品配方后递归分支爆炸到 114536 行，客户端布局冻结）。现在材料节点（引擎内 nodeCount++）+每条化学品机器行（chemicalMethodRow 内）都计数，预算 240→2000；客户端 `SmartTreeScreen.MAX_TREE_ROWS=10000` 是最后防线（超限拒绝重建保住画面，日志定位服务端预算失效）。
- **闭包预算必须逐条检查 + 发送前按实测字节分块**：一批 16 个收割目标能带回几十条配方（一个化学品由多台机器生产），只在批次间检查预算会瞬间冲破载荷列表上限，编码失败直接踢连接（实锤：123 条 > smart_tree_chemical 上限 64，开树即踢）。`TreeHarvest.chunkByBytes` 用暂存 `RegistryFriendlyByteBuf`（3 参构造，2 参已弃用）逐条实测编码字节数，按"条数上限 + 30000 字节"双重约束分块发送。
- **机器槽按图标物品去重**（`TreeEntries.machineSlots` 的 slotByIcon）：同一条配方被查看器登记在多个分类下时，收割稳定键含 category → 多条候选 → 多个机器引用，图标相同对玩家就是同一台机器（用户实锤"两个工作台"）。保留首个引用，被并掉的带选中态则转移。**禁止按配方内容在服务端去重外部候选**——熔炼+高炉同材料同产物是两台机器，内容去重会丢。**合成类别不补催化剂（SPEC S-45，2026-09-10 用户定稿）**：CraftingRecipe 的配方行（合成样板）只显示工作台——EMI/JEI 把合成器/分子装配室等催化剂登记进 `minecraft:crafting` 类别（EMI 1.1.24 的 vanilla 合成类别 id 实为 `minecraft:crafting`，不是 `emi:crafting`——只有 anvil_repairing/world_interaction 等无配方类型的特殊类别才用 `emi:` 前缀；已从 jar 字节码实证），`TreeEntries.CRAFTING_CATEGORIES` 按类别 id 过滤该类别的催化剂并入；机器配方类别照常。
- **选择锁定语义**：左键锁定节点 = 恢复全分支（物品/材料同构，材料键=自描述材料键）。用户曾被自己早前点击留下的"锁在合成配方"状态卡住（树只显示合成分支、以为粉碎机配方丢了）——排查"配方不显示"先想到 stale selection。
- **双击编辑链路最终形态**：任何物品节点（hub/样板覆盖/根节点都行——未带配方 id 时服务端按"选择记忆 > 首条收割配方 > 原版非合成兜底"解析）；带配方的材料节点（化学品单配方/已选分支）；化学品配方机器行（`ChemRecipeIds.is` 路由）。**合成配方一律拒绝**（样板由批量生成负责）——生物燃料双击没反应 = 它的唯一已选配方是合成台配方，不是 bug。双击判定不限定按键（历史行为：快速连点两次任意键也触发）；双击资格 = `NodeGestures.doubleClickCapable`（tooltip 提示同一份）。
- **StreamCodec.composite 最多 6 个字段**：7 字段的载荷（如 ChemicalRecipeDef）必须手写 StreamCodec（decode/encode 逐字段），别硬套 composite。
- **"是物品还是树还是样板"先问清**：用户说"两个一样的物品分开了"实际指处理样板输入格未合并（同类物品合并数量叠加，`PartPatternEditor.fillFromExternalDef`）；"为什么不能截断"指树节点。排查前先确认用户看的是哪个界面。
- EMI 中文类别名反直觉：smelting=**烧炼**、blasting=**冶炼**。世界交互类别图标=草方块（`category.icon instanceof EmiStack` 兜底，仅 EMI；JEI 分类图标是 IDrawable 提不出 ItemStack，icon=null 走静态兜底）。
- **纯 JEI 生态限制与桥接补丁**：AE2 本体只带 EMI 插件 → 纯 JEI 环境其配方分类不可见。第三方桥 **AE2 JEI Integration**（modid `ae2jeiintegration`，JEI 作者 mezz 参与维护）补 AE2 本体；**FTB JEI Extras**（modid `ftbjeiextras`，ExtendedAE 作者指路的官方方案）补 ExtendedAE/AdvancedAE——两者分类 uid 都与 RECIPE_TYPE 同构，我们的树查询/收割直接点亮；两个都在 dev 联调的 jei 模式运行时里。都没装时由本模组 `Ae2JeiBridgePlugin`（client/gui）补压印/充电/水晶转化三类。关键点：(1) 分类 uid **必须**用 RECIPE_TYPE id 且走 `RecipeType.createFromVanilla`（equals 比 uid+recipeClass——与附属同构才能把催化剂跨插件挂到它的分类上）；(2) JEI 19 **不会**自动收集 Recipe 子类分类的配方，必须 `registerRecipes` 从客户端 RecipeManager 手动喂（主菜单 Connection 为空跳过，进世界 JEI reload 再回调）；(3) JEI reload 不换 runtime 实例 → JeiBrowser 收割缓存由 `RecipesUpdatedEvent`→`invalidateCaches()` 失效；(4) 无论谁提供分类，桥都把 **ExtendedAE 扩展压印器/充能器**（`extendedae:ex_inscriber/ex_charger`，注册表探测）挂为压印/充电类别工作台位——ExtendedAE 只有 EMI 插件，JEI 侧没人登记（EMI 模式下它登记为 AE2 工作台位）。图标丢失另有**通用兜底**：`Candidate.methodInfo` 的"类型 id 同名物品" + JeiBrowser 的 `CATEGORY_ICON_FALLBACK`（ae2:transform→充能水晶，对齐 EMI 类别图标行为）——改这几处时勿删兜底。
- **第三方 BE 要被 AE2 电网看见必须自己注册 IN_WORLD_GRID_NODE_HOST 能力**：GridHelper.getNodeHost 走 NeoForge 能力（AECapabilities.IN_WORLD_GRID_NODE_HOST），AE2 只给自家 AEBlockEntities 注册表里的类型批量注册（InitCapabilityProviders 循环）——第三方继承 AENetworkedBlockEntity 后能力默认缺席：线缆不认（无视觉连接、不组网、getMachineNodes 发现不了），节点创建/onReady 照常跑极具迷惑性（2026-10-14 用户实锤"缓存器不与线缆连接"）。修=RegisterCapabilitiesEvent 里 event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST, 类型, (be,ctx)->be)。注意事件类在 net.neoforged.neoforge.**capabilities** 包（不是 registries）。
- **AE2 的 AEBaseEntityBlock(Properties) 构造器不设 blockEntityClass**——AE2 自家方块经注册管线回填 `setBlockEntity(类,类型,ticker,ticker)`，第三方继承者必须自己补这一步（挂 RegisterEvent(BLOCK_ENTITY_TYPE) 后回填，此时方块与 BE 类型均已绑定）；缺了会在 `AENetworkedBlockEntity.onReady→getBlockEntityBlockState` 处 NPE（null.isInstance），**放置即崩服务端**（2026-10-14 样板缓存器实锤，崩溃报告 readied AE2 block entity 一眼定位）。
- **装配室内部库存槽位（历史知识——批量编码 2026-10-18 起已不投放装配室槽，条目转资料）**：INV_MAIN = combined(gridInv **10 格**=9 网格+1 隐形输出位, patternInv 1 格)——样板槽是 **第 10 格**（菜单 RestrictedInputSlot 同用 10）；插第 9 格 = 掉进 GUI 不可见的内部输出位（批量编码实锤过）。NEVER 走未过滤合并库存猜槽位，以菜单/源码槽号为准。
- **`ICraftingMachine.acceptsPlans()` ≠ "能收样板"**：语义是"当前能否接合成工单"——装配室自带样板槽有样板/忙时就 false，但贴它的供应器照样该收合成样板（批量编码曾用它判"贴装配室的供应器"，第一轮占掉自带槽后全部误判→直落缓存，用户实锤）。判"贴着合成机器"只看能力存在。
- **绿色样板节点 = 已有样板（供应器 + 样板缓存器，2026-10-18 用户定稿"缓存器里的样板也显示绿边框"）**：显示口径 buildPatternState(level,true) 把缓存器全部样板的产物并入 covered；**批量判重刻意保持供应器口径**（buildPatternState(level) 单参）——缓存命中的条目走"缓存取用"部署链（机器在场即部署/不在场跳过），显示口径并入会把该链饿死。**客户端批量预筛不再跳绿节点**（两口径客户端不可分，服务端唯一裁决方，跳过原因进报告）。分子装配室自带样板槽的样板仍不绿（装配室不是 ICraftingProvider，AE2 语义如此）。
- **`ByteBufCodecs.list(N)` 的 N 是编码校验上限,不是容量建议**(2026-10-21 实锤:机器清单编解码器写 list(16),Mek 化学行 22 台机器直接抛 "22 elements exceeded max size of 16" 炸整包——批量生成必报错;清单类字段一律给宽上限如 256,varint 计数编码不因上限多花字节)。
- **树数据快照会覆写客户端交互态(2026-10-21 dev 日志实锤"灌注机器怎么选都没反应")**:收割合并触发的树重发在途包是点击<b>前</b>序列化的快照,machines 段不含刚写入记忆的机器级选择,到达后整表覆写 machineChoices 把本地翻转抹回旧态——而机器级选择按 498a2ff 不重发树,无后续包纠正即定格。修=SmartTreeScreen.localMachineChoices 覆盖表(树数据到达:快照含键=服务端确认撤销覆盖/未含=快照更旧保留本地值);同族风险:任何"本地即时生效+服务端静默记忆"的交互都要考虑在途快照竞态。
- **网络载荷的字符串字段 NEVER 为 null**（STRING_UTF8 编码遇 null 直接 NPE 断线，批量编码的机器提示字段实锤过）：可空语义一律空串，record 加 compact 构造器规范化（`BatchEncodePatterns.Entry` 范例）。
- `ae2:inscriber` 配方 **middle 键必填**（top/bottom 可选）；mode "press" 消耗全部材料。
- 树字符串 >32767 会踢连接 → `sendTreeData` 按 30000 分块，`SmartTreeScreenHooks` 组装。
- 外部配方合成 id = `ae2intelligence:jei/<hash>`（`RecipeSource.EXTERNAL_NAMESPACE`）；与原版候选的收割副本在 `candidates()` 去重（防机器行双份）——**判据 2026-10-18 定稿为两条排除线**：①同源才删（dedupeKey+分类id==配方类型id；真配方 typeUid 装配方类型 id、收割条目装查看器分类 id，同一条配方两处登记的 id 相同；EMI/JEI 分类 id 与 RECIPE_TYPE 同构是前提）；②**合成行键级排除（S-45）**：存在同键的真实合成候选时该键外部条目一律剔除——同源收紧后"与工作台配方同材料的机器版配方（扩展装配器等）"从旧一刀切挡板漏进合成行，用户重申"工作台类型的不应该有多种机器"。**勿退回全局"材料+产物撞键一刀切"**（用户实锤"福鲁伊克斯石英磨粉只检测到 AE 系机器"：Mek 富集仓与 AE2 压印器同材料同产物，内容撞键把跨模组真机器连同收割副本一起误杀——磨粉场景全模组圈材料产物高度雷同；机器配方行的跨模组候选经 dedupeKey 分组+methodNode 机器并列自然并入同一机器行，熔炼+高炉同款）。
- Git Bash heredoc 里 `\\n` 会被吞成真换行 → 多行替换**用脚本文件**（Write 一个 .py 再执行），别 heredoc（本会话又踩：python replace MISS 无告警，看起来像"改了"其实没改）。**变体实锤（2026-09-18）**：用 heredoc 里的 python 去修另一个脚本文件的锚点串——replace 静默 no-op（找不到就什么都不做）造出"OLD 是 A/NEW 还是旧 A"的弗兰肯锚点，后续执行把 ItemSlot 的父类写坏成 BaseComponent（应为 owo ItemComponent）炸出 49 个编译错。规则追加：**修脚本的 replace 必须带命中断言（与脚本本体同规）；锚点拿不准先 grep 实际文件再写**。
- **颜色具名常量定稿（2026-09-18 用户实锤"0xD0121A24 类魔法数字存在很多"）**：界面颜色一律具名——跨文件重复的进 `UiStyle`（如 SCREEN_BG_TOP/BOTTOM 三屏背景渐变对），单界面自绘的用文件内 `private static final int` 带中文注释（TreeGraph 的 HUD_*/NAV_*/BACK_*、InspectorCard 的 SCANLINE/TICK/VALUE_* 等）；允许裸写的只剩三类：纯白 `0xFFFFFFFF`、ARGB 掩码 `0x00FFFFFF`、alpha 组合惯用 `0xFF000000 | tint`。**TreeGraph.draw = 15 行编排器**（applyViewportUpdates→applyFramePositions→drawFunctionLayer→组块→节点→drawHighlight→updateExpandGrace→drawHud→drawBranchNav→routeTooltip，各阶段独立方法，顺序即副作用顺序勿调换；返回按钮抽出 drawBackButton）——长函数拆阶段方法同此范式。
- **Mekanism 10.5+ 化学品 API 已去泛型**（`ChemicalStack`/`Chemical` 不带类型参数，写 `<>` 编译报"不带有参数"）；统一注册表 `MekanismAPI.CHEMICAL_REGISTRY`（DefaultedRegistry，查空回空化学品，用 `stack.isEmpty()` 判）。
- 流体/化学品图标的 vanilla `GuiGraphics.blit(sprite, tint)` 在 owo 管线内**不显示**（fill 正常）——所以流体/化学品渲染一律先走查看器渲染器（EmiStack.render / JEI 材料渲染器，pose push+scale 16px 基准），手绘只做兜底且必须先铺 tint 色块保底可见。
- **下载/解压的参考源码（AE2/NeoForge/vanilla/EMI/JEI/owo…）一律放 C:\Users\Administrator\AppData\Local\.zcode\repos**（用户规则）：已有 Applied-Energistics-2(1.21.1 分支浅克隆,与依赖 19.2.17 同源,1428 java)/AdvancedAE/ExtendedAE 的 git 克隆——查 AE2 源码优先用这份克隆而非解压 jar，解压**只按需提取目标文件**（一个类/一个常量就提那几个），**用完即删、NEVER 归档**（2026-09-18 用户定稿：`_extracted` 归档惯例已废——repos 内 442M 归档片段含加载动画 437M 工作素材全删，项目内 `_extracted` 同删；一切片段可从 gradle 缓存/git 克隆秒级重取，加载动画唯一权威=docs/loading-analysis/final/FINAL_SPEC.md 在项目里）；**NEVER 整包/整棵包树解压**（emi-classes 451 文件、emi_x/owo_x/owo-src/ae2r 四份全量解压已删——全部可从 gradle 缓存秒级复现），**NEVER 再落系统 Temp（/tmp）**。
- **日志规范（2026-09-12 专业度定稿）**：正常路径一律 `LOGGER.debug`（默认日志零噪音，排障时开 debug 可见——收割合并/批量诊断/清单扫描等全在 debug）；`info` 只许一次性初始化/环境声明（loaded、查看器检测、JEI 桥注册）；已有聊天提示反馈的路径不再写日志；版本日期注释式的引擎说明 NEVER 进日志（实锤"引擎 2026-09-09.d"这种掉专业感）。
- **可选依赖的类引用 NEVER 进模组主类——isLoaded 守卫挡执行挡不住链接期校验（2026-10-12 无 ae2wtlib 整合包启动即崩实锤）**：FML 构造 mod 实例的 `FMLModContainer.constructMod→Class.getConstructors()` 会对主类做 JVM 链接期**校验**，校验静态解析字节码引用的类（守卫分支内的 checkcast/getstatic、lambda 体的 `new` 都算）——主类里 `WT_ITEMS.registerItem(..., props -> new WirelessSmartTerminalItem())` 字段+守卫块曾直接引 ItemWT/无线物品类（父类即 ItemWT）→ `NoClassDefFoundError: de/mari_023/.../ItemWT` → 模组构造失败游戏终止。修复=这串字段与注册块整体搬进 compat/WirelessTerminalHooks 引导 holder（**调用方守卫是 holder 不被加载的唯一防线**，守卫必须在主类调用侧；holder 自身不设内部守卫——缺库时未守卫调用在链接期就崩，内部守卫是误导性死代码），WirelessSmartAccessTerminals 字段引用同步改指 holder。判别法：`javap -v 主类.class | grep 第三方包名` 命中即有此雷。验证法：真实无该库 classpath（游戏 libraries+mods，剔除遗留 guava 20.0）+ `forName(false)→getConstructors()→forName(true)` 三步，裸 JVM 须先 `SharedConstants.tryDetectVersion()+Bootstrap.bootStrap()`——旧 jar 此法复现 ItemWT 崩溃、新代码三步全过。dev 运行时 localRuntime 恒装着可选库，**缺库路径只有专测才走得通**。
- **未发布的模组 NEVER 写数据迁移代码**（2026-10-13 用户定稿"一次性的代码，模组还没发布"）：存档格式变化直接改格式——迁移逻辑只有"存量用户"这个受众，未发布就不存在；宁可让自己的测试档作废重造，不背一次性代码的维护债（缓存器落地的迁移/ensureMigrated/legacyDataFor 当轮即删）。
- **TreeEntries 条目表与 rows 行表 NEVER 按下标混取（2026-10-12 用户实锤"没有样板时点生成样板崩溃"）**：S-52 分页会剔除超页分支子树并合成展开节点——条目表与行表**不同长**；批量编码 onBatchEncode 曾用行下标迭代却去取 seeds.get(i)，无样板大树分支多、分页生效时越界 IndexOutOfBounds（778 长条目表取 778）或静默读错行。修复=整个循环改迭代条目表（所见即所编，分页收起的分支本不在计划里；分支闸门阈值 >1 在分页视图下不受影响——可见机器行 min(分支数, BRANCH_PAGE=5)）。**跨表按下标取用的代码 rows/seeds 不得混**。
- **部署纪律：替换整合包 mods 里的 jar 前必须确认游戏已关闭**（2026-10-14 实锤"运行中覆盖 jar→点击节点 NoClassDefFoundError: TreeGraph$OptionHit"假崩溃）：securejarhandler 对 jar 懒加载，运行中覆盖底层文件后，后续类的字节读取错位——jar 本身完好（md5 与构建一致、类在内）也会炸出 ClassNotFoundException。部署前问一句"游戏关了吗"，或让用户重启后再验证。
- 调试方法论：加定点 LOGGER（**用 debug 级**）→ 用户复现一次 → 读 `run/logs/latest.log`。存档状态直接 python 解析 `run/saves/*/data/ae2intelligence_smart_tree_memory.dat`（gzip NBT）。**用户规则：未经允许禁止截屏，画面情况只询问用户；不许用 sleep+轮询日志的方式干等（用户等不起）——要用户操作/要读日志就直接说，用户回话后立刻查**。

## AE2 指南集成（按 G 物品介绍，2026-09-13）

- **指南已双语（2026-10-14；2026-10-17 修目录坑）**：GuideME 分语言目录——根 `ae2guide/`=默认语言 en_us（英文页），**`ae2guide/_zh_cn/`=中文覆盖（带下划线前缀的子目录，必须在 contentRoot 之内！）**（客户端按当前语言优先取、缺页回落根目录）。**勿再放 `ae2guide_zh_cn/` 平级目录**——GuideReloadListener.loadPages 只 `listResources("ae2guide")` 枚举，平级目录不在扫描范围，中文页静默不可见=中文环境恒英文（2026-10-17 用户实锤"中文环境为什么是英文的"；首轮双语化放错位置的根因：只对了 `_<lang>/` 路径模板、没对上它 `.withPrefix(contentRoot+"/")` 拼回 ae2guide 之内这一步）。机制实证（GuideME 21.1.17 源码）：`LangUtil.getTranslatedAsset(pageId,lang)`=pageId 加前缀 `_<lang>/` 后**再**加前缀 `ae2guide/`→查找路径即 `ae2guide/_zh_cn/<page>.md`；首段 `_zh_cn` 的资源被 getLangFromPageId 识别为翻译页、跳过独立注册；PathPackResources.listResources 用 `Files.find(...,Integer.MAX_VALUE)` 递归列举，子目录必被扫到。**新增页面必须两份都写**（根英文 + `_zh_cn/` 中文），frontmatter 的 item_ids/parent 两份一致（parent 写基础 id 不带语言段）。
- **hold[G] 提示与 G 键开页全部来自 GuideME 库**（AE2 指南引擎，`guideme.internal.hotkey.OpenGuideHotkey`
  是 ItemTooltipEvent 监听器——归因时漏扫了 guideme jar，教训：查依赖要连传递依赖一起查）。
- 页面 = markdown 资产：`assets/ae2intelligence/ae2guide/*.md`（加载器 `ResourceManager.listResources`
  扫**全部命名空间**——第三方页面直接放自家 assets 即可，零代码）；frontmatter 关键字段：
  `item_ids:`（物品→页面映射，G 键的索引来源）、`navigation.parent/icon/position`（导航树挂载，
  跨命名空间 parent 写全 id `ae2:xxx.md`，icon 同理带冒号）、`IdUtils.resolveId`：带冒号=全 id、
  不带=默认当前命名空间。
- 我们的页面：index（**顶级分区——frontmatter 不写 parent 即根节点**，ae2wtlib 同款；曾挂在 AE2 物品分组下被折叠看不见，实锤后改顶级 position 70）+ 编码终端（含无线 item_ids）+ 管理终端（含无线）+ 智能处理器 + 样板缓存器 + ME 智能深度存储元件。
- 本模组 GUI 内的物品格 tooltip 过滤器照旧隐藏提示（G 在自研界面仍无效——KeyMapping 屏开时不轮询）。
- **GuideME 页面红字 = 编译期错误，会写日志（2026-12-14 实证）**：每条页面错误都记
  `[guideme.compiler.PageCompiler/WARN]: <消息> mdxJsx… (行:列)` + 出错源码行；RecipeCompiler 首次编译带配方的页面另有一条 INFO
  "Discovered shared recipe type mappings"（日志里没有 = 这次会话没打开过带配方的页面，不能据此断言"没报错"）。只有三类：`Missing item: <id>`
  （引用了没注册的物品——`<RecipeFor>/<Recipe>/<ItemLink>/<ItemImage>` 里凡带物品 id 的都无条件查注册表）、`Couldn't find recipe for <id>`
  （产物为该物品的配方一条都没加载）、`No page found for item <id>`（本命名空间的 `<ItemLink>` 没有任何页面在 item_ids 里声明）；
  frontmatter 坏了是 ERROR "Failed to parse frontmatter for page …" + 整页丢弃。**GuideME 没有任何条件内容机制**（frontmatter 只有
  navigation/item_ids/categories；TagCompiler 扩展点只有 AE2 自己建 guide 时能挂）——可选依赖的内容别硬引用：无线终端配方用
  `<Recipe id="…" fallbackText="" />`（按配方 id 查，配方没加载就什么都不画；按物品查的 `<RecipeFor>` 遇到没注册的物品必红），
  条件加载的配方（MEGA/ExtendedAE 的 `<RecipeFor>`）一律带 `fallbackText`；`item_ids` 里出现未注册物品只 WARN 不红字。
  2026-12-14 用户报"无线智能编码样板的 guideme 好像存在红字报错"：逐版本（21.1.15～21.1.22）比过 RecipeCompiler/
  ItemLinkCompiler 字节码 + 翻遍她四个实例的全部日志，装了 ae2wtlib 的环境这页从未报错；本模组出现过的红字只有旧包的
  `…_mega` 物品不存在（存储元件页）。页面编译逻辑跨 GuideME 版本稳定（同版本线只重排常量池）。
- **她的真实实例与日志位置（排游戏内问题先翻日志，别靠猜）**：`E:/games/MC/madoka-mc/.minecraft/versions/圆环之理`
  （ae2wtlib 19.5.1 / AE2 19.2.18 / GuideME 21.1.19 / EMI+JEI）、同级 `FTB StoneBlock 4`（ae2wtlib 19.5.1 / GuideME 21.1.22 /
  JEI）、`E:/games/MC/ATM10 To the Sky/.minecraft/versions/ATM10 To the Sky`（ae2wtlib 19.4.1 / GuideME 21.1.15 / JEI）——
  **dev 钉的版本 ≠ 她真实环境**（ae2wtlib 版本之后又轮到 GuideME 版本：dev 21.1.17 vs 她的 21.1.19/22）；日志在各实例的
  `logs/latest.log` 与 `logs/YYYY-MM-DD-N.log.gz`（压缩日志用 `zcat`）。页面改动的自动校验脚本口径（12 页全过）：带 id 的标签
  逐个对注册物品表/配方文件表、本命名空间 ItemLink 必须有页面在 item_ids 里声明、可选配方必须带 fallbackText、中英两份
  标签序列与 item_ids 同构、无 `20xx-xx` 日期残留、Row/Column 开闭配平。
- **指南页口吻 = 技术文档陈述句（2026-12-14 用户定稿"要求专业一点 不要口语化"）**：不写开发备注（日期/"定稿"/"用户实锤"
  只进 AGENTS）、不写"兜底去处/放不进去/完全轮不到"这类口语、不写"Limit 是三件事的判定线"这种与下文条数对不上的概述；
  英文页同理不要 "nowhere to go / works standalone / win the capture" 这类随口说法。**英文页别和中文页各写各的**（实锤：
  英文存储元件页把 IO 端口两个方向写反、中文页是对的——改一处必须两份对照着改）。

## 状态与下一步

> **验收期已结束（2026-09-13 用户逐项验收 12/12 全过）**：JEI 修复链、材料批量编码、缓存持久化、
> 树交互核心（截断/选择/拉黑/双击/收割//reload/视口折叠）、管理总览（就地编辑/取出/搜索）、终端融合与
> 切换、无线与 WUT、EMI 回归全部通过。后续开发按正常节奏（仍建议小步提交）。
> 剩余开发项（验收后再议）：批量编码的材料配方（化学品+AM）、JEI 模式收割验收、-PdevBrowser=none 报错屏、advancement 解锁、README/项目页。

- **已完成**：树解析/序列化/网络分块、机器分组+工作台位+选择记忆、收起按钮视图折叠、机器行折叠推让动画、收割判定修复、智能处理器（贴图+压印链2026-10-13两轮定稿:用户点破旧压印双成品处理器配方不合理→工作台湮灭核心形态→用户再定稿"处理器都该用压印器做,加新印刷板"——智能电路板printed_neural_processor=压印inscribe[工程压印板+紫水晶](进料两轮定稿:流萤/福鲁伊克斯水晶被用户否"会出问题"勿再用)→智能处理器=压印press[上印刷神经板/中红石/下印刷硅],AE2印刷板家族同形态,工程压印板复用不消耗;2026-12-10 用户定稿补 ExtendedAE 机器双路径:电路切割器 1紫水晶块→4智能电路板(块=4碎片的块级换算,对齐 EE 钻石块→9印刷电路惯例)+水晶装配器材料产物各×4(EE 处理器同款并行,带 extendedae:config assembler_circuit 条件尊重玩家关装配器做电路;配方带 mod_loaded 条件缺 EE 静默跳过,红石按 EE 惯例用 c:dusts/redstone tag)）+终端升级配方、索引缓存、**EMI/JEI 双查看器**（browser 抽象层 + JEI 复活 + 收割缓存 + 前置二选一强制检查）、**EMI 侧边栏**（容器屏迁移）、**流体材料全链路**、**化学品叶子 + Applied Mekanistics 联动 + 化学品链上溯**（铀晶体全链验收"Mek 配方完美兼容"）、**材料选择/截断/双击与物品同构**（氢气多配方选择+化学品配方行双击编辑）、**JEI 侧化学品/流体上溯收割**（2026-09-09 补齐：全类目扫描时对输出槽的流体/化学品顺手建"材料键→配方"缓存，harvestChemicals 查表，与 EMI 对等——**待 JEI 模式游戏内验收**）、**crafting-only 物品收割** + **收割稳定键去重** + **样板填充同类合并数量叠加**、**画布/树通用组件拆分**（widget 包 CanvasComponent+TreeGraph\<T\>+Presenter/Listener，2026-09-08 重构，提交 06c6563/bf139a2）、**类型分派收敛**（SmartNodeData.key/NodeGestures/MaterialKinds/ChemRecipeIds 单一权威 + 协议 v7 自描述材料键——新增材料类型三步契约成立，**待游戏内验收**）、**批量编码样板**（阶段 C，2026-09-10：树节点批量生成样板——跳过已有/装配室与供应器自动投放/聊天栏统计，入口=搜索行图标按钮(处理样板物品图标,tooltip四行:标题/作用/去向/多配方先点选——2026-09-13 用户定稿补上)，**待游戏内验收**）、**项目结构整理**（2026-09-10：network/ 一载荷一文件 19 个（TreeData 载荷更名 TreeDataPayload 防与 crafting.TreeData 混淆）、RecipeTreeResolver 拆出顶级 RecipeNode/ResolverResult（Params 仍内部）、gui package-info 导览补两个新屏幕——零行为变更）、**record 归位 records/ 子包**（2026-09-13：纯移动零行为——network/records/ 28 个载荷、crafting/records/{MaterialSpec,MaterialRecipeDef,ExternalRecipeDef,ResolverResult}、tree/records/{SmartNodeData,MachineSlot}；NodeKind 因 SmartNodeData 跨包引用提为 public；查路径时 record 一律在所属包的 records/ 下）；**package-info 归属标注**（同日：全部包导览补〔编码/管理/共用/跨侧〕——编码=编码终端(树/批量)、
管理=管理终端(总览/缓存/编辑/融合)、共用=两侧基础设施；顺带修正三处过时描述：crafting 16 列、
item 包补管理无线、api 包补 openSmartTree；新 records 子包各带 package-info；勿在 javadoc 里写 Toggle* 这类
含 */ 的枚举写法——会提前终止注释，编译炸）；**方法注释补全**（2026-09-13：606 个方法补到约 99% 覆盖——覆写方法一句话概要、
真实方法带语义/约束；network/records 的 CODEC/TYPE 是字段不强制方法注释，类 javadoc 已述）；**compat 分布图**
（同日：compat/package-info 列全三处兼容点——compat/ 本包、client/gui/browser（EMI/JEI 适配实现）、
client/gui/integration（查看器插件+JEI 桥），item 无线物品不是兼容补丁不挪）、**样板缓存**（全局 54 格真实容器，管理终端右上角入口；2026-09-12 因我误判需求被拆又全量恢复——存档数据无损，stillValid 距离/维度放开+关界面回总览为当期定稿改进，**待验收**）、**样板管理总览 + 树组件组块框**（2026-09-10 定稿：节点=样板/每模组一框/模组内连线；TreeGraph.groupTitle+分组布局，合成树零影响，**待验收**）、**终端融合**（2026-09-12：智能管理终端+其它样板终端合成吸收，切换按钮代开对方界面，AE2原版+ExtendedAE，**待验收**）、**智能编码终端切换原版编码界面**（2026-09-12：树屏标题行切换按钮→代开原版 PatternEncodingTermMenu→返回按钮回树屏，**待验收**）、**样板总览双击就地编辑已有样板**（2026-09-11：EditExistingPattern 匹配真实样板堆→AE2 原生"已编码样板槽"链路载入同网络编码终端，SmartPatternEditMenu 编码写回供应器原槽位（不耗空白样板），**待验收**）。
- **待做**（2026-09-13 验收后剩余）：配方书解锁 advancement（可选）；README/项目页与发布准备（Modrinth AI 披露标签）；边界测试记录的 4 个小债（methodNode 不进节点预算、截断静默无提示、resolve 陷阱重载（2026-09-24 multiRecipes 参数链已删,现为 8/12 参,陷阱面缩小）、inputsSummary 无分号转义）。（`-PdevBrowser=none` 报错屏已验证通过）
- **已完成（2026-09-13 追加）**：**批量编码的材料配方扩展**（化学品/流体：客户端收录材料节点+同构闸门、Entry.itemId 用自描述材料键路由、服务端 chem id 反查+材料处理样板编码（输出经 MaterialSpec.toGenericStack）、判重按 isCraftable(AEKey)、缺 AM 黄字计数"缺联动跳过"；材料配方批量闸门与物品共用）；**JEI 模式修复链**（①tooltipTyped/renderTyped 把 ITypedIngredient 包装对象传给 getIngredientRenderer→Unknown ingredient class 抛异常→含化学品输入的 Mek 类目整类目收割归零（光杆机器行根因）——改按 type 取渲染器传底层值；②Mek 化学品渲染器按堆数量平铺图标，收割成分带配方演示量→图标只剩薄层——渲染满量副本（真实量走 tooltip）；③TreeGraph.drawNode 绘制顺序改为先框后内容（画架算法——平面贴图（JEI 渲染器 blit）被后画的框盖住成"空白框"，物品靠 3D 深度幸存）；④JeiBrowser 类目级 catch 补 debug 日志"JEI 类目收割失败"）；**样板缓存持久性修复**（2026-09-13 实锤"放进缓存的样板重启全丢"：PatternCacheData 全部写入路径
（批量/手动放入/取出）都没调 setDirty——SavedData 不标脏永不落盘，存档里只剩当初 growByPage 那次偶然
保存的空壳（415 字节）；治本=ItemStackHandler 匿名子类覆写 onContentsChanged 标脏（主库存+growByPage
新库存两处），一处钩子覆盖全部现在与未来路径；验收清单当年漏了"重启后仍在"这一条所以一直没炸出来）；
**化学品图标 = AE2 键渲染注册表全面接管（2026-09-19 用户两连点破"按 shift 就能看到，
        为什么不直接调用那个方法"/"为什么还需要根据索引?只要是样板就应该可以看到"）**：
        查看器收割索引反查路线整体废弃（其根病：索引只收"配方的化学品**输入**"，要画的常是
        **产物的**化学品——从未作为输入出现就查无此键）。终态=**缓存槽替身与树叶子同一条正道**：
        AmCompatibility.chemicalKey(id) 经 MekanismAPI.CHEMICAL_REGISTRY.getHolder 全量反查 →
        MekanismKey（ChemicalStack 无公开 Chemical→Stack 工厂，javap 实证仅 EMPTY+copy，Holder
        反查是唯一通路）→ 图标 `AEKeyRendering.drawInGui`（AE2 的键渲染注册表
        api/client/AEKeyRendering，AM 给化学品键空间注册的渲染器 = AE2 自家 UI 全家
        [存储终端/合成状态表格/完成通知]画任意 AEKey 的同一条路，AbstractTableRenderer
        实证）；取名 `key.getDisplayName()` AEKey 实例方法（接口管理终端搜索同款，自带缓存，
        不依赖渲染 handler 注册——静态版 AEKeyRendering.getDisplayName 走 getOrThrow，
        未注册键空间会抛异常，弃用）；污浊/纯净浆液等任何已注册化学品天然可见；缺 AM/未注册键空间 → null 回退
        文字/IllegalArgumentException→色块。消费方=PatternCacheScreen.renderSlot 与
        MaterialKinds.ChemicalKind（title/paint）。**查看器接口的 renderChemical/chemicalName
        连同 EmiBrowser/JeiBrowser 实现、JEI 侧 chemicalIndex/chemicalNames 索引 map 全删**——
        EMI 侧 chemicalIndex/chemicalStack 单一反查保留（harvestChemicals 产出反查仍在用，
        getIndexStacks 全量表回退随它保留）；fluid 侧 renderFluid 不动（工作正常）。
        API 笔误教训：getDisplayName 返回 Component 接口，withStyle 是 MutableComponent 的方法——
        中间 .copy() 一步转 Mutable 再链（直接链编译报找不到符号）。
        **样板缓存的材料产物图标**（~~CacheSlot.getDisplayMaterial~~已删；AmCompatibility.materialSpecOf 桥随之无人调用，API 保留备树/收割侧将来用；物品/键替身共用单一实例失效点）。**批量闸门验证结论**：物品闸门工作正常（"没选却能编"实为单配方组多机器或选择记忆锁定——材料节点此前根本不参与批量）。
- **已完成（2026-09-19 追加）**：**i18n 迁移（玩家可见文案 → 翻译键体系）**：tooltip/聊天消息/屏幕静态文字全部
  `Component.literal("中文")` → `Component.translatable`，语言文件 `assets/ae2intelligence/lang/zh_cn.json`（113 键，
  原文逐字搬入）+ `en_us.json`（113 键同步齐备）。**键风格**：`gui.ae2intelligence.<区域>.<名称>`（屏幕文字/标题/标签）、
  `tooltip.ae2intelligence.<区域>.<名称>`（悬停提示行）、`message.ae2intelligence.<名称>`（聊天/系统消息），参数 %s/%1$s；
  聊天里的名字列表分隔符/折叠尾缀也是键（`message.ae2intelligence.sep`="、"/", "、`list_more`=" 等 N 个"/" and N more"）——
  服务端发 Component 树（translatable 参数可为 Component，子件继承父样式），客户端按 locale 渲染；**服务端 NEVER
  对 translatable 调 getString()**（解析不出只回键名）。**服务端下发 label 的客户端本地化**（协议 16 列格式不变，服务端
  原文保留为无翻译回退）：TreeEntries 对 fn="x" 展开节点按 amount 取 `tooltip...expand_more`/`all_branches_shown`、
  对回退机器名"机器"取 `gui...machine_generic`，均 `I18n.exists` 为假时保留服务端原文；`legendPair/sectionLabel/
  InspectorCard 参数行`宽度一律按解析后实际文案测量（en 更宽自适应，图例状态行余量自动收紧）。**不翻译清单**
  （grep 核查零遗漏）：LOGGER 全部；`::` 终端风状态流（::NODES:/::BOOT/::encode_all(batch)/TGT-xxx/::SCAN OK/ROT、
  标题的 `Component.literal("::")` 装饰前缀；en_us 的 :: 区块标签保留前缀如 "::ME Storage"）；isDeadKeyHint 的"按住"
  匹配器（en 的 "Hold [G]..." 天然命中 "Hold " 前缀分支）；构造期 IllegalStateException 的前置报错消息（NeoForge 加载
  错误屏在语言加载前渲染，无 i18n 通道）；RecipeSource/RecipeTreeResolver 下发的"机器"与 expandMore 中文原文
  （协议回退数据）；chemicalSummary 的"流体×/化学品×"（协议材料摘要列，服务端拼接串）；SmartTreeConfig 的配置
  comment 与默认值（"任务"是收割黑名单过滤词，非文案）。
- 常见验收：`/reload` 后树反映新配方（收割缓存随 RecipesUpdatedEvent 重建）；跨终端选择/截断共享；查看器未就绪时收割/查询走静态兜底；转化配方流体本体叶子 + 双击样板含流体输入；Mek 配方（基片/铀晶体/生物燃料）树含流体+化学品+机器全分支（crafting-only 物品的机器行在解锁选择后可见），装 AM 后双击样板含气体/浆液；**收割日志无"新增N条"反复重复合并**（稳定键去重后应每内容只新增一次）；样板缓存：任意管理终端打开→Shift 点背包样板进缓存/点缓存取出（悬停见输入/输出 tooltip），空白样板与非样板物品 Shift 后原地不动，拆终端自动关界面（距离/维度不设限，无线远程可用；右上"返回"按钮回管理总览，ESC 只回游戏），两台智能管理终端看到同一份缓存内容（网络级共享）、缓存样板不参与自动合成；样板总览：双击任一节点→编辑器打开（**AE2 原版界面：输出槽展示正在编辑的原样板、两个样板槽锁定不可取放**）且输入/输出/模式=该样板内容（合成/处理/锻造/切石四类样板原生支持）→改完点编码按钮→绿字"已就地更新"+供应器里那条样板变为新内容，**样板总数不变不耗空白样板，且自动切回样板管理总览（新内容立刻可见）**；左键单击节点→样板从供应器移除入背包、总览**立即刷新**（节点立刻消失，视口保持）、网络存储同步失去该样板（无聊天提示）；编码失败留在编辑器继续改；中途抽走原样板→黄字"留在输出槽"不切回；不编码直接关界面→终端输出槽不残留拷贝；双击期间样板被移走/网络无编码终端→红字提示不崩。智能样板管理终端配方=ae2:pattern_access_terminal+智能处理器(无序，与智能编码终端同风格)；终端融合：合成格放 智能管理终端+原版样板访问终端（或 ExtendedAE 扩展样板管理终端）→产物仍是智能终端→放置右键→标题行出现"切换终端"按钮→点击打开对方界面（内容与原版一致）→关掉重新右键回智能总览；融合后拆下终端再放融合清单仍在（物品组件往返）；重复融合同一终端无效；未装 ExtendedAE 时其条目自动缺席。
- **重构验收清单（2026-09-08，用户操作）**：右键物品截断/样板节点展开收起/材料节点同语义截断；中键与 Shift+左键拉黑（仅物品节点）；左键分支选用/机器图标点选/锁定解锁（含机器行悬浮展开+推让动画+500ms 宽限）；双击样板编辑（物品/材料节点/化学品配方行，合成配方拒绝）；视口三行为（换目标重置+整树适配/同树更新携带/拖拽零钳制+滚轮缩放）；"收"按钮奇偶层折叠；收割与 /reload；流体/化学品渲染与 tooltip（数量行/可编码性）；旧化学品截断/选择记忆作废一次后重新设置可正常生效。
