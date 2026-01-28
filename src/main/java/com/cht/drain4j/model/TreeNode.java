package com.cht.drain4j.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Drain 演算法的樹節點類別。
 * <p>
 * 此類別代表 Drain 前綴樹中的一個節點，包含子節點映射和叢集列表。
 * 樹結構用於高效地組織和搜尋日誌模板，根據日誌的 token 序列
 * 快速定位可能匹配的叢集。
 * </p>
 * <p>
 * 節點支援最大子節點數限制，當超過限制時會使用萬用字元節點
 * 來合併新的子節點，以控制樹的大小和記憶體使用。
 * </p>
 * <p>
 * 此類別是可變的（mutable），所有公開方法都是執行緒安全的。
 * </p>
 */
public final class TreeNode {

    /**
     * 萬用字元 key，用於表示超過最大子節點數時的通用節點。
     */
    public static final String WILDCARD_KEY = "<*>";

    /**
     * 子節點映射，key 為 token 字串，value 為對應的子節點。
     */
    private final Map<String, TreeNode> children;

    /**
     * 此節點關聯的叢集列表。
     * 只有葉節點（深度等於 maxDepth 的節點）才會包含叢集。
     */
    private final List<Cluster> clusters;

    /**
     * 用於同步的鎖物件。
     */
    private final Object lock = new Object();

    /**
     * 建立一個新的空 TreeNode 實例。
     */
    public TreeNode() {
        this.children = new HashMap<>();
        this.clusters = new ArrayList<>();
    }

    /**
     * 取得子節點映射的不可變視圖。
     *
     * @return 子節點映射的不可變視圖
     */
    public Map<String, TreeNode> getChildren() {
        synchronized (lock) {
            return Collections.unmodifiableMap(new HashMap<>(children));
        }
    }

    /**
     * 取得叢集列表的不可變視圖。
     *
     * @return 叢集列表的不可變視圖
     */
    public List<Cluster> getClusters() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(clusters));
        }
    }

    /**
     * 取得子節點數量。
     *
     * @return 子節點數量
     */
    public int getChildCount() {
        synchronized (lock) {
            return children.size();
        }
    }

    /**
     * 取得叢集數量。
     *
     * @return 叢集數量
     */
    public int getClusterCount() {
        synchronized (lock) {
            return clusters.size();
        }
    }

    /**
     * 根據 key 取得子節點。
     *
     * @param key 子節點的 key（token 字串）
     * @return 對應的子節點，若不存在則回傳 null
     */
    public TreeNode getChild(String key) {
        synchronized (lock) {
            return children.get(key);
        }
    }

    /**
     * 檢查是否有指定 key 的子節點。
     *
     * @param key 子節點的 key（token 字串）
     * @return 若存在則回傳 true，否則回傳 false
     */
    public boolean hasChild(String key) {
        synchronized (lock) {
            return children.containsKey(key);
        }
    }

    /**
     * 取得或建立子節點，支援最大子節點數限制。
     * <p>
     * 此方法的行為如下：
     * <ul>
     *   <li>若指定 key 的子節點已存在，直接回傳該子節點</li>
     *   <li>若子節點數量未達到 maxChildren，建立新子節點並回傳</li>
     *   <li>若子節點數量已達到 maxChildren，回傳萬用字元節點
     *       （若不存在則先建立）</li>
     * </ul>
     * </p>
     *
     * @param key         子節點的 key（token 字串）
     * @param maxChildren 最大子節點數限制
     * @return 對應的子節點（可能是新建立的、已存在的、或萬用字元節點）
     * @throws IllegalArgumentException 若 key 為 null 或 maxChildren < 1
     */
    public TreeNode getOrCreateChild(String key, int maxChildren) {
        if (key == null) {
            throw new IllegalArgumentException("key cannot be null");
        }
        if (maxChildren < 1) {
            throw new IllegalArgumentException("maxChildren must be >= 1");
        }

        synchronized (lock) {
            // 若指定 key 的子節點已存在，直接回傳
            TreeNode existingChild = children.get(key);
            if (existingChild != null) {
                return existingChild;
            }

            // 若子節點數量未達到限制，建立新子節點
            if (children.size() < maxChildren) {
                TreeNode newChild = new TreeNode();
                children.put(key, newChild);
                return newChild;
            }

            // 已達到最大子節點數，使用萬用字元節點
            TreeNode wildcardChild = children.get(WILDCARD_KEY);
            if (wildcardChild == null) {
                wildcardChild = new TreeNode();
                children.put(WILDCARD_KEY, wildcardChild);
            }
            return wildcardChild;
        }
    }

    /**
     * 新增叢集到此節點。
     *
     * @param cluster 要新增的叢集
     * @throws IllegalArgumentException 若 cluster 為 null
     */
    public void addCluster(Cluster cluster) {
        if (cluster == null) {
            throw new IllegalArgumentException("cluster cannot be null");
        }

        synchronized (lock) {
            clusters.add(cluster);
        }
    }

    /**
     * 從此節點移除叢集。
     *
     * @param cluster 要移除的叢集
     * @return 若成功移除則回傳 true，若叢集不存在則回傳 false
     */
    public boolean removeCluster(Cluster cluster) {
        synchronized (lock) {
            return clusters.remove(cluster);
        }
    }

    /**
     * 清除此節點的所有子節點和叢集。
     */
    public void clear() {
        synchronized (lock) {
            children.clear();
            clusters.clear();
        }
    }

    @Override
    public String toString() {
        synchronized (lock) {
            return "TreeNode{" +
                    "childCount=" + children.size() +
                    ", clusterCount=" + clusters.size() +
                    '}';
        }
    }
}
