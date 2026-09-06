/**
 * 智能合成树界面的网络载荷（S2C/C2S）。
 * <p>
 * 界面为纯客户端屏幕（无容器菜单），与服务端部件的全部交互经由这些载荷：
 * C2S 携带部件位置（方块坐标 + 朝向）定位服务端部件实例，处理逻辑在
 * {@link io.github.madoka520.ae2intelligence.parts.SmartTreeHandlers}。
 * 树数据为序列化字符串，超 32767 字符会踢连接，服务端统一经
 * {@link io.github.madoka520.ae2intelligence.network.SmartTreeNetwork#sendTreeData}
 * 分块发送，客户端由
 * {@link io.github.madoka520.ae2intelligence.network.SmartTreeScreenHooks} 组装后投递屏幕
 * （独立成类以隔离客户端类加载，服务端不触碰 SmartTreeScreen）。
 */
package io.github.madoka520.ae2intelligence.network;
