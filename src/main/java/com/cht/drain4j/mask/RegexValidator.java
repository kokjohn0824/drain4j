package com.cht.drain4j.mask;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 正規表達式安全驗證器。
 * <p>
 * 此類別提供對正規表達式進行安全性驗證的功能，
 * 可以檢測可能導致效能問題的危險 pattern。
 * </p>
 * 
 * <h2>驗證項目</h2>
 * <ul>
 *   <li>Pattern 長度檢查（不超過 500 字元）</li>
 *   <li>正規表達式語法正確性</li>
 *   <li>危險的 pattern 構造（可能導致 ReDoS 攻擊）</li>
 *   <li>過於寬鬆的 pattern（如 .* 和 .+）</li>
 *   <li>數字 pattern 是否缺少 word boundaries</li>
 * </ul>
 * 
 * <h2>使用範例</h2>
 * <pre>{@code
 * RegexValidator validator = new RegexValidator();
 * 
 * // 驗證有效的 pattern
 * ValidationResult result = validator.validate("\\d{3}-\\d{4}");
 * System.out.println(result.valid()); // true
 * 
 * // 驗證危險的 pattern
 * ValidationResult dangerous = validator.validate("(a+)+");
 * System.out.println(dangerous.valid()); // false
 * System.out.println(dangerous.errors()); // ["Pattern contains dangerous nested quantifiers..."]
 * 
 * // 帶有警告的驗證
 * ValidationResult withWarning = validator.validate(".*");
 * System.out.println(withWarning.valid()); // true
 * System.out.println(withWarning.warnings()); // ["Pattern '.*' is overly permissive..."]
 * }</pre>
 */
public class RegexValidator {

    /**
     * Pattern 最大允許長度。
     */
    public static final int MAX_PATTERN_LENGTH = 500;

    /**
     * 危險的 pattern 構造，可能導致 ReDoS（Regular Expression Denial of Service）。
     * <p>
     * 這些 pattern 包含巢狀量詞，可能在特定輸入下導致指數級的回溯時間。
     * </p>
     */
    private static final List<Pattern> DANGEROUS_PATTERNS = List.of(
            // 巢狀量詞: (.+)+, (.*)+, (.?)+
            Pattern.compile("\\(\\.\\+\\)\\+"),
            Pattern.compile("\\(\\.\\*\\)\\+"),
            Pattern.compile("\\(\\.\\?\\)\\+"),
            // 巢狀量詞: (.+)*, (.*)*, (.?)*
            Pattern.compile("\\(\\.\\+\\)\\*"),
            Pattern.compile("\\(\\.\\*\\)\\*"),
            Pattern.compile("\\(\\.\\?\\)\\*"),
            // 字元類的巢狀量詞: ([...]+)+, ([...]*)+
            Pattern.compile("\\(\\[[^\\]]+\\]\\+\\)\\+"),
            Pattern.compile("\\(\\[[^\\]]+\\]\\*\\)\\+"),
            Pattern.compile("\\(\\[[^\\]]+\\]\\+\\)\\*"),
            Pattern.compile("\\(\\[[^\\]]+\\]\\*\\)\\*"),
            // 單一字元的巢狀量詞: (a+)+, (a*)+, (a+)*, (a*)*
            Pattern.compile("\\([a-zA-Z]\\+\\)\\+"),
            Pattern.compile("\\([a-zA-Z]\\*\\)\\+"),
            Pattern.compile("\\([a-zA-Z]\\+\\)\\*"),
            Pattern.compile("\\([a-zA-Z]\\*\\)\\*"),
            // 重疊的替代項: (a|a)+, (ab|ab)+
            Pattern.compile("\\(([^|()]+)\\|\\1\\)\\+"),
            Pattern.compile("\\(([^|()]+)\\|\\1\\)\\*")
    );

    /**
     * 過於寬鬆的 pattern 列表。
     */
    private static final List<String> OVERLY_PERMISSIVE_PATTERNS = List.of(
            ".*",
            ".+",
            ".?"
    );

    /**
     * 數字相關的 pattern（可能需要 word boundaries）。
     */
    private static final Pattern DIGIT_PATTERN = Pattern.compile(
            "\\\\d[+*]|\\\\d\\{\\d+[,]?\\d*\\}|\\[0-9\\][+*]|\\[0-9\\]\\{\\d+[,]?\\d*\\}"
    );

    /**
     * Word boundary pattern。
     */
    private static final Pattern WORD_BOUNDARY_PATTERN = Pattern.compile("\\\\b");

    /**
     * 效能測試中每行執行的警告閾值（毫秒）。
     */
    public static final long PERFORMANCE_WARNING_THRESHOLD_MS = 1L;

    /**
     * 驗證正規表達式的安全性。
     * <p>
     *
     * <p>此方法會進行以下檢查：</p>
     * <ol>
     *   <li>檢查 pattern 是否為 null 或空白</li>
     *   <li>檢查 pattern 長度是否超過限制</li>
     *   <li>驗證正規表達式語法是否正確</li>
     *   <li>檢測危險的 pattern 構造</li>
     *   <li>警告過於寬鬆的 pattern</li>
     *   <li>建議數字 pattern 加入 word boundaries</li>
     * </ol>
     *
     * @param pattern 要驗證的正規表達式
     * @return 驗證結果，包含是否有效、錯誤訊息和警告訊息
     */
    public ValidationResult validate(String pattern) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        // 1. 檢查 null 或空白
        if (pattern == null || pattern.isBlank()) {
            return ValidationResult.failure("Pattern must not be null or blank");
        }

        // 2. 檢查長度
        if (pattern.length() > MAX_PATTERN_LENGTH) {
            return ValidationResult.failure(
                    String.format("Pattern length %d exceeds maximum allowed length %d",
                            pattern.length(), MAX_PATTERN_LENGTH)
            );
        }

        // 3. 驗證語法
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            return ValidationResult.failure(
                    String.format("Invalid regex syntax: %s", e.getDescription())
            );
        }

        // 4. 檢測危險的 pattern
        for (Pattern dangerousPattern : DANGEROUS_PATTERNS) {
            if (dangerousPattern.matcher(pattern).find()) {
                errors.add(String.format(
                        "Pattern contains dangerous nested quantifiers that may cause ReDoS: '%s'",
                        pattern
                ));
                break; // 只報告一次
            }
        }

        // 如果有錯誤，返回失敗結果
        if (!errors.isEmpty()) {
            return new ValidationResult(false, errors, warnings);
        }

        // 5. 警告過於寬鬆的 pattern
        for (String permissive : OVERLY_PERMISSIVE_PATTERNS) {
            if (pattern.equals(permissive)) {
                warnings.add(String.format(
                        "Pattern '%s' is overly permissive and may match unintended content. " +
                                "Consider using a more specific pattern.",
                        pattern
                ));
                break;
            }
        }

        // 6. 建議數字 pattern 加入 word boundaries
        if (DIGIT_PATTERN.matcher(pattern).find() && !WORD_BOUNDARY_PATTERN.matcher(pattern).find()) {
            warnings.add(
                    "Pattern contains digit matching without word boundaries (\\b). " +
                            "Consider adding \\b to prevent partial matches within larger numbers."
            );
        }

        // 返回結果
        if (warnings.isEmpty()) {
            return ValidationResult.success();
        } else {
            return ValidationResult.withWarnings(warnings);
        }
    }

    /**
     * 驗證正規表達式的安全性，並對測試資料執行效能測試。
     * <p>
     * 此方法會先進行基本驗證（與 {@link #validate(String)} 相同），
     * 然後在提供的測試資料上實際執行 replaceAll 操作來測試效能。
     * </p>
     *
     * <p><strong>效能測試邏輯</strong></p>
     * <ul>
     *   <li>對每一行測試資料執行 pattern.matcher().replaceAll() 操作</li>
     *   <li>測量每行的執行時間</li>
     *   <li>若單行執行時間超過 {@value #PERFORMANCE_WARNING_THRESHOLD_MS} 毫秒，加入警告</li>
     *   <li>若執行過程中發生例外，返回失敗結果</li>
     * </ul>
     *
     * <p><strong>使用範例</strong></p>
     * <pre>{@code
     * RegexValidator validator = new RegexValidator();
     * List<String> testData = List.of(
     *     "User logged in from 192.168.1.1",
     *     "Error: connection timeout after 30s",
     *     "Processing order #12345"
     * );
     * 
     * ValidationResult result = validator.validateWithPerformanceTest(
     *     "\\d+",
     *     testData,
     *     "<NUM>"
     * );
     * 
     * if (result.valid()) {
     *     System.out.println("Pattern is safe to use");
     *     if (result.hasWarnings()) {
     *         System.out.println("Warnings: " + result.warnings());
     *     }
     * } else {
     *     System.out.println("Errors: " + result.errors());
     * }
     * }</pre>
     *
     * @param pattern     要驗證的正規表達式
     * @param testData    用於效能測試的測試資料列表
     * @param replacement 用於 replaceAll 的替換字串
     * @return 驗證結果，包含是否有效、錯誤訊息和警告訊息
     * @throws IllegalArgumentException 當 testData 為 null 時拋出
     * @throws IllegalArgumentException 當 replacement 為 null 時拋出
     */
    public ValidationResult validateWithPerformanceTest(String pattern, List<String> testData, String replacement) {
        if (testData == null) {
            throw new IllegalArgumentException("testData must not be null");
        }
        if (replacement == null) {
            throw new IllegalArgumentException("replacement must not be null");
        }

        // 先執行基本驗證
        ValidationResult basicResult = validate(pattern);
        
        // 如果基本驗證失敗，直接返回
        if (!basicResult.valid()) {
            return basicResult;
        }

        // 如果測試資料為空，返回基本驗證結果
        if (testData.isEmpty()) {
            return basicResult;
        }

        // 收集警告（保留基本驗證的警告）
        List<String> warnings = new ArrayList<>(basicResult.warnings());

        // 編譯 pattern
        Pattern compiledPattern = Pattern.compile(pattern);

        // 對每一行測試資料執行效能測試
        for (int i = 0; i < testData.size(); i++) {
            String line = testData.get(i);
            if (line == null) {
                continue; // 跳過 null 行
            }

            try {
                long startTime = System.nanoTime();
                Matcher matcher = compiledPattern.matcher(line);
                matcher.replaceAll(replacement);
                long endTime = System.nanoTime();

                long elapsedMs = (endTime - startTime) / 1_000_000;
                
                if (elapsedMs > PERFORMANCE_WARNING_THRESHOLD_MS) {
                    warnings.add(String.format(
                            "Performance warning: line %d took %d ms to process (threshold: %d ms). " +
                                    "Line content: '%s'",
                            i + 1, elapsedMs, PERFORMANCE_WARNING_THRESHOLD_MS,
                            truncateLine(line, 50)
                    ));
                }
            } catch (Exception e) {
                return ValidationResult.failure(String.format(
                        "Performance test failed on line %d: %s",
                        i + 1, e.getMessage()
                ));
            }
        }

        // 返回結果
        if (warnings.isEmpty()) {
            return ValidationResult.success();
        } else {
            return ValidationResult.withWarnings(warnings);
        }
    }

    /**
     * 截斷過長的行內容，用於警告訊息。
     *
     * @param line      原始行內容
     * @param maxLength 最大長度
     * @return 截斷後的行內容，若超過最大長度則加上 "..."
     */
    private String truncateLine(String line, int maxLength) {
        if (line.length() <= maxLength) {
            return line;
        }
        return line.substring(0, maxLength) + "...";
    }

    /**
     * 驗證結果 record。
     * <p>
     * 封裝正規表達式驗證的結果，包含驗證是否通過、錯誤訊息列表和警告訊息列表。
     * </p>
     *
     * <h2>使用範例</h2>
     * <pre>{@code
     * // 成功的驗證結果
     * ValidationResult success = ValidationResult.success();
     * System.out.println(success.valid());    // true
     * System.out.println(success.errors());   // []
     * System.out.println(success.warnings()); // []
     *
     * // 失敗的驗證結果
     * ValidationResult failure = ValidationResult.failure("Invalid regex syntax");
     * System.out.println(failure.valid());    // false
     * System.out.println(failure.errors());   // ["Invalid regex syntax"]
     *
     * // 帶有警告的驗證結果
     * ValidationResult withWarnings = ValidationResult.withWarnings(
     *     List.of("Pattern may cause performance issues")
     * );
     * System.out.println(withWarnings.valid());    // true
     * System.out.println(withWarnings.warnings()); // ["Pattern may cause performance issues"]
     * }</pre>
     *
     * @param valid    驗證是否通過
     * @param errors   錯誤訊息列表，若驗證通過則為空列表
     * @param warnings 警告訊息列表，即使驗證通過也可能包含警告
     */
    public record ValidationResult(
            boolean valid,
            List<String> errors,
            List<String> warnings
    ) {
        /**
         * Compact constructor，負責參數驗證並確保列表不可變。
         *
         * @throws IllegalArgumentException 當 errors 為 null 時拋出
         * @throws IllegalArgumentException 當 warnings 為 null 時拋出
         */
        public ValidationResult {
            if (errors == null) {
                throw new IllegalArgumentException("errors must not be null");
            }
            if (warnings == null) {
                throw new IllegalArgumentException("warnings must not be null");
            }
            // 確保列表不可變
            errors = List.copyOf(errors);
            warnings = List.copyOf(warnings);
        }

        /**
         * 建立成功的驗證結果。
         * <p>
         * 此工廠方法用於表示驗證通過且沒有任何錯誤或警告的情況。
         * </p>
         *
         * @return 驗證成功的 ValidationResult，valid 為 true，errors 和 warnings 皆為空列表
         */
        public static ValidationResult success() {
            return new ValidationResult(true, List.of(), List.of());
        }

        /**
         * 建立失敗的驗證結果。
         * <p>
         * 此工廠方法用於表示驗證失敗的情況，包含單一錯誤訊息。
         * </p>
         *
         * @param error 錯誤訊息，描述驗證失敗的原因
         * @return 驗證失敗的 ValidationResult，valid 為 false，errors 包含指定的錯誤訊息
         * @throws IllegalArgumentException 當 error 為 null 時拋出
         */
        public static ValidationResult failure(String error) {
            if (error == null) {
                throw new IllegalArgumentException("error must not be null");
            }
            return new ValidationResult(false, List.of(error), List.of());
        }

        /**
         * 建立帶有警告的驗證結果。
         * <p>
         * 此工廠方法用於表示驗證通過但有警告的情況，
         * 例如 pattern 可能導致效能問題但仍然是有效的正規表達式。
         * </p>
         *
         * @param warnings 警告訊息列表
         * @return 驗證成功但帶有警告的 ValidationResult，valid 為 true
         * @throws IllegalArgumentException 當 warnings 為 null 時拋出
         */
        public static ValidationResult withWarnings(List<String> warnings) {
            if (warnings == null) {
                throw new IllegalArgumentException("warnings must not be null");
            }
            return new ValidationResult(true, List.of(), warnings);
        }

        /**
         * 檢查是否有任何錯誤。
         *
         * @return 如果有至少一個錯誤則返回 true，否則返回 false
         */
        public boolean hasErrors() {
            return !errors.isEmpty();
        }

        /**
         * 檢查是否有任何警告。
         *
         * @return 如果有至少一個警告則返回 true，否則返回 false
         */
        public boolean hasWarnings() {
            return !warnings.isEmpty();
        }
    }
}
