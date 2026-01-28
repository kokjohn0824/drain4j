package com.cht.drain4j.persist;

import java.util.List;
import java.util.Map;

/**
 * Drain 演算法完整狀態的持久化模型。
 * <p>
 * 此 record 用於序列化和反序列化整個 Drain 解析器的狀態，
 * 包含版本資訊、設定雜湊、所有叢集和樹結構。
 * </p>
 * <p>
 * 版本和設定雜湊用於驗證狀態的相容性：
 * <ul>
 *   <li>version: 狀態格式版本，用於偵測不相容的格式變更</li>
 *   <li>configHash: 設定的雜湊值，用於確保設定一致性</li>
 *   <li>maskVersion: 遮罩規則版本，用於追蹤遮罩規則的變更</li>
 * </ul>
 * </p>
 *
 * @param version             狀態格式版本號
 * @param configHash          DrainConfig 的雜湊值
 * @param maskVersion         遮罩規則版本
 * @param nextClusterId       下一個可用的叢集 ID
 * @param clusters            所有叢集狀態的列表
 * @param trees               樹結構映射，key 為日誌長度，value 為對應的樹根節點狀態
 * @param snapshotEpochMillis 快照建立時間戳（epoch 毫秒）
 */
public record DrainState(
    int version,
    String configHash,
    int maskVersion,
    long nextClusterId,
    List<ClusterState> clusters,
    Map<Integer, TreeNodeState> trees,
    long snapshotEpochMillis
) {
    /**
     * 當前狀態格式版本。
     * <p>
     * 當狀態格式發生不相容的變更時，應增加此版本號。
     * </p>
     */
    public static final int CURRENT_VERSION = 1;

    /**
     * Compact constructor，負責參數驗證並建立防禦性複製。
     *
     * @throws IllegalArgumentException 若必要欄位為 null 或 version < 1
     */
    public DrainState {
        if (version < 1) {
            throw new IllegalArgumentException("version must be >= 1");
        }
        if (configHash == null) {
            throw new IllegalArgumentException("configHash cannot be null");
        }
        if (clusters == null) {
            throw new IllegalArgumentException("clusters cannot be null");
        }
        if (trees == null) {
            throw new IllegalArgumentException("trees cannot be null");
        }
        if (snapshotEpochMillis < 0) {
            throw new IllegalArgumentException("snapshotEpochMillis must be >= 0");
        }
        // 建立不可變的防禦性複製
        clusters = List.copyOf(clusters);
        trees = Map.copyOf(trees);
    }

    /**
     * 檢查此狀態是否與當前版本相容。
     *
     * @return 若版本相容則回傳 true
     */
    public boolean isCompatible() {
        return version == CURRENT_VERSION;
    }
}
