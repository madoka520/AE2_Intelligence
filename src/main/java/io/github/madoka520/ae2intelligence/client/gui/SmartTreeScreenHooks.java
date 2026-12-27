package io.github.madoka520.ae2intelligence.client.gui;

import net.minecraftforge.fml.loading.FMLEnvironment;
import io.github.madoka520.ae2intelligence.network.records.StorageItems;
import io.github.madoka520.ae2intelligence.network.records.TreeDataPayload;
/**
 * S2C 载荷进入客户端屏幕的钩子。独立成类以隔离客户端类加载，
 * 服务端不会触碰 SmartTreeScreen。
 */
public final class SmartTreeScreenHooks {

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeScreenHooks() {
    }

    /** S2C 网络存储清单投递到打开中的智能树屏幕 */
    public static void storageItems(StorageItems payload) {
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        SmartTreeScreen.ifOpen(screen -> screen.onStorageItems(payload));
    }

    // ---------- 树数据分块组装（超长树单包会超 32767 字符上限炸连接） ----------

    private static String[] treeParts = null;
    private static int treePartsReceived = 0;

    /** S2C 树数据（分块序列在此组装为整棵）投递到打开中的智能树屏幕 */
    public static void treeData(TreeDataPayload payload) {
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        String data;
        if (payload.partCount() <= 1) {
            // 单块：直接投递（并清掉可能残留的半个分块序列）
            treeParts = null;
            treePartsReceived = 0;
            data = payload.data();
        } else {
            if (payload.partIndex() == 0 || treeParts == null || treeParts.length != payload.partCount()) {
                treeParts = new String[payload.partCount()];
                treePartsReceived = 0;
            }
            if (treeParts[payload.partIndex()] == null) {
                treePartsReceived++;
            }
            treeParts[payload.partIndex()] = payload.data();
            if (treePartsReceived < treeParts.length) {
                return; // 等其余分块到齐（同一连接内顺序送达）
            }
            var assembled = new StringBuilder();
            for (String part : treeParts) {
                assembled.append(part);
            }
            data = assembled.toString();
            treeParts = null;
            treePartsReceived = 0;
        }
        String fullData = data;
        SmartTreeScreen.ifOpen(screen -> screen.onTreeData(fullData));
    }
}
