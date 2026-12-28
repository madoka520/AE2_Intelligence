/**
 * 智能合成树界面的网络载荷（S2C/C2S）。
 * <p>
 * 载荷定义（record）统一收在 {@link io.github.madoka520.ae2intelligence.network.records} 子包
 * （一载荷一文件）；本包只留注册入口 SmartTreeNetwork 与服务端处理 SmartTreeHandlers。
 * 界面为纯客户端屏幕（无容器菜单），与服务端部件的全部交互经由这些载荷：
 * C2S 携带 {@link io.github.madoka520.ae2intelligence.network.records.TerminalAnchor} 锚点
 * 定位服务端会话宿主（有线部件 / 无线自持会话），处理逻辑在本包
 * {@link io.github.madoka520.ae2intelligence.network.SmartTreeHandlers}
 * （统一骨架：定位宿主 → 应用变更 → 重发整棵树）。
 * 收割配方/材料配方的传输定义（域记录）在 crafting.records 包：ExternalRecipeDef / MaterialRecipeDef。
 * 载荷归属：树屏载荷〔编码〕（OpenScreen/TreeDataPayload/StorageItems/SetTarget/Toggle 系列/SelectRecipe/
 * ExternalRecipes/ChemicalRecipes/BatchEncodePatterns/OpenPatternEditor/SwitchEncodingTerminal/ReturnToTree…）、
 * 总览与缓存载荷〔管理〕（OpenPatternManager/PatternGraph/PatternDef/PatternLink/RequestPatternList/
 * TakePattern/EditExistingPattern/OpenPatternCache/SetCacheScroll/SwitchPatternTerminal/ReturnToManager…）、
 * WUT 终端切换〔跨侧〕（SelectWutTerminal=新版 ae2wtlib 的终端选择小窗 / CycleWutTerminal=旧版的循环切换，
 * 客户端按 ae2wtlib 版本号二选一地发）。
 * 树数据为序列化字符串，超 32767 字符会踢连接，服务端统一经
 * {@link io.github.madoka520.ae2intelligence.network.records.TreeDataPayload#send} 分块发送。
 * <p>
 * 依赖方向：发送方（部件、无线会话、菜单、元件）只认识 {@code network.records}——
 * 载荷、锚点 {@code TerminalAnchor}、分块工具都在那边；本包的两个类在公共侧的最上层：
 * {@code SmartTreeHandlers} 把收到的 C2S 分发给部件 / 无线会话，{@code SmartTreeNetwork}
 * 只做登记、不引用任何屏幕类——S2C 经 {@code SmartTreeNetwork.ClientReceiver} 交给客户端
 * 装入的落点（{@code client.ClientPayloadReceiver}）。
 */
package io.github.madoka520.ae2intelligence.network;

import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
