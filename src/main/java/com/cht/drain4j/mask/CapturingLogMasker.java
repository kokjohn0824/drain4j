package com.cht.drain4j.mask;

import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.extract.MaskCapture;
import com.cht.drain4j.extract.MaskResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 支援參數捕獲的日誌遮罩器實作。
 * <p>
 * 此類別實作 {@link Masker} 介面，在遮罩過程中記錄所有被遮罩的原始值及其位置。
 * 與 {@link LogMasker} 不同的是，此類別在 {@link #maskWithCapture(String)} 方法中
 * 會正確計算原始字串中的位置，即使經過多個規則的順序執行而產生偏移也能正確處理。
 * </p>
 * <p>
 * 此類別是執行緒安全的，因為所有內部狀態在建構時即已初始化且不可變。
 * 正規表達式在建構時即預編譯，以提升執行效能。
 * </p>
 * <p>
 * 此類別使用 {@link ThreadLocal} 來重用 {@link StringBuilder}，以減少記憶體分配
 * 並提升高併發場景下的效能。每個執行緒擁有獨立的 StringBuilder 實例，
 * 避免了同步開銷，同時減少了垃圾回收壓力。
 * </p>
 *
 * <h2>位置偏移計算</h2>
 * <p>
 * 當多個遮罩規則依序執行時，前一個規則的替換會改變字串長度，導致後續匹配位置
 * 不再對應原始字串中的位置。此類別透過追蹤累積偏移量來解決這個問題，
 * 確保所有 {@link MaskCapture} 中的位置資訊都對應原始字串。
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
 * CapturingLogMasker masker = new CapturingLogMasker(config);
 * MaskResult result = masker.maskWithCapture("User john@example.com logged in from 192.168.1.100");
 * // result.maskedLine(): "User <EMAIL> logged in from <IP>"
 * // result.captures(): 包含兩個 MaskCapture，位置對應原始字串
 * }</pre>
 *
 * @see Masker
 * @see LogMasker
 * @see MaskConfig
 * @see MaskCapture
 */
public class CapturingLogMasker implements Masker {

    /**
     * StringBuilder 的預設初始容量。
     * <p>
     * 設定為 256 字元，這是一個適合大多數日誌行長度的合理值。
     * 足夠容納一般日誌訊息，同時避免過度分配記憶體。
     * </p>
     */
    private static final int STRING_BUILDER_INITIAL_CAPACITY = 256;

    /**
     * ThreadLocal StringBuilder 用於重用字串建構器。
     * <p>
     * 使用 ThreadLocal 確保每個執行緒擁有獨立的 StringBuilder 實例，
     * 避免同步開銷並減少記憶體分配。每次使用前會呼叫 {@link #getAndResetStringBuilder()}
     * 來重置長度並返回可重用的實例。
     * </p>
     */
    private static final ThreadLocal<StringBuilder> STRING_BUILDER_HOLDER = ThreadLocal.withInitial(
            () -> new StringBuilder(STRING_BUILDER_INITIAL_CAPACITY)
    );

    private final MaskConfig config;
    private final List<CompiledRule> compiledRules;

    /**
     * 建立 CapturingLogMasker 實例。
     * <p>
     * 建構時會預編譯所有正規表達式以提升效能。
     * </p>
     *
     * @param config 遮罩設定，包含規則列表和前後綴設定
     * @throws IllegalArgumentException 當 config 為 null 時拋出
     * @throws java.util.regex.PatternSyntaxException 當規則中的正規表達式無效時拋出
     */
    public CapturingLogMasker(MaskConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        this.config = config;
        this.compiledRules = compileRules(config);
    }

    /**
     * 取得並重置 ThreadLocal 的 StringBuilder。
     * <p>
     * 此方法從 ThreadLocal 取得 StringBuilder 實例，並將其長度重置為 0。
     * 這樣可以重用已分配的字元陣列，減少記憶體分配和垃圾回收壓力。
     * </p>
     *
     * @return 已重置的 StringBuilder 實例
     */
    private static StringBuilder getAndResetStringBuilder() {
        StringBuilder sb = STRING_BUILDER_HOLDER.get();
        sb.setLength(0);
        return sb;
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
     *
     * <p>
     * 依序套用所有遮罩規則，將匹配的內容替換為對應的遮罩標記，
     * 並同時捕獲所有被遮罩的原始值。捕獲結果中的位置資訊對應原始字串，
     * 而非中間處理過程中的字串。
     * </p>
     *
     * <p>此方法會：</p>
     * <ul>
     *   <li>正確處理多個遮罩規則的順序執行</li>
     *   <li>正確計算原始字串中的位置（處理替換造成的偏移）</li>
     *   <li>按原始位置排序捕獲結果</li>
     *   <li>支援同一類型多次出現的情況</li>
     * </ul>
     *
     * @param raw 原始的日誌訊息，可以為 {@code null}
     * @return 遮罩處理結果，包含遮罩後的字串和所有捕獲的原始值；
     *         若輸入為 {@code null}，則回傳包含空字串的結果
     */
    @Override
    public MaskResult maskWithCapture(String raw) {
        if (raw == null) {
            return new MaskResult("", List.of());
        }

        if (raw.isEmpty() || compiledRules.isEmpty()) {
            return MaskResult.empty(raw);
        }

        List<CaptureWithOffset> capturesWithOffset = new ArrayList<>();
        String currentString = raw;
        
        // 維護一個位置映射表：currentPos -> originalPos 的偏移量
        // 當在 currentString 的位置 p 時，原始位置為 p + cumulativeOffset
        // 其中 cumulativeOffset 是所有 position <= p 的調整值之和
        List<PositionMapping> mappings = new ArrayList<>();

        for (CompiledRule rule : compiledRules) {
            Matcher matcher = rule.pattern().matcher(currentString);
            List<MatchInfo> matches = new ArrayList<>();

            // 收集所有匹配
            while (matcher.find()) {
                matches.add(new MatchInfo(
                        matcher.start(),
                        matcher.end(),
                        matcher.group()
                ));
            }

            if (matches.isEmpty()) {
                continue;
            }

            // 處理每個匹配並計算位置偏移
            StringBuilder newString = getAndResetStringBuilder();
            int lastEnd = 0;
            
            // 新規則產生的映射（在處理完當前規則後才加入 mappings）
            List<PositionMapping> newMappings = new ArrayList<>();
            // 在當前規則處理過程中的累積偏移
            int inRuleOffset = 0;

            for (MatchInfo match : matches) {
                // 計算原始字串中的位置（使用之前規則產生的映射）
                int originalStart = mapToOriginal(match.start(), mappings);
                int originalEnd = mapToOriginal(match.end(), mappings);

                // 記錄捕獲
                capturesWithOffset.add(new CaptureWithOffset(
                        rule.maskType(),
                        match.value(),
                        originalStart,
                        originalEnd
                ));

                // 建構新字串
                newString.append(currentString, lastEnd, match.start());
                int replacementStart = newString.length();
                newString.append(rule.replacement());
                int replacementEnd = newString.length();

                // 計算此次替換造成的長度變化
                int originalLength = match.length();
                int replacementLength = rule.replacement().length();
                int lengthDiff = originalLength - replacementLength;
                
                // 記錄這次替換對後續位置的影響
                // 在新字串中，從 replacementEnd 位置開始，需要加上 lengthDiff + 之前的累積
                // 但我們需要記錄相對於當前處理的字串（不是新字串）的位置
                // 所以我們記錄：在原 currentString 中 match.end() 之後的位置映射調整
                inRuleOffset += lengthDiff;
                
                // 記錄新映射：在新字串中從 replacementEnd 開始的位置需要調整
                newMappings.add(new PositionMapping(replacementEnd, lengthDiff));

                lastEnd = match.end();
            }

            newString.append(currentString.substring(lastEnd));
            
            // 更新映射表：將新映射與舊映射合併
            // 舊映射需要調整位置以對應新字串
            mappings = mergeMappings(mappings, newMappings, matches, rule.replacement().length());
            
            currentString = newString.toString();
        }

        // 按原始位置排序捕獲結果
        capturesWithOffset.sort(Comparator.comparingInt(CaptureWithOffset::startIndex));

        // 轉換為 MaskCapture 列表
        List<MaskCapture> captures = capturesWithOffset.stream()
                .map(c -> new MaskCapture(c.maskType(), c.originalValue(), c.startIndex(), c.endIndex()))
                .toList();

        return new MaskResult(currentString, captures);
    }

    /**
     * 將當前字串位置映射到原始字串位置。
     *
     * @param currentPos 當前字串中的位置
     * @param mappings   位置映射列表
     * @return 對應的原始字串位置
     */
    private int mapToOriginal(int currentPos, List<PositionMapping> mappings) {
        int offset = 0;
        for (PositionMapping mapping : mappings) {
            if (currentPos >= mapping.afterPosition()) {
                offset += mapping.offset();
            }
        }
        return currentPos + offset;
    }

    /**
     * 合併舊映射和新映射。
     * <p>
     * 當字串從 oldString 變為 newString 時，舊的映射位置需要調整。
     * </p>
     *
     * @param oldMappings     舊的映射列表
     * @param newMappings     新產生的映射列表
     * @param matches         本次規則的所有匹配
     * @param replacementLen  替換字串的長度
     * @return 合併後的映射列表
     */
    private List<PositionMapping> mergeMappings(
            List<PositionMapping> oldMappings,
            List<PositionMapping> newMappings,
            List<MatchInfo> matches,
            int replacementLen) {
        
        List<PositionMapping> result = new ArrayList<>();
        
        // 調整舊映射的位置
        for (PositionMapping oldMapping : oldMappings) {
            int oldPos = oldMapping.afterPosition();
            int newPos = adjustPositionForMatches(oldPos, matches, replacementLen);
            result.add(new PositionMapping(newPos, oldMapping.offset()));
        }
        
        // 加入新映射
        result.addAll(newMappings);
        
        // 按位置排序
        result.sort(Comparator.comparingInt(PositionMapping::afterPosition));
        
        return result;
    }

    /**
     * 根據匹配結果調整位置。
     *
     * @param pos            原始位置
     * @param matches        匹配列表
     * @param replacementLen 替換字串長度
     * @return 調整後的位置
     */
    private int adjustPositionForMatches(int pos, List<MatchInfo> matches, int replacementLen) {
        int adjustment = 0;
        for (MatchInfo match : matches) {
            if (pos > match.start()) {
                if (pos >= match.end()) {
                    // 位置在匹配之後，需要調整
                    adjustment += replacementLen - match.length();
                } else {
                    // 位置在匹配之內，這種情況不應該發生
                    // 因為舊映射的位置應該在替換邊界上
                    adjustment += replacementLen - (pos - match.start());
                }
            }
        }
        return pos + adjustment;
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

    /**
     * 匹配資訊記錄。
     * <p>
     * 此內部 record 用於暫存正規表達式匹配的結果，
     * 包含匹配的位置和匹配到的原始值。
     * </p>
     *
     * @param start 匹配起始位置（相對於當前處理中的字串）
     * @param end   匹配結束位置（相對於當前處理中的字串）
     * @param value 匹配到的原始值
     */
    private record MatchInfo(int start, int end, String value) {
        /**
         * 計算匹配內容的長度。
         *
         * @return 匹配內容的字元數
         */
        int length() {
            return end - start;
        }
    }

    /**
     * 帶偏移資訊的捕獲記錄。
     * <p>
     * 此內部 record 用於暫存捕獲結果，其中位置資訊已經轉換為
     * 對應原始字串的位置。
     * </p>
     *
     * @param maskType      遮罩類型標記，例如 "&lt;IP&gt;"
     * @param originalValue 被遮罩的原始值
     * @param startIndex    原始字串中的起始位置
     * @param endIndex      原始字串中的結束位置
     */
    private record CaptureWithOffset(
            String maskType,
            String originalValue,
            int startIndex,
            int endIndex
    ) {
    }

    /**
     * 位置映射記錄。
     * <p>
     * 此內部 record 用於追蹤字串替換造成的位置偏移。
     * 當多個遮罩規則依序執行時，前一個規則的替換會改變字串長度，
     * 此記錄用於計算正確的原始位置。
     * </p>
     * <p>
     * 當當前位置 &gt;= afterPosition 時，需要加上 offset 才能得到原始位置。
     * </p>
     *
     * @param afterPosition 在當前字串中此位置及之後需要應用偏移
     * @param offset        需要加上的偏移量（正值表示原始字串較長）
     */
    private record PositionMapping(int afterPosition, int offset) {
    }
}
