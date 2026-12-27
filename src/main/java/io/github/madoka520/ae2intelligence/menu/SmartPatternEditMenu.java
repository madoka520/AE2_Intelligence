package io.github.madoka520.ae2intelligence.menu;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.core.definitions.AEItems;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.menu.MenuOpener;
import appeng.menu.SlotSemantics;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.menu.locator.MenuLocator;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import io.github.madoka520.ae2intelligence.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * <b>就地编辑网络已有样板</b>的样板编码菜单（样板管理总览双击节点打开）。
 * <p>
 * 继承 AE2 的样板编码终端菜单（编辑界面/手势/同步全部原版——屏幕直接复用 AE2 的
 * PatternEncodingTermScreen，两个样板槽<b>正常显示</b>：输出槽全程展示正在编辑的原样板），
 * 改三点语义：
 * <ul>
 * <li>两个样板槽<b>锁定</b>（{@link #clicked} 服务端层拦截）：正常显示（输出槽全程展示
 * 正在编辑的原样板）、正常被编码逻辑读写，但玩家不可取放——杜绝白拿一条样板。</li>
 * <li>{@link #encode()}：编码成功后把新样板<b>写回供应器里原样板所在的槽位</b>
 * （按内容匹配定位——清单序变/样板挪位都不怕），并<b>立即清空输出槽</b>——
 * 全程样板总数不变，不会多出第二条。不消耗空白样板（输出槽里放着原样板/占位，
 * AE2 原版逻辑直接原地替换）；连续修改再编码仍以最新版本为就地目标。</li>
 * <li>编码成功后<b>自动切回样板管理总览</b>（{@link #returnToManager}）：关闭本菜单，
 * 重新打开发起双击的管理终端界面（携带其部件位），总览强制全量刷新反映新样板。</li>
 * <li>{@link #removed}：关界面时撤回输出槽里的样板拷贝——锁定只在本次菜单会话内生效，
 * 拷贝留在部件槽里会被之后打开原版菜单的玩家拿走。</li>
 * </ul>
 * 宿主与原版同款：同网络任意样板编码终端部件（{@link IPatternTerminalMenuHost}），
 * 智能终端优先、AE2 原版终端兜底（见部件侧 findEncodingTerminal）——借用原版终端
 * 只当编辑缓冲，其自身菜单/编码行为不受影响。
 * <p>
 * 屏幕复用 AE2 的 PatternEncodingTermScreen（客户端注册时绑定同一份样式 JSON）。
 */
public class SmartPatternEditMenu extends PatternEncodingTermMenu {

    // AE2 15 的 MenuTypeBuilder.build 走 ae2: 命名空间与 AE2 的注册队列（时机在本模组
    // 注册事件之外），这里自建等价物：IForgeMenuType.create 工厂读 locator 解析宿主
    // （与 AE2 15 MenuTypeBuilder.fromNetwork 同构），MenuOpener.addOpener 注册服务端
    // 打开器（open() 没有注册过的 opener 会直接拒绝打开）——wire 格式照抄 AE2：
    // locator + "returnedFromSubScreen" 布尔。经 type() 取字段，规避静态初始化的自引用。
    public static final MenuType<SmartPatternEditMenu> TYPE =
            net.minecraftforge.common.extensions.IForgeMenuType.create(
                    (id, inv, buf) -> {
                        var locator = appeng.menu.locator.MenuLocators.readFromPacket(buf);
                        var host = locator.locate(inv.player, IPatternTerminalMenuHost.class);
                        if (host == null) {
                            throw new IllegalStateException("找不到就地编辑宿主（部件失联?）: " + locator);
                        }
                        buf.readBoolean();   // returnedFromSubScreen（打开器写入，本菜单不消费）
                        return new SmartPatternEditMenu(type(), id, inv, host);
                    });

    /** TYPE 字段（lambda 里直接写 TYPE 会被 javac 判成静态初始化自引用） */
    private static MenuType<SmartPatternEditMenu> type() {
        return TYPE;
    }

    static {
        appeng.menu.MenuOpener.addOpener(TYPE, (player, locator, fromSubMenu) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) {
                return false;
            }
            var host = locator.locate(player, IPatternTerminalMenuHost.class);
            if (host == null) {
                return false;
            }
            // 1.20.1：开屏带额外数据走 NetworkHooks.openScreen（openMenu 只收 provider）
            net.minecraftforge.network.NetworkHooks.openScreen(serverPlayer,
                    new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, p) -> new SmartPatternEditMenu(type(), id, inv, host),
                            Component.translatable("gui.ae2.pattern_encoding_terminal")), buf -> {
                        appeng.menu.locator.MenuLocators.writeToPacket(buf, locator);
                        buf.writeBoolean(fromSubMenu);
                    });
            return true;
        });
    }

    /**
     * 就地编辑会话：原样板 + 发起方锚点（编码完成后切回其总览——有线部件坐标或
     * 无线会话哨兵）+ 重开总览时原样带回的经 WUT 标记与 WUT 槽位（切换按钮的显示与
     * tooltip 取同一台 WUT，见 OpenPatternManager）。服务端暂存：双击发起时登记，菜单
     * 构造（服务端侧）时取走；put 与构造同线程（玩家打开菜单同步执行），无并发问题。
     * 原样板只在服务端用于定位写回目标，客户端菜单实例不消费
     */
    private record EditSession(ItemStack original, TerminalAnchor returnAnchor,
                               List<String> fusedTerminals, boolean viaWut, int wutSlot) {
    }

    private static final Map<UUID, EditSession> PENDING_SESSIONS = new HashMap<>();

    private final IPatternTerminalMenuHost host;

    /** 当前编辑会话（服务端）；写回目标失联后置 null（退回原版编码行为） */
    @Nullable
    private EditSession session;

    /** 构造：服务端按玩家 UUID 取走 PENDING_SESSIONS 会话（原样板与回切上下文） */
    public SmartPatternEditMenu(MenuType<?> menuType, int id, Inventory playerInv,
                                IPatternTerminalMenuHost host) {
        super(menuType, id, playerInv, host, true);
        this.host = host;
        if (!playerInv.player.level().isClientSide()) {
            this.session = PENDING_SESSIONS.remove(playerInv.player.getUUID());
        }
        // 中键设数量（2026-10-19 用户定稿"滚轮调数量是按下而不是滑动"）：载荷编码
        // amount<<6 | output<<5 | slotIdx——AE2 原版编码终端没有这个交互，属本模组增补
        registerClientAction(ACTION_SET_SLOT_AMOUNT, Long.class, this::handleSetSlotAmount);
    }

    // ---------- 中键设置处理槽数量 ----------

    private static final String ACTION_SET_SLOT_AMOUNT = "setSlotAmount";

    /**
     * 槽位是否支持中键设数量：处理输入/输出的 FakeSlot（有数量语义的物品格）。
     * 合成 3x3 槽数量恒 1（hideAmount）、样板槽/空白槽是锁定层，均不参与。
     */
    public boolean isAmountEntrySlot(Slot slot) {
        for (var s : this.getProcessingInputSlots()) {
            if (s == slot) {
                return true;
            }
        }
        for (var s : this.getProcessingOutputSlots()) {
            if (s == slot) {
                return true;
            }
        }
        return false;
    }

    /** 客户端：请求设置某处理槽的物品数量（编码进 client action 载荷发服务端） */
    public void setSlotAmountFromClient(Slot slot, int amount) {
        int idx = -1;
        boolean output = false;
        var inputs = this.getProcessingInputSlots();
        for (int i = 0; i < inputs.length; i++) {
            if (inputs[i] == slot) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            output = true;
            var outs = this.getProcessingOutputSlots();
            for (int i = 0; i < outs.length; i++) {
                if (outs[i] == slot) {
                    idx = i;
                    break;
                }
            }
        }
        if (idx < 0 || idx >= 32) {
            return;
        }
        long enc = (((long) Math.max(1, Math.min(99999, amount))) << 6)
                | ((output ? 1L : 0L) << 5) | idx;
        sendClientAction(ACTION_SET_SLOT_AMOUNT, enc);
    }

    /** 服务端：写回处理输入/输出库存的对应槽（数量夹取 1..99999；空槽无数量语义） */
    private void handleSetSlotAmount(long enc) {
        int idx = (int) (enc & 31L);
        boolean output = (enc & 32L) != 0;
        int amount = (int) Math.max(1, Math.min(99999, enc >> 6));
        var logic = this.host.getLogic();
        var inv = output ? logic.getEncodedOutputInv() : logic.getEncodedInputInv();
        if (idx < 0 || idx >= inv.size()) {
            return;
        }
        var current = inv.getStack(idx);
        if (current == null) {
            return;   // 空槽没有数量语义
        }
        inv.setStack(idx, new appeng.api.stacks.GenericStack(current.what(), amount));
    }

    /**
     * 两个样板槽锁定：<b>菜单服务端层拦截</b>玩家点击交互（点击取放/数字键换位/丢弃
     * 按槽下标拦、双击收集整拦）。槽本体保持原版实例——位置/渲染/同步/编码读写全
     * 原生（输出槽正常展示正在编辑的原样板）。
     * <b>槽实例 NEVER 按下标替换</b>：AEBaseMenu 的语义表（slotsBySemantic）
     * 仍指向旧实例，新槽拿不到样式定位、画到 (0,0) 左上角（实锤）。
     * <p>
     * 1.20.1 的原版点击钩子正是 {@code clicked(int, int, ClickType, Player)}（槽下标在前，
     * 1.21 反而把 Player 挪到了第一位——main 的写法在 15 直接可用）。
     * Shift <b>移入</b>的逐槽拦截（main 的 isValidQuickMoveDestination）在 15 没有
     * 对应钩子——AE2 15 的快移目标判定只看槽自身 mayPlace，此处不做（行为差异
     * 见类注释）；移出侧的锁已由本方法覆盖。
     */
    @Override
    public void clicked(int slotIdx, int button, ClickType clickType, Player player) {
        // 双击收集会从任意 mayPickup 槽间接抽样板（携带物在别处、目标槽不是本包下标），
        // 编辑器里禁用该手势
        if (clickType == ClickType.PICKUP_ALL) {
            return;
        }
        if (slotIdx >= 0 && slotIdx < this.slots.size()) {
            var semantic = this.getSlotSemantic(this.slots.get(slotIdx));
            if (semantic == SlotSemantics.BLANK_PATTERN || semantic == SlotSemantics.ENCODED_PATTERN) {
                return;   // 样板槽锁定：展示用，不可取放
            }
        }
        super.clicked(slotIdx, button, clickType, player);
    }

    /**
     * 发起就地编辑：登记会话（原样板 + 返回锚 + 融合终端清单）后打开本菜单。
     * 调用前须已把原样板放进编辑宿主输出槽（AE2 原生链路自动装载编辑器）。
     * 编辑宿主 = 同网络编码终端部件（{@code MenuLocators.forPart}；本分支 1.20.1
     * 不带无线终端，AE2 15 也没有 locator 接口层，定位器直接用 {@link MenuLocator}）。
     * {@code viaWut}/{@code wutSlot} = 发起方总览的经 WUT 标记与那台 WUT 的背包槽位，
     * 切回总览时原样带回（非经 WUT = false / -1）。
     */
    public static void openFor(ServerPlayer player, MenuLocator editorLocator, ItemStack original,
                               TerminalAnchor returnAnchor, List<String> fusedTerminals,
                               boolean viaWut, int wutSlot) {
        PENDING_SESSIONS.put(player.getUUID(),
                new EditSession(original.copy(), returnAnchor, fusedTerminals, viaWut, wutSlot));
        if (!MenuOpener.open(TYPE, player, editorLocator)) {
            PENDING_SESSIONS.remove(player.getUUID());
        }
    }

    /**
     * 编码 = 就地更新：先走原版编码（输出槽里放着原样板，原版直接原地替换、不耗空白），
     * 成功产出新样板后写回供应器原槽位，<b>并立即清空输出槽</b>——终端里绝不出现
     * 第二条样板（清槽发生在同一动作处理内，客户端同步前就完成，玩家看不到闪现）。
     * 内容没变/编码失败则不动网络。后续再编码时先回注当前目标占位（见方法开头），
     * 同样不消耗空白样板。编码成功后自动切回样板管理总览。
     */
    @Override
    public void encode() {
        ItemStack original = this.session == null ? null : this.session.original();
        if (!this.isClientSide() && original != null
                && this.host.getLogic().getEncodedPatternInv().getStackInSlot(0).isEmpty()) {
            // 输出槽空（上次编码已写回并清槽）→ 回注当前目标占位：原版编码看到
            // "槽里已是样板"走原地替换分支，不向空白样板槽伸手
            this.host.getLogic().getEncodedPatternInv().setItemDirect(0, original.copy());
        }
        super.encode();
        if (this.isClientSide() || original == null) {
            return;
        }
        var encodedSlot = this.host.getLogic().getEncodedPatternInv();
        ItemStack encoded = encodedSlot.getStackInSlot(0);
        if (encoded.isEmpty() || !PatternDetailsHelper.isEncodedPattern(encoded)) {
            return;   // 编码失败（槽里是空白/空）：不动网络，留在编辑器里继续改
        }
        EditSession session = this.session;
        boolean changed = !ItemStack.matches(encoded, original);
        if (changed && this.replaceInNetwork(encoded.copy())) {
            // 继续编辑（理论上切回总览后不会再编码，保留会话以防万一）以最新版本为就地目标
            this.session = new EditSession(encoded.copy(), session.returnAnchor(),
                    session.fusedTerminals(), session.viaWut(), session.wutSlot());
            this.getPlayerInventory().player.sendSystemMessage(Component.translatable(
                    "message.ae2intelligence.pattern_edit.updated").withStyle(ChatFormatting.GREEN));
        } else if (changed) {
            this.session = null;   // 原样板已不在网络：后续编码退回原版行为
            this.getPlayerInventory().player.sendSystemMessage(Component.translatable(
                    "message.ae2intelligence.pattern_edit.original_gone")
                    .withStyle(ChatFormatting.YELLOW));
            return;   // 新样板留在槽里给玩家自取，不切回（玩家可能还要拿走它）
        }
        // 会话拥有输出槽内容（写回了网络/内容没变）：一律清空，绝不残留第二条
        encodedSlot.setItemDirect(0, ItemStack.EMPTY);
        if (this.getPlayerInventory().player instanceof ServerPlayer serverPlayer) {
            this.returnToManager(serverPlayer, session);
        }
    }

    /**
     * 编码完成后切回样板管理总览：先结束会话并关掉本菜单（closeContainer 会同步触发
     * {@link #removed}——输出槽已清空，无副作用），再重开发起方的管理终端界面
     * （OpenPatternManager → 客户端 PatternManageScreen，打开即全量拉取，新样板立刻可见；
     * 返回锚直接透传——有线=部件坐标、无线=会话哨兵，后续轮询按同锚路由）
     */
    private void returnToManager(ServerPlayer player, EditSession session) {
        this.session = null;
        // 无声关容器（doCloseContainer，不发客户端关闭包）：关闭包会走 setScreen(null)
        // →grabMouse 把光标拉回窗口中心（编辑完成回总览时鼠标瞬移的根因，2026-09-12）
        player.doCloseContainer();
        PacketDistributor.sendToPlayer(player, new OpenPatternManager(
                session.returnAnchor(), session.fusedTerminals(), session.viaWut(), session.wutSlot()));
    }

    /** 关界面收尾：输出槽里属于本次会话的内容一律撤回——原样板/最新版拷贝（没编码过
     *  或编码已写回网络）、以及编码失败被原版"退款"出来的空白（占位样板变的）；
     *  写回失败留给玩家自取的新样板不动（此时 session 已置 null） */
    @Override
    public void removed(Player player) {
        if (!player.level().isClientSide() && this.session != null) {
            var inv = this.host.getLogic().getEncodedPatternInv();
            ItemStack left = inv.getStackInSlot(0);
            if (ItemStack.matches(left, this.session.original()) || AEItems.BLANK_PATTERN.isSameAs(left)) {
                inv.setItemDirect(0, ItemStack.EMPTY);
            }
        }
        super.removed(player);
    }

    /**
     * 在宿主网格的样板供应器里按内容找到原样板，原位替换为新样板。
     * 网格来源双模（2026-12-07 无线自持）：部件宿主 = 主节点；物品宿主（无线终端，
     * WTMenuHost 体系）= {@code IActionHost.getActionableNode()}（量子桥卡跨维度优先）。
     * 两类宿主都实现 {@link appeng.api.networking.security.IActionHost}，统一经它取网格。
     */
    private boolean replaceInNetwork(ItemStack replacement) {
        if (!(this.host instanceof appeng.api.networking.security.IActionHost actionHost)) {
            return false;
        }
        var node = actionHost.getActionableNode();
        if (node == null || node.getGrid() == null) {
            return false;
        }
        ItemStack original = this.session.original();
        for (Class<?> machineClass : node.getGrid().getMachineClasses()) {
            if (!PatternContainer.class.isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : node.getGrid().getMachines(machineClass)) {
                if (!(machine instanceof PatternContainer container) || !container.isVisibleInTerminal()) {
                    continue;
                }
                var inv = container.getTerminalPatternInventory();
                for (int slot = 0; slot < inv.size(); slot++) {
                    if (ItemStack.matches(inv.getStackInSlot(slot), original)) {
                        inv.setItemDirect(slot, replacement);
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
