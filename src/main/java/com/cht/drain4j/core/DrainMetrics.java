package com.cht.drain4j.core;

/**
 * Drain 演算法指標收集介面。
 * <p>
 * 此介面定義了用於監控 Drain 演算法執行狀況的指標收集方法。
 * 實作此介面可以整合各種監控系統（如 Micrometer、Prometheus 等），
 * 以追蹤解析效能、遮罩操作、叢集驅逐和叢集數量等關鍵指標。
 * </p>
 * <p>
 * 預設提供 {@link #noop()} 方法回傳空實作，適用於不需要指標收集的場景。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 使用空實作（不收集指標）
 * DrainMetrics metrics = DrainMetrics.noop();
 *
 * // 記錄解析操作
 * long startTime = System.nanoTime();
 * ParseResult result = parser.parse(logLine);
 * metrics.recordParse(System.nanoTime() - startTime, result.isNewCluster());
 * }</pre>
 *
 * @see DrainParser
 * @see DrainEngine
 */
public interface DrainMetrics {

    /**
     * 記錄日誌解析操作的指標。
     * <p>
     * 此方法應在每次解析操作完成後呼叫，用於追蹤解析效能和結果。
     * </p>
     *
     * @param durationNanos 解析操作耗時（奈秒）
     * @param isNewCluster  是否建立了新叢集。{@code true} 表示此日誌產生了新叢集，
     *                      {@code false} 表示匹配到現有叢集
     */
    void recordParse(long durationNanos, boolean isNewCluster);

    /**
     * 記錄遮罩操作的指標。
     * <p>
     * 此方法應在每次遮罩操作完成後呼叫，用於追蹤遮罩處理的效能。
     * </p>
     *
     * @param durationNanos 遮罩操作耗時（奈秒）
     */
    void recordMask(long durationNanos);

    /**
     * 記錄叢集驅逐事件。
     * <p>
     * 當因達到最大叢集數限制而需要驅逐叢集時呼叫此方法。
     * 這有助於監控叢集管理策略的效果。
     * </p>
     */
    void recordEviction();

    /**
     * 更新目前的叢集數量。
     * <p>
     * 此方法用於追蹤叢集數量的變化趨勢，應在叢集數量變更時呼叫。
     * </p>
     *
     * @param count 目前的叢集總數，必須為非負數
     */
    void updateClusterCount(int count);

    /**
     * 取得空實作的 DrainMetrics 實例。
     * <p>
     * 空實作不會執行任何實際操作，適用於不需要指標收集的場景。
     * 此方法總是回傳同一個單例實例。
     * </p>
     *
     * @return 空實作的 DrainMetrics 實例，永不為 {@code null}
     */
    static DrainMetrics noop() {
        return NoopMetrics.INSTANCE;
    }
}

/**
 * DrainMetrics 的空實作。
 * <p>
 * 此類別實作所有 {@link DrainMetrics} 方法但不執行任何操作，
 * 適用於不需要指標收集的場景。使用單例模式確保記憶體效率。
 * </p>
 */
final class NoopMetrics implements DrainMetrics {

    /**
     * 單例實例。
     */
    static final NoopMetrics INSTANCE = new NoopMetrics();

    /**
     * 私有建構子，防止外部實例化。
     */
    private NoopMetrics() {
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作不執行任何操作。
     * </p>
     */
    @Override
    public void recordParse(long durationNanos, boolean isNewCluster) {
        // No-op implementation
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作不執行任何操作。
     * </p>
     */
    @Override
    public void recordMask(long durationNanos) {
        // No-op implementation
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作不執行任何操作。
     * </p>
     */
    @Override
    public void recordEviction() {
        // No-op implementation
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作不執行任何操作。
     * </p>
     */
    @Override
    public void updateClusterCount(int count) {
        // No-op implementation
    }
}
