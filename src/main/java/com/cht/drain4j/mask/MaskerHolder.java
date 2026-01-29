package com.cht.drain4j.mask;

/**
 * 不可變的 Masker 容器，用於原子性交換遮罩器實例。
 * <p>
 * 此 record 提供了一個不可變的容器來封裝 {@link Masker} 實例及其相關的版本資訊。
 * 不可變性確保了在多執行緒環境中可以安全地進行原子性交換，而無需額外的同步機制。
 * </p>
 *
 * <h2>欄位說明</h2>
 * <ul>
 *   <li>{@code masker} - 被封裝的遮罩器實例</li>
 *   <li>{@code version} - 版本字串，用於識別遮罩器配置版本</li>
 *   <li>{@code versionNumber} - 數值版本號，用於版本比較</li>
 *   <li>{@code loadedAtEpochMillis} - 載入時間戳記（毫秒），記錄此容器建立的時間</li>
 * </ul>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * Masker masker = new LogMasker();
 * 
 * // 使用完整建構子
 * MaskerHolder holder1 = new MaskerHolder(masker, "1.0.0", 1, System.currentTimeMillis());
 * 
 * // 使用便捷建構子（自動設定載入時間）
 * MaskerHolder holder2 = new MaskerHolder(masker, 1);
 * }</pre>
 *
 * @param masker 遮罩器實例，不可為 {@code null}
 * @param version 版本字串，用於識別配置版本
 * @param versionNumber 數值版本號，用於版本比較
 * @param loadedAtEpochMillis 載入時間戳記（毫秒）
 * @see Masker
 */
public record MaskerHolder(
        Masker masker,
        String version,
        int versionNumber,
        long loadedAtEpochMillis
) {

    /**
     * 便捷建構子，自動從 Masker 取得版本字串並設定載入時間為當前時間。
     * <p>
     * 此建構子會自動執行以下操作：
     * <ul>
     *   <li>從 masker 的 {@link Masker#getVersion()} 取得版本字串</li>
     *   <li>將 {@code loadedAtEpochMillis} 設定為 {@link System#currentTimeMillis()}</li>
     * </ul>
     * </p>
     *
     * @param masker 遮罩器實例，不可為 {@code null}
     * @param versionNumber 數值版本號，用於版本比較
     * @throws NullPointerException 若 masker 為 {@code null}
     */
    public MaskerHolder(Masker masker, int versionNumber) {
        this(
                masker,
                masker.getVersion(),
                versionNumber,
                System.currentTimeMillis()
        );
    }

    /**
     * 緊湊建構子，用於驗證參數。
     *
     * @throws NullPointerException 若 masker 為 {@code null}
     */
    public MaskerHolder {
        if (masker == null) {
            throw new NullPointerException("masker must not be null");
        }
        if (version == null) {
            throw new NullPointerException("version must not be null");
        }
    }
}
