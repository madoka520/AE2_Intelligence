/**
 * AE2 Intelligence 对外 API（其它模组可调用）。
 * <p>
 * 目前提供：<b>终端融合注册</b>——把贵模组的样板管理终端注册为智能样板管理终端的
 * 可融合目标（合成吸收 + 界面"切换终端"按钮直达）。自动检测已覆盖按 AE2 惯例实现
 * {@code IPatternAccessTermMenuHost} 的部件；本 API 用于补充/覆盖菜单解析，
 * 或注册不走自动检测通道的终端。见 {@link io.github.madoka520.ae2intelligence.api.AE2IntelligenceAPI}。
 * <p>
 * 约定：仅新增公开类与方法，已发布的签名不破坏性变更。
 */
package io.github.madoka520.ae2intelligence.api;
