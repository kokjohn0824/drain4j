package com.cht.drain4j.config;

/**
 * 遮罩設定提供者介面
 * <p>
 * 此介面定義了遮罩設定的載入與管理機制，支援多種設定來源，
 * 包括但不限於：
 * <ul>
 *   <li>本地檔案 (YAML、JSON、Properties)</li>
 *   <li>資料庫</li>
 *   <li>遠端設定服務 (如 Spring Cloud Config、Consul)</li>
 *   <li>環境變數</li>
 * </ul>
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * MaskConfigProvider provider = new FileMaskConfigProvider("mask-config.yaml");
 * MaskConfig config = provider.load();
 * long currentVersion = provider.version();
 * 
 * // 定期檢查更新
 * if (provider.checkForUpdate()) {
 *     config = provider.load();
 * }
 * }</pre>
 *
 * <h2>實作注意事項</h2>
 * <ul>
 *   <li>實作類別應確保 {@link #load()} 方法的執行緒安全性</li>
 *   <li>{@link #version()} 應回傳單調遞增的版本號，以便正確偵測變更</li>
 *   <li>建議實作類別快取設定以減少重複載入的開銷</li>
 * </ul>
 *
 * @see MaskConfig
 * @see MaskRule
 */
public interface MaskConfigProvider {

    /**
     * 載入遮罩設定
     * <p>
     * 從設定來源載入完整的遮罩設定。每次呼叫此方法都應回傳
     * 當前最新的設定內容。實作類別可以選擇快取設定以提升效能。
     * </p>
     *
     * @return 遮罩設定，永不為 null
     * @throws ConfigLoadException 當設定載入失敗時拋出
     */
    MaskConfig load();

    /**
     * 取得目前設定的版本號
     * <p>
     * 版本號用於識別設定的變更狀態。版本號應為單調遞增的數值，
     * 當設定發生變更時，版本號必須增加。版本號可以是：
     * <ul>
     *   <li>檔案最後修改時間的時間戳記 (毫秒)</li>
     *   <li>資料庫中的版本欄位</li>
     *   <li>設定服務提供的版本資訊</li>
     *   <li>設定內容的雜湊值</li>
     * </ul>
     * </p>
     *
     * @return 設定版本號，應為非負數；若無法取得版本資訊，回傳 0
     */
    long version();

    /**
     * 檢查設定是否有更新
     * <p>
     * 此方法用於偵測設定來源是否有新版本可用。實作類別應比較
     * 目前已載入的設定版本與來源端的最新版本。
     * </p>
     * <p>
     * 預設實作永遠回傳 {@code false}，表示不支援動態更新檢查。
     * 需要支援熱載入 (hot-reload) 的實作類別應覆寫此方法。
     * </p>
     *
     * @return {@code true} 表示有新版本可用，應重新呼叫 {@link #load()}；
     *         {@code false} 表示設定沒有變更或不支援更新檢查
     */
    default boolean checkForUpdate() {
        return false;
    }

    /**
     * 設定載入例外
     * <p>
     * 當遮罩設定無法正常載入時拋出此例外。可能的原因包括：
     * <ul>
     *   <li>設定檔案不存在或無法讀取</li>
     *   <li>設定格式錯誤</li>
     *   <li>網路連線失敗 (遠端設定)</li>
     *   <li>資料庫查詢失敗</li>
     * </ul>
     * </p>
     */
    class ConfigLoadException extends RuntimeException {

        /**
         * 建立設定載入例外
         *
         * @param message 錯誤訊息
         */
        public ConfigLoadException(String message) {
            super(message);
        }

        /**
         * 建立設定載入例外，包含根本原因
         *
         * @param message 錯誤訊息
         * @param cause   根本原因
         */
        public ConfigLoadException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
