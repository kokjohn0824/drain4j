package com.cht.drain4j.persist;

import java.util.List;
import java.util.Map;

/**
 * 樹節點狀態的持久化模型。
 * <p>
 * 此 record 用於序列化和反序列化 {@link com.cht.drain4j.model.TreeNode} 的狀態，
 * 包含子節點映射和叢集 ID 列表。使用叢集 ID 而非完整叢集物件，
 * 以避免重複儲存和循環引用問題。
 * </p>
 *
 * @param children   子節點映射，key 為 token 字串，value 為子節點狀態
 * @param clusterIds 此節點關聯的叢集 ID 列表
 */
public record TreeNodeState(
    Map<String, TreeNodeState> children,
    List<Long> clusterIds
) {
    /**
     * Compact constructor，負責參數驗證並建立防禦性複製。
     *
     * @throws IllegalArgumentException 若 children 或 clusterIds 為 null
     */
    public TreeNodeState {
        if (children == null) {
            throw new IllegalArgumentException("children cannot be null");
        }
        if (clusterIds == null) {
            throw new IllegalArgumentException("clusterIds cannot be null");
        }
        // 建立不可變的防禦性複製
        children = Map.copyOf(children);
        clusterIds = List.copyOf(clusterIds);
    }
}
