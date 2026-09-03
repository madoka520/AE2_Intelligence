package io.github.madoka520.ae2intelligence.network;

import net.neoforged.fml.loading.FMLEnvironment;

/**
 * S2C 载荷进入客户端屏幕的钩子。独立成类以隔离客户端类加载，
 * 服务端不会触碰 SmartTreeScreen。
 */
public final class SmartTreeScreenHooks {

    private SmartTreeScreenHooks() {
    }

    public static void searchResults(SmartTreeNetwork.SearchResults payload) {
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen.ifOpen(screen -> screen.onSearchResults(payload));
    }

    public static void treeData(SmartTreeNetwork.TreeData payload) {
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen.ifOpen(screen -> screen.onTreeData(payload));
    }
}
