/**
 * 真实容器菜单（公共侧）：与纯客户端屏幕（client/gui）相对，这里走原版
 * AbstractContainerMenu 链路——光标拿放/Shift 快速移动/拖拽分组/数字键换位
 * 全部由容器框架提供。两个菜单的 MenuType 都由菜单类自己构建（{@code TYPE} 常量），
 * 登记在 registry.ModMenus。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.menu.PatternCacheMenu}〔管理〕（样板缓存空间）：
 * "暂时没用的已编码样板"存放容器，数据在样板缓存器方块实体的自身库存里
 * （{@link io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity}）。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu}〔管理入口，菜单基建复用编码终端〕（样板就地编辑）：
 * 继承 AE2 样板编码终端菜单，编码保存把新样板写回供应器原槽位（样板管理总览双击入口）。
 */
package io.github.madoka520.ae2intelligence.menu;
