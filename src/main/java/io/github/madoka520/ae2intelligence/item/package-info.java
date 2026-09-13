/**
 * 可选联动提供的物品（依赖第三方模组时的条件注册）。目前是 AE2WirelessTerminalLibrary 的
 * 两个无线终端：无线智能样板编码终端〔编码〕
 * （{@link io.github.madoka520.ae2intelligence.item.WirelessSmartTerminalItem}）与
 * 无线智能样板管理终端〔管理〕（WirelessSmartAccessTerminalItem，判别走
 * WirelessSmartAccessTerminals 静态门面，零 ItemWT 类型引用）：
 * 仅当 ae2wtlib 在场时注册，缺库时物品/配方/创造页条目全部缺席。
 */
package io.github.madoka520.ae2intelligence.item;
