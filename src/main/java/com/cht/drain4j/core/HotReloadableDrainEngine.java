package com.cht.drain4j.core;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskConfigProvider;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.MaskerHolder;
import com.cht.drain4j.model.ParseResult;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 支援熱更新的 Drain 日誌解析引擎。
 * <p>
 * 此類別擴展了標準 {@link DrainEngine} 的功能，增加了動態更新遮罩設定的能力。
 * 透過 {@link AtomicReference} 實現無鎖的原子性交換，確保在更新過程中不會影響
 * 正在進行的解析操作。
 * </p>
 *
 * <h2>主要功能</h2>
 * <ul>
 *   <li>支援手動觸發重載 ({@link #reload()})</li>
 *   <li>支援自動定期檢查更新 (透過 {@link Builder#autoReloadInterval(Duration)})</li>
 *   <li>使用 {@link AtomicReference} 進行無鎖的原子性切換</li>
 *   <li>支援 {@link HotReloadListener} 監聽重載事件</li>
 * </ul>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * MaskConfigProvider provider = new FileMaskConfigProvider("mask-config.yaml");
 * 
 * // 建立支援自動重載的引擎
 * HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
 *     .drainConfig(DrainConfig.defaults())
 *     .maskConfigProvider(provider)
 *     .autoReloadInterval(Duration.ofMinutes(5))
 *     .listener(new HotReloadListener() {
 *         @Override
 *         public void onReloadSuccess(String oldVersion, String newVersion) {
 *             logger.info("Config reloaded: {} -> {}", oldVersion, newVersion);
 *         }
 *         @Override
 *         public void onReloadFailure(Exception e) {
 *             logger.error("Reload failed", e);
 *         }
 *     })
 *     .build();
 * 
 * // 使用引擎解析日誌
 * ParseResult result = engine.parse("User login from 192.168.1.100");
 * 
 * // 手動觸發重載
 * engine.reload();
 * 
 * // 關閉引擎
 * engine.close();
 * }</pre>
 *
 * <h2>執行緒安全性</h2>
 * <p>
 * 此類別是執行緒安全的。所有公開方法都可以安全地從多個執行緒同時呼叫。
 * 遮罩設定的更新透過 {@link AtomicReference} 實現原子性切換，不會阻塞解析操作。
 * </p>
 *
 * @see DrainParser
 * @see DrainEngine
 * @see MaskConfigProvider
 * @see HotReloadListener
 * @see MaskerHolder
 */
public class HotReloadableDrainEngine implements DrainParser, AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(HotReloadableDrainEngine.class.getName());

    /**
     * Drain 演算法設定。
     */
    private final DrainConfig drainConfig;

    /**
     * 遮罩設定提供者，用於載入和檢查設定更新。
     */
    private final MaskConfigProvider maskConfigProvider;

    /**
     * 原子參考，持有當前的 MaskerHolder 實例。
     * 使用 AtomicReference 實現無鎖的原子性交換。
     */
    private final AtomicReference<MaskerHolder> maskerHolderRef;

    /**
     * 內部 DrainEngine 實例。
     * 使用 AtomicReference 以支援在重載時更新 masker。
     */
    private final AtomicReference<DrainEngine> engineRef;

    /**
     * 排程執行器，用於自動定期檢查更新。
     */
    private final ScheduledExecutorService scheduler;

    /**
     * 熱更新監聽器列表。
     */
    private final List<HotReloadListener> listeners;

    /**
     * 指標收集器。
     */
    private final DrainMetrics metrics;

    /**
     * 記錄當前已載入的設定版本號（用於版本比較）。
     */
    private volatile long lastKnownVersion;

    /**
     * 用於同步重載操作的鎖物件。
     */
    private final Object reloadLock = new Object();

    /**
     * 私有建構子，透過 Builder 建立實例。
     *
     * @param builder Builder 實例
     */
    private HotReloadableDrainEngine(Builder builder) {
        // maskConfigProvider 是必填參數，已在 build() 中驗證
        this.maskConfigProvider = builder.maskConfigProvider;
        // drainConfig 若為 null，已在 build() 中設定預設值
        this.drainConfig = builder.drainConfig;
        this.metrics = builder.metrics != null ? builder.metrics : DrainMetrics.noop();
        this.listeners = new CopyOnWriteArrayList<>(builder.listeners);

        // 初始化 MaskerHolder
        MaskConfig initialConfig = maskConfigProvider.load();
        LogMasker initialMasker = new LogMasker(initialConfig);
        this.lastKnownVersion = maskConfigProvider.version();
        MaskerHolder initialHolder = new MaskerHolder(initialMasker, (int) lastKnownVersion);
        this.maskerHolderRef = new AtomicReference<>(initialHolder);

        // 初始化 DrainEngine
        DrainEngine initialEngine = new DrainEngine(drainConfig, initialMasker, metrics);
        this.engineRef = new AtomicReference<>(initialEngine);

        // 設定自動重載排程器
        if (builder.autoReloadInterval != null && !builder.autoReloadInterval.isZero()) {
            this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "drain4j-reload");
                t.setDaemon(true);
                return t;
            });
            long intervalMillis = builder.autoReloadInterval.toMillis();
            scheduler.scheduleWithFixedDelay(
                    this::checkAndReload,
                    intervalMillis,
                    intervalMillis,
                    TimeUnit.MILLISECONDS
            );
        } else {
            this.scheduler = null;
        }
    }

    /**
     * 建立 HotReloadableDrainEngine 的 Builder。
     *
     * @return 新的 Builder 實例
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * {@inheritDoc}
     * <p>
     * 使用當前的 MaskerHolder 進行解析。由於使用 AtomicReference，
     * 即使在重載過程中也能安全地進行解析。
     * </p>
     */
    @Override
    public ParseResult parse(String rawLine) {
        return engineRef.get().parse(rawLine);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getClusterCount() {
        return engineRef.get().getClusterCount();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void reset() {
        engineRef.get().reset();
    }

    /**
     * 手動觸發遮罩設定重載。
     * <p>
     * 此方法會強制從 {@link MaskConfigProvider} 重新載入設定，
     * 並原子性地切換到新的 Masker 實例。重載成功或失敗都會通知
     * 已註冊的 {@link HotReloadListener}。
     * </p>
     * <p>
     * 此方法是執行緒安全的，多個執行緒同時呼叫時會序列化執行。
     * </p>
     *
     * @return {@code true} 表示重載成功；{@code false} 表示重載失敗或設定沒有變更
     */
    public boolean reload() {
        synchronized (reloadLock) {
            try {
                MaskerHolder oldHolder = maskerHolderRef.get();
                String oldVersion = oldHolder.version();

                // 載入新設定
                MaskConfig newConfig = maskConfigProvider.load();
                long newVersionNumber = maskConfigProvider.version();

                // 建立新的 Masker 和 Holder
                LogMasker newMasker = new LogMasker(newConfig);
                MaskerHolder newHolder = new MaskerHolder(newMasker, (int) newVersionNumber);

                // 原子性交換 MaskerHolder
                maskerHolderRef.set(newHolder);

                // 建立新的 DrainEngine（保留叢集狀態）
                // 注意：這裡我們建立新的 engine，但保持相同的 drainConfig
                // 實際上只有 masker 改變
                DrainEngine oldEngine = engineRef.get();
                DrainEngine newEngine = new DrainEngine(drainConfig, newMasker, metrics);
                
                // 若需要保留叢集狀態，可從 oldEngine 複製
                // 這裡我們選擇保留叢集狀態
                try {
                    newEngine.restore(oldEngine.snapshot());
                } catch (Exception e) {
                    // 若還原失敗（例如 configHash 不匹配），使用新的空引擎
                    LOGGER.log(Level.FINE, "Could not restore cluster state during reload, starting fresh", e);
                }
                
                engineRef.set(newEngine);

                // 更新已知版本
                lastKnownVersion = newVersionNumber;

                // 通知監聽器
                String newVersion = newHolder.version();
                notifyReloadSuccess(oldVersion, newVersion);

                LOGGER.log(Level.INFO, "Mask config reloaded successfully: {0} -> {1}",
                        new Object[]{oldVersion, newVersion});

                return true;
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Failed to reload mask config", e);
                notifyReloadFailure(e);
                return false;
            }
        }
    }

    /**
     * 檢查設定是否有更新，若有則執行重載。
     * <p>
     * 此方法會先檢查 {@link MaskConfigProvider#checkForUpdate()} 或
     * 比較版本號，只有在設定確實有變更時才執行重載。
     * </p>
     * <p>
     * 此方法主要由自動重載排程器呼叫，也可以手動呼叫。
     * </p>
     */
    private void checkAndReload() {
        try {
            // 檢查是否有更新
            boolean hasUpdate = maskConfigProvider.checkForUpdate();
            
            // 若 checkForUpdate 不支援（永遠返回 false），則比較版本號
            if (!hasUpdate) {
                long currentVersion = maskConfigProvider.version();
                hasUpdate = currentVersion != lastKnownVersion;
            }

            if (hasUpdate) {
                LOGGER.log(Level.FINE, "Config update detected, triggering reload");
                reload();
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error during config update check", e);
            notifyReloadFailure(e);
        }
    }

    /**
     * 取得當前遮罩設定的版本字串。
     *
     * @return 當前設定的版本字串
     */
    public String getCurrentMaskVersion() {
        return maskerHolderRef.get().version();
    }

    /**
     * 取得當前的 MaskerHolder。
     *
     * @return 當前的 MaskerHolder 實例
     */
    public MaskerHolder getCurrentMaskerHolder() {
        return maskerHolderRef.get();
    }

    /**
     * 新增熱更新監聽器。
     *
     * @param listener 要新增的監聽器
     * @throws NullPointerException 若 listener 為 null
     */
    public void addListener(HotReloadListener listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        listeners.add(listener);
    }

    /**
     * 移除熱更新監聽器。
     *
     * @param listener 要移除的監聯器
     * @return {@code true} 若監聽器存在且已移除
     */
    public boolean removeListener(HotReloadListener listener) {
        return listeners.remove(listener);
    }

    /**
     * 取得 Drain 設定。
     *
     * @return Drain 演算法設定
     */
    public DrainConfig getDrainConfig() {
        return drainConfig;
    }

    /**
     * 取得遮罩設定提供者。
     *
     * @return 遮罩設定提供者
     */
    public MaskConfigProvider getMaskConfigProvider() {
        return maskConfigProvider;
    }

    /**
     * 通知所有監聽器重載成功。
     *
     * @param oldVersion 舊版本
     * @param newVersion 新版本
     */
    private void notifyReloadSuccess(String oldVersion, String newVersion) {
        for (HotReloadListener listener : listeners) {
            try {
                listener.onReloadSuccess(oldVersion, newVersion);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Listener threw exception on reload success", e);
            }
        }
    }

    /**
     * 通知所有監聽器重載失敗。
     *
     * @param e 導致失敗的例外
     */
    private void notifyReloadFailure(Exception e) {
        for (HotReloadListener listener : listeners) {
            try {
                listener.onReloadFailure(e);
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "Listener threw exception on reload failure", ex);
            }
        }
    }

    /**
     * 關閉引擎並釋放資源。
     * <p>
     * 此方法會：
     * <ul>
     *   <li>停止自動重載排程器（若有啟用）</li>
     *   <li>等待排程器中的任務完成</li>
     * </ul>
     * 呼叫此方法後，引擎仍可繼續使用（進行解析），但自動重載將停止。
     * </p>
     */
    @Override
    public void close() {
        if (scheduler != null) {
            scheduler.shutdown();
            try {
                if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    scheduler.shutdownNow();
                    if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                        LOGGER.log(Level.WARNING, "Scheduler did not terminate");
                    }
                }
            } catch (InterruptedException e) {
                scheduler.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * HotReloadableDrainEngine 的 Builder 類別。
     * <p>
     * 提供流暢的 API 來建立 {@link HotReloadableDrainEngine} 實例。
     * </p>
     *
     * <h2>必要參數</h2>
     * <ul>
     *   <li>{@link #maskConfigProvider(MaskConfigProvider)} - 遮罩設定提供者（必填）</li>
     * </ul>
     *
     * <h2>選用參數</h2>
     * <ul>
     *   <li>{@link #drainConfig(DrainConfig)} - Drain 演算法設定</li>
     *   <li>{@link #autoReloadInterval(Duration)} - 自動重載間隔</li>
     *   <li>{@link #reloadIntervalSeconds(long)} - 自動重載間隔（秒）</li>
     *   <li>{@link #metrics(DrainMetrics)} - 指標收集器</li>
     *   <li>{@link #listener(HotReloadListener)} - 熱更新監聽器</li>
     * </ul>
     *
     * <h2>使用範例</h2>
     * <pre>{@code
     * HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
     *     .drainConfig(DrainConfig.defaults())
     *     .maskConfigProvider(provider)
     *     .reloadIntervalSeconds(300)  // 每 5 分鐘檢查一次
     *     .metrics(myMetrics)
     *     .listener(myListener)
     *     .build();
     * }</pre>
     */
    public static class Builder {
        private DrainConfig drainConfig;
        private MaskConfigProvider maskConfigProvider;
        private Duration autoReloadInterval;
        private DrainMetrics metrics;
        private final List<HotReloadListener> listeners = new CopyOnWriteArrayList<>();

        /**
         * 設定 Drain 演算法設定。
         *
         * @param drainConfig Drain 設定
         * @return this builder
         */
        public Builder drainConfig(DrainConfig drainConfig) {
            this.drainConfig = drainConfig;
            return this;
        }

        /**
         * 設定遮罩設定提供者。
         *
         * @param maskConfigProvider 遮罩設定提供者
         * @return this builder
         */
        public Builder maskConfigProvider(MaskConfigProvider maskConfigProvider) {
            this.maskConfigProvider = maskConfigProvider;
            return this;
        }

        /**
         * 設定自動重載間隔。
         * <p>
         * 若設定此值，引擎會定期檢查設定是否有更新。
         * 若為 null 或 {@link Duration#ZERO}，則不啟用自動重載。
         * </p>
         *
         * @param interval 自動重載間隔
         * @return this builder
         */
        public Builder autoReloadInterval(Duration interval) {
            this.autoReloadInterval = interval;
            return this;
        }

        /**
         * 設定自動重載間隔（以秒為單位）。
         * <p>
         * 這是 {@link #autoReloadInterval(Duration)} 的便利方法。
         * 若設定此值，引擎會定期檢查設定是否有更新。
         * 若為 0 或負數，則不啟用自動重載。
         * </p>
         *
         * @param seconds 自動重載間隔秒數
         * @return this builder
         */
        public Builder reloadIntervalSeconds(long seconds) {
            if (seconds <= 0) {
                this.autoReloadInterval = null;
            } else {
                this.autoReloadInterval = Duration.ofSeconds(seconds);
            }
            return this;
        }

        /**
         * 設定指標收集器。
         *
         * @param metrics 指標收集器
         * @return this builder
         */
        public Builder metrics(DrainMetrics metrics) {
            this.metrics = metrics;
            return this;
        }

        /**
         * 新增熱更新監聽器。
         *
         * @param listener 熱更新監聽器
         * @return this builder
         */
        public Builder listener(HotReloadListener listener) {
            if (listener != null) {
                this.listeners.add(listener);
            }
            return this;
        }

        /**
         * 建立 HotReloadableDrainEngine 實例。
         * <p>
         * 在建立之前會驗證必要的參數：
         * <ul>
         *   <li>{@code maskConfigProvider} 必須設定且不能為 null</li>
         *   <li>{@code drainConfig} 若未設定，會使用 {@link DrainConfig#defaults()}</li>
         * </ul>
         * </p>
         *
         * @return 新的 HotReloadableDrainEngine 實例
         * @throws NullPointerException     若 maskConfigProvider 為 null
         * @throws IllegalArgumentException 若設定無效
         */
        public HotReloadableDrainEngine build() {
            // 驗證必填參數
            Objects.requireNonNull(maskConfigProvider, "maskConfigProvider must not be null");
            
            // 若未設定 drainConfig，使用預設值
            if (drainConfig == null) {
                drainConfig = DrainConfig.defaults();
            }
            
            return new HotReloadableDrainEngine(this);
        }
    }
}
