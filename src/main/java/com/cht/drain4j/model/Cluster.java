package com.cht.drain4j.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 日誌模板叢集類別。
 * <p>
 * 代表 Drain 演算法中的一個日誌叢集，包含叢集 ID、模板 tokens、
 * 日誌計數以及最後存取時間。此類別提供模板更新功能，
 * 當新日誌匹配但某些位置不同時，會將這些位置替換為萬用字元。
 * </p>
 * <p>
 * 此類別是可變的（mutable），用於在日誌解析過程中動態更新模板。
 * 所有公開方法都是執行緒安全的。
 * </p>
 */
public final class Cluster {

    /**
     * 預設的萬用字元，用於表示可變參數位置。
     */
    public static final String WILDCARD = "<*>";

    /**
     * 叢集的唯一識別碼。
     */
    private final long id;

    /**
     * 模板 tokens 列表。
     * 使用 ArrayList 以便於更新操作。
     */
    private final List<String> templateTokens;

    /**
     * 此叢集匹配的日誌數量。
     */
    private long size;

    /**
     * 最後一次存取此叢集的時間戳（epoch 毫秒）。
     */
    private long lastSeenEpochMillis;

    /**
     * 用於同步的鎖物件。
     */
    private final Object lock = new Object();

    /**
     * 建立一個新的 Cluster 實例。
     *
     * @param id             叢集的唯一識別碼
     * @param templateTokens 初始模板 tokens 列表
     * @throws IllegalArgumentException 若 templateTokens 為 null
     */
    public Cluster(long id, List<String> templateTokens) {
        if (templateTokens == null) {
            throw new IllegalArgumentException("templateTokens cannot be null");
        }
        this.id = id;
        // 使用 ArrayList 進行防禦性複製，並保持可變性以支援模板更新
        this.templateTokens = new ArrayList<>(templateTokens);
        this.size = 1;
        this.lastSeenEpochMillis = System.currentTimeMillis();
    }

    /**
     * 建立一個新的 Cluster 實例，並指定初始大小和時間戳。
     * <p>
     * 此建構子主要用於從持久化儲存還原叢集。
     * </p>
     *
     * @param id                  叢集的唯一識別碼
     * @param templateTokens      模板 tokens 列表
     * @param size                叢集大小（匹配的日誌數量）
     * @param lastSeenEpochMillis 最後存取時間戳（epoch 毫秒）
     * @throws IllegalArgumentException 若 templateTokens 為 null 或 size &lt; 1
     */
    public Cluster(long id, List<String> templateTokens, long size, long lastSeenEpochMillis) {
        if (templateTokens == null) {
            throw new IllegalArgumentException("templateTokens cannot be null");
        }
        if (size < 1) {
            throw new IllegalArgumentException("size must be >= 1");
        }
        this.id = id;
        this.templateTokens = new ArrayList<>(templateTokens);
        this.size = size;
        this.lastSeenEpochMillis = lastSeenEpochMillis;
    }

    /**
     * 取得叢集的唯一識別碼。
     *
     * @return 叢集 ID
     */
    public long getId() {
        return id;
    }

    /**
     * 取得模板 tokens 的不可變副本。
     *
     * @return 模板 tokens 的不可變列表
     */
    public List<String> getTemplateTokens() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(templateTokens));
        }
    }

    /**
     * 取得叢集大小（匹配的日誌數量）。
     *
     * @return 叢集大小
     */
    public long getSize() {
        synchronized (lock) {
            return size;
        }
    }

    /**
     * 取得最後一次存取此叢集的時間戳。
     *
     * @return 最後存取時間戳（epoch 毫秒）
     */
    public long getLastSeenEpochMillis() {
        synchronized (lock) {
            return lastSeenEpochMillis;
        }
    }

    /**
     * 取得模板字串，以空格連接所有 tokens。
     *
     * @return 模板字串
     */
    public String getTemplateString() {
        synchronized (lock) {
            return String.join(" ", templateTokens);
        }
    }

    /**
     * 更新模板：比較輸入 tokens 與現有模板，將不匹配的位置替換為萬用字元。
     *
     * <p>此方法會：</p>
     * <ul>
     *   <li>將 size 增加 1</li>
     *   <li>更新 lastSeenEpochMillis 為當前時間</li>
     *   <li>比較每個位置的 token，若不同則替換為萬用字元</li>
     * </ul>
     *
     * <p>
     * 注意：此方法假設輸入 tokens 的長度與模板長度相同。
     * 若長度不同，將只處理較短的部分。
     * </p>
     *
     * @param newTokens 新日誌的 tokens 列表
     * @throws IllegalArgumentException 若 newTokens 為 null
     */
    public void updateTemplate(List<String> newTokens) {
        if (newTokens == null) {
            throw new IllegalArgumentException("newTokens cannot be null");
        }

        synchronized (lock) {
            // 增加計數並更新時間戳
            size++;
            lastSeenEpochMillis = System.currentTimeMillis();

            // 比較並更新模板
            int minLength = Math.min(templateTokens.size(), newTokens.size());
            for (int i = 0; i < minLength; i++) {
                String templateToken = templateTokens.get(i);
                String newToken = newTokens.get(i);

                // 若模板位置已是萬用字元，則跳過
                if (WILDCARD.equals(templateToken)) {
                    continue;
                }

                // 若 tokens 不同，則替換為萬用字元
                if (!templateToken.equals(newToken)) {
                    templateTokens.set(i, WILDCARD);
                }
            }
        }
    }

    /**
     * 更新最後存取時間為當前時間。
     * <p>
     * 此方法不會增加 size，僅用於標記叢集被存取過。
     * </p>
     */
    public void touch() {
        synchronized (lock) {
            lastSeenEpochMillis = System.currentTimeMillis();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Cluster cluster = (Cluster) o;
        return id == cluster.id;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        synchronized (lock) {
            return "Cluster{" +
                    "id=" + id +
                    ", template='" + getTemplateString() + '\'' +
                    ", size=" + size +
                    ", lastSeenEpochMillis=" + lastSeenEpochMillis +
                    '}';
        }
    }
}
