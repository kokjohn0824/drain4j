package com.cht.drain4j.core;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * 記憶體內的指標收集實作。
 * <p>
 * 此類別使用 {@link LongAdder} 和 {@link AtomicLong} 實作執行緒安全的指標收集，
 * 適合高併發環境下的效能監控。{@code LongAdder} 在多執行緒競爭時比 {@code AtomicLong}
 * 有更好的效能，因為它將值分散到多個 cell 中以減少競爭。
 * </p>
 * <p>
 * 此實作追蹤以下指標：
 * <ul>
 *   <li>總解析次數</li>
 *   <li>新叢集建立次數</li>
 *   <li>匹配現有叢集次數</li>
 *   <li>叢集驅逐次數</li>
 *   <li>總解析時間（奈秒）</li>
 *   <li>總遮罩時間（奈秒）</li>
 *   <li>目前叢集數量</li>
 * </ul>
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * InMemoryMetrics metrics = new InMemoryMetrics();
 * 
 * // 記錄解析操作
 * long startTime = System.nanoTime();
 * ParseResult result = parser.parse(logLine);
 * metrics.recordParse(System.nanoTime() - startTime, result.isNewCluster());
 * 
 * // 取得指標快照
 * MetricsSnapshot snapshot = metrics.snapshot();
 * System.out.println("Total parses: " + snapshot.totalParses());
 * System.out.println("Average parse time: " + snapshot.avgParseTimeNanos() + " ns");
 * }</pre>
 *
 * @see DrainMetrics
 * @see MetricsSnapshot
 */
public class InMemoryMetrics implements DrainMetrics {

    /**
     * 總解析次數計數器。
     */
    private final LongAdder totalParses = new LongAdder();

    /**
     * 新叢集建立次數計數器。
     */
    private final LongAdder newClusters = new LongAdder();

    /**
     * 匹配現有叢集次數計數器。
     */
    private final LongAdder matchedClusters = new LongAdder();

    /**
     * 叢集驅逐次數計數器。
     */
    private final LongAdder evictions = new LongAdder();

    /**
     * 總解析時間累加器（奈秒）。
     */
    private final LongAdder totalParseTimeNanos = new LongAdder();

    /**
     * 總遮罩時間累加器（奈秒）。
     */
    private final LongAdder totalMaskTimeNanos = new LongAdder();

    /**
     * 目前叢集數量。使用 {@code AtomicLong} 因為需要精確的即時值。
     */
    private final AtomicLong currentClusterCount = new AtomicLong(0);

    /**
     * 建立新的 InMemoryMetrics 實例。
     * <p>
     * 所有計數器初始化為零。
     * </p>
     */
    public InMemoryMetrics() {
        // 使用欄位預設值初始化
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作會增加總解析次數，並根據 {@code isNewCluster} 參數
     * 分別累加新叢集或匹配叢集的計數。同時累加解析耗時。
     * </p>
     */
    @Override
    public void recordParse(long durationNanos, boolean isNewCluster) {
        totalParses.increment();
        if (isNewCluster) {
            newClusters.increment();
        } else {
            matchedClusters.increment();
        }
        totalParseTimeNanos.add(durationNanos);
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作會累加遮罩操作的耗時。
     * </p>
     */
    @Override
    public void recordMask(long durationNanos) {
        totalMaskTimeNanos.add(durationNanos);
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作會增加驅逐次數計數器。
     * </p>
     */
    @Override
    public void recordEviction() {
        evictions.increment();
    }

    /**
     * {@inheritDoc}
     * <p>
     * 此實作會設定目前叢集數量為指定值。
     * </p>
     */
    @Override
    public void updateClusterCount(int count) {
        currentClusterCount.set(count);
    }

    /**
     * 取得總解析次數。
     *
     * @return 總解析次數，永遠為非負數
     */
    public long getTotalParses() {
        return totalParses.sum();
    }

    /**
     * 取得新叢集建立次數。
     *
     * @return 新叢集建立次數，永遠為非負數
     */
    public long getNewClusters() {
        return newClusters.sum();
    }

    /**
     * 取得匹配現有叢集的次數。
     *
     * @return 匹配現有叢集次數，永遠為非負數
     */
    public long getMatchedClusters() {
        return matchedClusters.sum();
    }

    /**
     * 取得叢集驅逐次數。
     *
     * @return 叢集驅逐次數，永遠為非負數
     */
    public long getEvictions() {
        return evictions.sum();
    }

    /**
     * 取得總解析時間（奈秒）。
     *
     * @return 總解析時間（奈秒），永遠為非負數
     */
    public long getTotalParseTimeNanos() {
        return totalParseTimeNanos.sum();
    }

    /**
     * 取得總遮罩時間（奈秒）。
     *
     * @return 總遮罩時間（奈秒），永遠為非負數
     */
    public long getTotalMaskTimeNanos() {
        return totalMaskTimeNanos.sum();
    }

    /**
     * 取得平均解析時間（奈秒）。
     * <p>
     * 計算公式：總解析時間 / 總解析次數。
     * 若尚未有任何解析操作，則回傳 0。
     * </p>
     *
     * @return 平均解析時間（奈秒），若無解析操作則回傳 0
     */
    public long getAverageParseTimeNanos() {
        long total = totalParses.sum();
        return total > 0 ? totalParseTimeNanos.sum() / total : 0;
    }

    /**
     * 取得目前叢集數量。
     *
     * @return 目前叢集數量
     */
    public long getCurrentClusterCount() {
        return currentClusterCount.get();
    }

    /**
     * 建立目前指標的快照。
     * <p>
     * 快照是一個不可變的 record，包含所有指標在呼叫時的值。
     * 注意：由於指標是在多執行緒環境下收集的，快照中的各個值
     * 可能不是完全一致的（例如，totalParses 可能不等於
     * newClusters + matchedClusters，如果在讀取過程中有新的操作發生）。
     * </p>
     *
     * @return 目前指標的快照，永不為 {@code null}
     */
    public MetricsSnapshot snapshot() {
        return new MetricsSnapshot(
            totalParses.sum(),
            newClusters.sum(),
            matchedClusters.sum(),
            evictions.sum(),
            getAverageParseTimeNanos(),
            currentClusterCount.get()
        );
    }

    /**
     * 指標快照記錄。
     * <p>
     * 此 record 提供某一時刻所有指標的不可變視圖。
     * </p>
     *
     * @param totalParses        總解析次數
     * @param newClusters        新叢集建立次數
     * @param matchedClusters    匹配現有叢集次數
     * @param evictions          叢集驅逐次數
     * @param avgParseTimeNanos  平均解析時間（奈秒）
     * @param currentClusterCount 目前叢集數量
     */
    public record MetricsSnapshot(
        long totalParses,
        long newClusters,
        long matchedClusters,
        long evictions,
        long avgParseTimeNanos,
        long currentClusterCount
    ) {}
}
