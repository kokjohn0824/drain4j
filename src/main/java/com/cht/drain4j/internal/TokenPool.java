package com.cht.drain4j.internal;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Token 字串池，用於 intern 常見的 token，減少重複字串的記憶體使用。
 * <p>
 * 此類別提供類似 {@link String#intern()} 的功能，但使用應用層級的字串池
 * 而非 JVM 的字串常數池。這樣可以：</p>
 * <ul>
 *   <li>避免污染 JVM 字串常數池</li>
 *   <li>提供更好的記憶體控制（可設定最大容量）</li>
 *   <li>支援執行緒安全的並發存取</li>
 *   <li>可追蹤統計資訊</li>
 * </ul>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 使用預設配置
 * TokenPool pool = new TokenPool();
 *
 * // intern 字串
 * String interned1 = pool.intern("ERROR");
 * String interned2 = pool.intern("ERROR");
 * assert interned1 == interned2; // 同一個實例
 *
 * // 使用自訂最大容量
 * TokenPool customPool = new TokenPool(10000);
 *
 * // 查詢統計資訊
 * TokenPool.Stats stats = pool.getStats();
 * System.out.println("Pool size: " + stats.size());
 * System.out.println("Hit rate: " + stats.hitRate());
 * }</pre>
 *
 * <p>此類別是執行緒安全的。</p>
 *
 * @see String#intern()
 */
public final class TokenPool {

    /**
     * 預設最大池容量：100,000 個字串。
     */
    public static final int DEFAULT_MAX_SIZE = 100_000;

    /**
     * 預設最大字串長度：256 字元。
     * 超過此長度的字串不會被 intern。
     */
    public static final int DEFAULT_MAX_STRING_LENGTH = 256;

    /**
     * 字串池，使用 ConcurrentHashMap 確保執行緒安全。
     * Key 和 Value 都是同一個字串實例。
     */
    private final ConcurrentHashMap<String, String> pool;

    /**
     * 最大池容量。
     */
    private final int maxSize;

    /**
     * 最大字串長度，超過此長度的字串不會被 intern。
     */
    private final int maxStringLength;

    /**
     * 命中次數計數器。
     */
    private final AtomicLong hitCount;

    /**
     * 未命中次數計數器。
     */
    private final AtomicLong missCount;

    /**
     * 使用預設配置建立 TokenPool 實例。
     *
     * <p>預設配置：</p>
     * <ul>
     *   <li>最大容量：{@value #DEFAULT_MAX_SIZE}</li>
     *   <li>最大字串長度：{@value #DEFAULT_MAX_STRING_LENGTH}</li>
     * </ul>
     */
    public TokenPool() {
        this(DEFAULT_MAX_SIZE, DEFAULT_MAX_STRING_LENGTH);
    }

    /**
     * 使用自訂最大容量建立 TokenPool 實例。
     *
     * @param maxSize 最大池容量，必須大於 0
     * @throws IllegalArgumentException 當 maxSize 小於或等於 0 時拋出
     */
    public TokenPool(int maxSize) {
        this(maxSize, DEFAULT_MAX_STRING_LENGTH);
    }

    /**
     * 使用自訂配置建立 TokenPool 實例。
     *
     * @param maxSize         最大池容量，必須大於 0
     * @param maxStringLength 最大字串長度，必須大於 0
     * @throws IllegalArgumentException 當 maxSize 小於或等於 0 時拋出
     * @throws IllegalArgumentException 當 maxStringLength 小於或等於 0 時拋出
     */
    public TokenPool(int maxSize, int maxStringLength) {
        if (maxSize <= 0) {
            throw new IllegalArgumentException("maxSize must be positive, got: " + maxSize);
        }
        if (maxStringLength <= 0) {
            throw new IllegalArgumentException("maxStringLength must be positive, got: " + maxStringLength);
        }
        this.maxSize = maxSize;
        this.maxStringLength = maxStringLength;
        // 使用適當的初始容量以減少擴容次數
        this.pool = new ConcurrentHashMap<>(Math.min(maxSize, 16384));
        this.hitCount = new AtomicLong(0);
        this.missCount = new AtomicLong(0);
    }

    /**
     * 將字串加入池中並回傳池中的正規實例。
     * <p>
     * 若字串已存在於池中，回傳池中的現有實例。
     * 若字串不存在且池未滿，將字串加入池中並回傳。
     * 若字串不存在但池已滿，直接回傳原字串（不加入池中）。
     * 若字串為 null 或超過最大長度限制，直接回傳原字串。
     * </p>
     *
     * @param str 要 intern 的字串
     * @return 池中的正規實例，若字串為 null 則回傳 null
     */
    public String intern(String str) {
        // 處理 null 輸入
        if (str == null) {
            return null;
        }

        // 檢查字串長度限制
        if (str.length() > maxStringLength) {
            missCount.incrementAndGet();
            return str;
        }

        // 嘗試從池中取得現有實例
        String existing = pool.get(str);
        if (existing != null) {
            hitCount.incrementAndGet();
            return existing;
        }

        // 檢查池容量限制
        if (pool.size() >= maxSize) {
            missCount.incrementAndGet();
            return str;
        }

        // 嘗試加入池中（使用 putIfAbsent 確保執行緒安全）
        String previous = pool.putIfAbsent(str, str);
        if (previous != null) {
            // 其他執行緒已經加入了相同的字串
            hitCount.incrementAndGet();
            return previous;
        }

        // 成功加入新字串
        missCount.incrementAndGet();
        return str;
    }

    /**
     * 檢查字串是否存在於池中。
     *
     * @param str 要檢查的字串
     * @return 若字串存在於池中則回傳 {@code true}
     */
    public boolean contains(String str) {
        if (str == null) {
            return false;
        }
        return pool.containsKey(str);
    }

    /**
     * 取得池中的字串數量。
     *
     * @return 池中的字串數量
     */
    public int size() {
        return pool.size();
    }

    /**
     * 檢查池是否為空。
     *
     * @return 若池為空則回傳 {@code true}
     */
    public boolean isEmpty() {
        return pool.isEmpty();
    }

    /**
     * 檢查池是否已滿。
     *
     * @return 若池已達最大容量則回傳 {@code true}
     */
    public boolean isFull() {
        return pool.size() >= maxSize;
    }

    /**
     * 清空池中所有字串。
     * <p>
     * 注意：此操作不會重置統計計數器。
     * 若需要重置統計資訊，請使用 {@link #resetStats()}。
     * </p>
     */
    public void clear() {
        pool.clear();
    }

    /**
     * 重置統計計數器。
     */
    public void resetStats() {
        hitCount.set(0);
        missCount.set(0);
    }

    /**
     * 取得目前設定的最大容量。
     *
     * @return 最大池容量
     */
    public int getMaxSize() {
        return maxSize;
    }

    /**
     * 取得目前設定的最大字串長度。
     *
     * @return 最大字串長度
     */
    public int getMaxStringLength() {
        return maxStringLength;
    }

    /**
     * 取得池的統計資訊。
     *
     * @return 統計資訊物件
     */
    public Stats getStats() {
        return new Stats(
                pool.size(),
                maxSize,
                hitCount.get(),
                missCount.get()
        );
    }

    @Override
    public String toString() {
        Stats stats = getStats();
        return String.format("TokenPool{size=%d/%d, hitRate=%.2f%%}",
                stats.size(), maxSize, stats.hitRate() * 100);
    }

    /**
     * TokenPool 的統計資訊。
     * <p>
     * 此類別為不可變物件，包含池的容量、命中率等統計資訊。
     * </p>
     */
    public static final class Stats {

        private final int size;
        private final int maxSize;
        private final long hitCount;
        private final long missCount;

        /**
         * 建立統計資訊實例。
         *
         * @param size      當前池大小
         * @param maxSize   最大池容量
         * @param hitCount  命中次數
         * @param missCount 未命中次數
         */
        public Stats(int size, int maxSize, long hitCount, long missCount) {
            this.size = size;
            this.maxSize = maxSize;
            this.hitCount = hitCount;
            this.missCount = missCount;
        }

        /**
         * 取得當前池大小。
         *
         * @return 池中的字串數量
         */
        public int size() {
            return size;
        }

        /**
         * 取得最大池容量。
         *
         * @return 最大容量
         */
        public int maxSize() {
            return maxSize;
        }

        /**
         * 取得命中次數。
         *
         * @return 命中次數
         */
        public long hitCount() {
            return hitCount;
        }

        /**
         * 取得未命中次數。
         *
         * @return 未命中次數
         */
        public long missCount() {
            return missCount;
        }

        /**
         * 取得總請求次數。
         *
         * @return 命中次數 + 未命中次數
         */
        public long totalRequests() {
            return hitCount + missCount;
        }

        /**
         * 計算命中率。
         *
         * @return 命中率，範圍 0.0 ~ 1.0。若無請求則回傳 0.0
         */
        public double hitRate() {
            long total = totalRequests();
            if (total == 0) {
                return 0.0;
            }
            return (double) hitCount / total;
        }

        /**
         * 計算池的使用率。
         *
         * @return 使用率，範圍 0.0 ~ 1.0
         */
        public double utilizationRate() {
            return (double) size / maxSize;
        }

        @Override
        public String toString() {
            return String.format(
                    "Stats{size=%d, maxSize=%d, hitCount=%d, missCount=%d, hitRate=%.2f%%}",
                    size, maxSize, hitCount, missCount, hitRate() * 100
            );
        }
    }
}
