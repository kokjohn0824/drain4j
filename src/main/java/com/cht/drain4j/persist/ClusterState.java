package com.cht.drain4j.persist;

import java.util.List;

/**
 * 叢集狀態的持久化模型。
 * <p>
 * 此 record 用於序列化和反序列化 {@link com.cht.drain4j.model.Cluster} 的狀態，
 * 包含叢集的所有必要資訊以便於持久化儲存和還原。
 * </p>
 *
 * @param id                  叢集的唯一識別碼
 * @param templateTokens      模板 tokens 列表
 * @param size                叢集大小（匹配的日誌數量）
 * @param lastSeenEpochMillis 最後存取時間戳（epoch 毫秒）
 */
public record ClusterState(
    long id,
    List<String> templateTokens,
    long size,
    long lastSeenEpochMillis
) {
    /**
     * Compact constructor，負責參數驗證並建立防禦性複製。
     *
     * @throws IllegalArgumentException 若 templateTokens 為 null 或 size &lt; 1
     */
    public ClusterState {
        if (templateTokens == null) {
            throw new IllegalArgumentException("templateTokens cannot be null");
        }
        if (size < 1) {
            throw new IllegalArgumentException("size must be >= 1");
        }
        // 建立不可變的防禦性複製
        templateTokens = List.copyOf(templateTokens);
    }
}
