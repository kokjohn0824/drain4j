package com.cht.drain4j.mask;

import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.extract.MaskCapture;
import com.cht.drain4j.extract.MaskResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 基於正規表達式的日誌遮罩器實作。
 * <p>
 * 此類別實作 {@link Masker} 介面，根據 {@link MaskConfig} 中定義的規則
 * 對日誌訊息中的敏感資料進行遮罩處理。遮罩規則會依序套用，
 * 每個規則包含一個正規表達式模式和對應的遮罩標記。
 * </p>
 * <p>
 * 此類別是執行緒安全的，因為所有內部狀態在建構時即已初始化且不可變。
 * 正規表達式在建構時即預編譯，以提升執行效能。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * MaskConfig config = MaskConfig.builder()
 *     .version("1.0")
 *     .rules(List.of(
 *         new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
 *         new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
 *     ))
 *     .build();
 *
 * LogMasker masker = new LogMasker(config);
 * String masked = masker.mask("User john@example.com logged in from 192.168.1.100");
 * // 結果: "User <EMAIL> logged in from <IP>"
 * }</pre>
 *
 * @see Masker
 * @see MaskConfig
 * @see MaskRule
 */
public class LogMasker implements Masker {

    private final MaskConfig config;
    private final List<CompiledRule> compiledRules;

    /**
     * 建立 LogMasker 實例。
     * <p>
     * 建構時會預編譯所有正規表達式以提升效能。
     * </p>
     *
     * @param config 遮罩設定，包含規則列表和前後綴設定
     * @throws IllegalArgumentException 當 config 為 null 時拋出
     * @throws java.util.regex.PatternSyntaxException 當規則中的正規表達式無效時拋出
     */
    public LogMasker(MaskConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        this.config = config;
        this.compiledRules = compileRules(config);
    }

    /**
     * 預編譯所有遮罩規則的正規表達式。
     *
     * @param config 遮罩設定
     * @return 已編譯的規則列表（不可變）
     */
    private List<CompiledRule> compileRules(MaskConfig config) {
        List<MaskRule> rules = config.rules();
        if (rules.isEmpty()) {
            return Collections.emptyList();
        }

        List<CompiledRule> compiled = new ArrayList<>(rules.size());
        String prefix = config.prefix();
        String suffix = config.suffix();

        for (MaskRule rule : rules) {
            Pattern pattern = Pattern.compile(rule.regexPattern());
            String maskType = prefix + rule.maskWith() + suffix;
            compiled.add(new CompiledRule(pattern, maskType, maskType));
        }

        return Collections.unmodifiableList(compiled);
    }

    /**
     * {@inheritDoc}
     * <p>
     * 依序套用所有遮罩規則，將匹配的內容替換為對應的遮罩標記。
     * 規則的套用順序與 {@link MaskConfig#rules()} 中的順序一致。
     * </p>
     *
     * @param raw 原始的日誌訊息，可以為 {@code null}
     * @return 遮罩處理後的日誌訊息；若輸入為 {@code null}，則回傳 {@code null}
     */
    @Override
    public String mask(String raw) {
        if (raw == null) {
            return null;
        }

        if (raw.isEmpty() || compiledRules.isEmpty()) {
            return raw;
        }

        String result = raw;
        for (CompiledRule rule : compiledRules) {
            result = rule.pattern().matcher(result).replaceAll(rule.replacement());
        }

        return result;
    }

    /**
     * {@inheritDoc}
     * <p>
     * 依序套用所有遮罩規則，將匹配的內容替換為對應的遮罩標記，
     * 並同時捕獲所有被遮罩的原始值。
     * </p>
     *
     * @param raw 原始的日誌訊息，可以為 {@code null}
     * @return 遮罩處理結果，包含遮罩後的字串和所有捕獲的原始值；
     *         若輸入為 {@code null}，則回傳包含 null maskedLine 的結果
     */
    @Override
    public MaskResult maskWithCapture(String raw) {
        if (raw == null) {
            return new MaskResult("", List.of());
        }

        if (raw.isEmpty() || compiledRules.isEmpty()) {
            return MaskResult.empty(raw);
        }

        List<MaskCapture> allCaptures = new ArrayList<>();
        String result = raw;

        for (CompiledRule rule : compiledRules) {
            Matcher matcher = rule.pattern().matcher(result);
            List<MaskCapture> captures = new ArrayList<>();

            while (matcher.find()) {
                captures.add(new MaskCapture(
                        rule.maskType(),
                        matcher.group(),
                        matcher.start(),
                        matcher.end()
                ));
            }

            if (!captures.isEmpty()) {
                result = matcher.reset().replaceAll(rule.replacement());
                allCaptures.addAll(captures);
            }
        }

        return new MaskResult(result, allCaptures);
    }

    /**
     * {@inheritDoc}
     *
     * @return 設定的版本字串
     */
    @Override
    public String getVersion() {
        return config.version();
    }

    /**
     * 取得此遮罩器使用的設定。
     *
     * @return 遮罩設定
     */
    public MaskConfig getConfig() {
        return config;
    }

    /**
     * 已編譯的遮罩規則。
     * <p>
     * 此內部 record 包含預編譯的正規表達式 Pattern 和替換字串，
     * 以提升遮罩處理的執行效能。
     * </p>
     *
     * @param pattern     預編譯的正規表達式，用於匹配需要遮罩的內容
     * @param replacement 替換字串（包含前後綴），例如 "&lt;IP&gt;"
     * @param maskType    遮罩類型標記，與 replacement 相同
     */
    private record CompiledRule(Pattern pattern, String replacement, String maskType) {
    }
}
