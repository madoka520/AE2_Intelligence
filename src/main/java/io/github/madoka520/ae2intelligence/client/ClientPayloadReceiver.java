package io.github.madoka520.ae2intelligence.client;

import io.github.madoka520.ae2intelligence.client.gui.MiscCellConfigScreen;
import io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreenHooks;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import io.github.madoka520.ae2intelligence.network.records.OpenScreen;
import io.github.madoka520.ae2intelligence.network.records.PatternGraph;
import io.github.madoka520.ae2intelligence.network.records.StorageItems;
import io.github.madoka520.ae2intelligence.network.records.TreeDataPayload;

/**
 * S2C 载荷的客户端落点：把公共网络层递来的载荷交给对应屏幕。全模组只有这里把
 * 「网络层 → 屏幕」接起来（client.ClientSetup 在加载期装入 SmartTreeNetwork）。
 */
final class ClientPayloadReceiver implements SmartTreeNetwork.ClientReceiver {

    @Override
    public void openScreen(OpenScreen payload) {
        SmartTreeScreen.open(payload);
    }

    @Override
    public void storageItems(StorageItems payload) {
        SmartTreeScreenHooks.storageItems(payload);
    }

    @Override
    public void treeData(TreeDataPayload payload) {
        SmartTreeScreenHooks.treeData(payload);
    }

    @Override
    public void openPatternManager(OpenPatternManager payload) {
        PatternManageScreen.open(payload);
    }

    @Override
    public void patternGraph(PatternGraph payload) {
        PatternManageScreen.onPatternGraph(payload);
    }

    @Override
    public void openMiscCellConfig(OpenMiscCellConfig payload) {
        MiscCellConfigScreen.open(payload);
    }
}
