/**
 * owo-ui 的<b>本地精简实现</b>（1.20.1 版本线专用）：Forge 1.20.1 上没有 owo-lib（那个项目只发
 * Fabric / Quilt / NeoForge），而主线的界面代码是按 owo 的 API 写的。这里只实现主线界面实际用到的
 * 那一部分，<b>类名、方法签名、包结构与 owo 保持一致</b>（core / base / container / component），
 * 业务界面文件只需要换 import 就能原样编译——以后主线（1.21.1 / owo-lib）的修复 cherry-pick 过来
 * 不用在界面组装代码上重新改写。
 * <p>
 * 实现范围：流式布局（竖排 / 横排 / 网格）、尺寸策略 fixed / content / fill、内边距 / 外边距 / 间隙 /
 * 对齐、绝对定位、zIndex 绘制序、滚动容器、覆盖层、物品格 / 文字标签 / 搜索框、组件级 tooltip、
 * 鼠标按下 / 进入 / 离开事件、焦点（搜索框）。owo 的动画系统、XML / UI 模型解析、检视器等
 * 主线没用到的部分不实现。
 */
package io.github.madoka520.ae2intelligence.client.ui.owo;
