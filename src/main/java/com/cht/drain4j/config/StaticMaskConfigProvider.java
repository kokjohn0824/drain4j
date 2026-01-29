package com.cht.drain4j.config;

import java.util.Objects;

/**
 * 靜態遮罩設定提供者
 * <p>
 * 此實作提供固定的遮罩設定，不支援熱更新。適用於設定在應用程式
 * 啟動時已確定，且運行期間不需要動態變更的場景。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * MaskConfig config = MaskConfig.builder()
 *     .version("1.0")
 *     .rules(List.of(
 *         new MaskRule("email", "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b")
 *     ))
 *     .build();
 * 
 * MaskConfigProvider provider = new StaticMaskConfigProvider(config);
 * }</pre>
 *
 * <h2>特性</h2>
 * <ul>
 *   <li>執行緒安全：設定物件在建構時即確定，不會變更</li>
 *   <li>不支援熱更新：{@link #checkForUpdate()} 永遠回傳 {@code false}</li>
 *   <li>版本號固定：版本號為建構時的時間戳記，之後不會改變</li>
 * </ul>
 *
 * @see MaskConfigProvider
 * @see MaskConfig
 */
public class StaticMaskConfigProvider implements MaskConfigProvider {

    private final MaskConfig config;
    private final long version;

    /**
     * 建立靜態遮罩設定提供者
     *
     * @param config 遮罩設定，不可為 null
     * @throws NullPointerException 當 config 為 null 時拋出
     */
    public StaticMaskConfigProvider(MaskConfig config) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.version = System.currentTimeMillis();
    }

    /**
     * {@inheritDoc}
     * <p>
     * 回傳建構時傳入的遮罩設定。由於設定為不可變，
     * 此方法永遠回傳相同的設定實例。
     * </p>
     */
    @Override
    public MaskConfig load() {
        return config;
    }

    /**
     * {@inheritDoc}
     * <p>
     * 回傳此提供者建構時的時間戳記 (毫秒)。
     * 由於靜態設定不會變更，版本號在整個生命週期中保持不變。
     * </p>
     */
    @Override
    public long version() {
        return version;
    }

    /**
     * {@inheritDoc}
     * <p>
     * 靜態設定提供者不支援熱更新，永遠回傳 {@code false}。
     * </p>
     *
     * @return 永遠回傳 {@code false}
     */
    @Override
    public boolean checkForUpdate() {
        return false;
    }
}
