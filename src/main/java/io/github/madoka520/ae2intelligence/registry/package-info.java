/**
 * 本模组注册对象的持有者（物品、容器菜单、创造物品栏）。
 * <p>
 * 这里的注册要 new 各功能包的类（部件、元件、菜单），所以本包依赖功能包；功能包只从本包取
 * 自己要用的 holder，NEVER 反向把「功能类自己构造时要读的注册对象」放进来——那种注册跟着
 * 功能走（样板缓存器的方块在 block.PatternCacheBlocks，终端融合配方在 crafting，
 * ae2wtlib 的无线终端在 wireless.WirelessTerminalHooks），否则两包互相依赖。
 * 共用的底座（mod id / 日志 / 数据组件）在 core，配置在 config。
 */
package io.github.madoka520.ae2intelligence.registry;
