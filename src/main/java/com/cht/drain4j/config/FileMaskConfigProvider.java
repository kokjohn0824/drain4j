package com.cht.drain4j.config;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

/**
 * 檔案型遮罩設定提供者
 * <p>
 * 此實作從 JSON 檔案載入遮罩設定，支援檔案變更偵測以實現熱更新。
 * 版本號基於檔案的最後修改時間，當檔案被修改時，
 * {@link #checkForUpdate()} 會回傳 {@code true}。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 使用檔案路徑字串
 * MaskConfigProvider provider = new FileMaskConfigProvider("config/mask-config.json");
 * 
 * // 或使用 File 物件
 * MaskConfigProvider provider = new FileMaskConfigProvider(new File("config/mask-config.json"));
 * 
 * // 載入設定
 * MaskConfig config = provider.load();
 * 
 * // 定期檢查更新
 * if (provider.checkForUpdate()) {
 *     config = provider.load();
 * }
 * }</pre>
 *
 * <h2>JSON 檔案格式</h2>
 * <pre>{@code
 * {
 *   "version": "1.0",
 *   "prefix": "<",
 *   "suffix": ">",
 *   "rules": [
 *     {
 *       "name": "email",
 *       "pattern": "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"
 *     }
 *   ]
 * }
 * }</pre>
 *
 * <h2>特性</h2>
 * <ul>
 *   <li>支援熱更新：透過檔案修改時間偵測變更</li>
 *   <li>使用 Jackson ObjectMapper 解析 JSON</li>
 *   <li>執行緒安全：版本號的讀取為原子操作</li>
 * </ul>
 *
 * @see MaskConfigProvider
 * @see MaskConfig
 */
public class FileMaskConfigProvider implements MaskConfigProvider {

    private final File configFile;
    private final ObjectMapper objectMapper;
    private volatile long lastLoadedVersion;

    /**
     * 建立檔案型遮罩設定提供者
     *
     * @param configFile 設定檔案，不可為 null
     * @throws NullPointerException 當 configFile 為 null 時拋出
     */
    public FileMaskConfigProvider(File configFile) {
        this.configFile = Objects.requireNonNull(configFile, "configFile must not be null");
        this.objectMapper = new ObjectMapper();
        this.lastLoadedVersion = 0;
    }

    /**
     * 建立檔案型遮罩設定提供者
     *
     * @param path 設定檔案路徑，不可為 null 或空白
     * @throws NullPointerException     當 path 為 null 時拋出
     * @throws IllegalArgumentException 當 path 為空白時拋出
     */
    public FileMaskConfigProvider(String path) {
        Objects.requireNonNull(path, "path must not be null");
        if (path.isBlank()) {
            throw new IllegalArgumentException("path must not be blank");
        }
        this.configFile = new File(path);
        this.objectMapper = new ObjectMapper();
        this.lastLoadedVersion = 0;
    }

    /**
     * {@inheritDoc}
     * <p>
     * 從 JSON 檔案載入遮罩設定。每次呼叫此方法都會重新讀取檔案，
     * 並更新內部記錄的版本號。
     * </p>
     *
     * @throws ConfigLoadException 當檔案不存在、無法讀取或 JSON 解析失敗時拋出
     */
    @Override
    public MaskConfig load() {
        if (!configFile.exists()) {
            throw new ConfigLoadException("Config file does not exist: " + configFile.getAbsolutePath());
        }
        if (!configFile.canRead()) {
            throw new ConfigLoadException("Config file is not readable: " + configFile.getAbsolutePath());
        }

        try {
            MaskConfig config = objectMapper.readValue(configFile, MaskConfig.class);
            this.lastLoadedVersion = configFile.lastModified();
            return config;
        } catch (IOException e) {
            throw new ConfigLoadException("Failed to load config from file: " + configFile.getAbsolutePath(), e);
        }
    }

    /**
     * {@inheritDoc}
     * <p>
     * 回傳設定檔案的最後修改時間（毫秒時間戳記）。
     * 如果檔案不存在，回傳 0。
     * </p>
     */
    @Override
    public long version() {
        return configFile.exists() ? configFile.lastModified() : 0;
    }

    /**
     * {@inheritDoc}
     * <p>
     * 比較檔案目前的最後修改時間與上次載入時的版本號。
     * 如果檔案已被修改（時間戳記改變），回傳 {@code true}。
     * </p>
     *
     * @return {@code true} 如果檔案已被修改；{@code false} 如果沒有變更或檔案不存在
     */
    @Override
    public boolean checkForUpdate() {
        if (!configFile.exists()) {
            return false;
        }
        return configFile.lastModified() != lastLoadedVersion;
    }

    /**
     * 取得設定檔案
     *
     * @return 設定檔案
     */
    public File getConfigFile() {
        return configFile;
    }
}
