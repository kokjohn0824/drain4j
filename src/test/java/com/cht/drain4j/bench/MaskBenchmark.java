package com.cht.drain4j.bench;

import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.extract.MaskResult;
import com.cht.drain4j.mask.CapturingLogMasker;
import com.cht.drain4j.mask.LogMasker;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * LogMasker 與 CapturingLogMasker 效能基準測試。
 * <p>
 * 使用 JMH (Java Microbenchmark Harness) 測試兩種遮罩器的效能差異，
 * 包含基本遮罩操作和帶捕獲的遮罩操作。測試涵蓋多種常見的遮罩模式，
 * 如 IP 位址、UUID、十六進位值、電子郵件等。
 * </p>
 *
 * <h2>執行方式</h2>
 * <pre>{@code
 * // 透過 main 方法執行
 * java -cp ... com.cht.drain4j.bench.MaskBenchmark
 *
 * // 或透過 Maven 執行
 * mvn test -Dtest=MaskBenchmark
 * }</pre>
 *
 * @see LogMasker
 * @see CapturingLogMasker
 * @see org.openjdk.jmh.annotations.Benchmark
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@State(Scope.Benchmark)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
public class MaskBenchmark {

    /**
     * LogMasker 實例，用於基本遮罩操作。
     */
    private LogMasker logMasker;

    /**
     * CapturingLogMasker 實例，用於帶捕獲的遮罩操作。
     */
    private CapturingLogMasker capturingLogMasker;

    /**
     * 包含 IP 位址的測試輸入。
     */
    private String inputWithIp;

    /**
     * 包含 UUID 的測試輸入。
     */
    private String inputWithUuid;

    /**
     * 包含十六進位值的測試輸入。
     */
    private String inputWithHex;

    /**
     * 包含電子郵件的測試輸入。
     */
    private String inputWithEmail;

    /**
     * 包含多種模式的複雜測試輸入。
     */
    private String inputComplex;

    /**
     * 不包含任何需要遮罩內容的測試輸入。
     */
    private String inputNoMatch;

    /**
     * 設定測試環境。
     * <p>
     * 在每次 trial 開始前執行，初始化遮罩器和測試資料。
     * </p>
     */
    @Setup(Level.Trial)
    public void setup() {
        // 建立包含常見遮罩規則的設定
        List<MaskRule> rules = List.of(
                // IP 位址
                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                // UUID
                new MaskRule("UUID", "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"),
                // 十六進位值
                new MaskRule("HEX", "0x[0-9a-fA-F]+"),
                // 電子郵件
                new MaskRule("EMAIL", "[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                // 數字序列（6 位以上）
                new MaskRule("NUM", "\\b\\d{6,}\\b"),
                // MAC 位址
                new MaskRule("MAC", "([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}"),
                // 日期格式 (yyyy-MM-dd)
                new MaskRule("DATE", "\\d{4}-\\d{2}-\\d{2}"),
                // 時間格式 (HH:mm:ss)
                new MaskRule("TIME", "\\d{2}:\\d{2}:\\d{2}")
        );

        MaskConfig config = MaskConfig.builder()
                .version("1.0")
                .rules(rules)
                .build();

        // 初始化兩種遮罩器
        logMasker = new LogMasker(config);
        capturingLogMasker = new CapturingLogMasker(config);

        // 準備各種測試輸入
        inputWithIp = "Connection from 192.168.1.100 to server 10.0.0.50 established";
        inputWithUuid = "Session 550e8400-e29b-41d4-a716-446655440000 created for user";
        inputWithHex = "Memory address 0x1a2b3c4d allocated, pointer at 0xdeadbeef";
        inputWithEmail = "User john.doe@example.com sent message to admin@company.org";
        inputComplex = "2024-01-15 10:23:45 User alice@corp.net logged in from 192.168.1.100 " +
                "session 550e8400-e29b-41d4-a716-446655440000 order 1234567890 " +
                "MAC aa:bb:cc:dd:ee:ff ref 0x1a2b3c4d";
        inputNoMatch = "This is a simple log message without any sensitive data";
    }

    // ========== LogMasker.mask() 測試 ==========

    /**
     * 測試 LogMasker 處理包含 IP 位址的輸入。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskSimple_IP(Blackhole blackhole) {
        blackhole.consume(logMasker.mask(inputWithIp));
    }

    /**
     * 測試 LogMasker 處理包含 UUID 的輸入。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskSimple_UUID(Blackhole blackhole) {
        blackhole.consume(logMasker.mask(inputWithUuid));
    }

    /**
     * 測試 LogMasker 處理包含十六進位值的輸入。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskSimple_HEX(Blackhole blackhole) {
        blackhole.consume(logMasker.mask(inputWithHex));
    }

    /**
     * 測試 LogMasker 處理包含電子郵件的輸入。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskSimple_EMAIL(Blackhole blackhole) {
        blackhole.consume(logMasker.mask(inputWithEmail));
    }

    /**
     * 測試 LogMasker 處理包含多種模式的複雜輸入。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskSimple_Complex(Blackhole blackhole) {
        blackhole.consume(logMasker.mask(inputComplex));
    }

    /**
     * 測試 LogMasker 處理不包含任何需要遮罩內容的輸入。
     * <p>
     * 此測試用於測量沒有匹配時的基準效能。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskSimple_NoMatch(Blackhole blackhole) {
        blackhole.consume(logMasker.mask(inputNoMatch));
    }

    // ========== CapturingLogMasker.maskWithCapture() 測試 ==========

    /**
     * 測試 CapturingLogMasker 處理包含 IP 位址的輸入（帶捕獲）。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskWithCapture_IP(Blackhole blackhole) {
        MaskResult result = capturingLogMasker.maskWithCapture(inputWithIp);
        blackhole.consume(result.maskedLine());
        blackhole.consume(result.captures());
    }

    /**
     * 測試 CapturingLogMasker 處理包含 UUID 的輸入（帶捕獲）。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskWithCapture_UUID(Blackhole blackhole) {
        MaskResult result = capturingLogMasker.maskWithCapture(inputWithUuid);
        blackhole.consume(result.maskedLine());
        blackhole.consume(result.captures());
    }

    /**
     * 測試 CapturingLogMasker 處理包含十六進位值的輸入（帶捕獲）。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskWithCapture_HEX(Blackhole blackhole) {
        MaskResult result = capturingLogMasker.maskWithCapture(inputWithHex);
        blackhole.consume(result.maskedLine());
        blackhole.consume(result.captures());
    }

    /**
     * 測試 CapturingLogMasker 處理包含電子郵件的輸入（帶捕獲）。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskWithCapture_EMAIL(Blackhole blackhole) {
        MaskResult result = capturingLogMasker.maskWithCapture(inputWithEmail);
        blackhole.consume(result.maskedLine());
        blackhole.consume(result.captures());
    }

    /**
     * 測試 CapturingLogMasker 處理包含多種模式的複雜輸入（帶捕獲）。
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskWithCapture_Complex(Blackhole blackhole) {
        MaskResult result = capturingLogMasker.maskWithCapture(inputComplex);
        blackhole.consume(result.maskedLine());
        blackhole.consume(result.captures());
    }

    /**
     * 測試 CapturingLogMasker 處理不包含任何需要遮罩內容的輸入（帶捕獲）。
     * <p>
     * 此測試用於測量沒有匹配時的基準效能。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void maskWithCapture_NoMatch(Blackhole blackhole) {
        MaskResult result = capturingLogMasker.maskWithCapture(inputNoMatch);
        blackhole.consume(result.maskedLine());
        blackhole.consume(result.captures());
    }

    // ========== 對比測試：同樣輸入使用不同遮罩器 ==========

    /**
     * 使用 LogMasker.mask() 處理複雜輸入的基準測試。
     * <p>
     * 與 {@link #compareCapturing_Complex(Blackhole)} 對比，
     * 用於測量不帶捕獲的遮罩操作效能。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void compareSimple_Complex(Blackhole blackhole) {
        blackhole.consume(logMasker.mask(inputComplex));
    }

    /**
     * 使用 CapturingLogMasker.maskWithCapture() 處理複雜輸入的基準測試。
     * <p>
     * 與 {@link #compareSimple_Complex(Blackhole)} 對比，
     * 用於測量帶捕獲的遮罩操作效能開銷。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void compareCapturing_Complex(Blackhole blackhole) {
        MaskResult result = capturingLogMasker.maskWithCapture(inputComplex);
        blackhole.consume(result);
    }

    /**
     * 主方法，用於執行基準測試。
     * <p>
     * 可直接透過 IDE 或命令列執行此方法來啟動 JMH 測試。
     * </p>
     *
     * @param args 命令列參數（未使用）
     * @throws RunnerException 當 JMH 執行失敗時拋出
     */
    public static void main(String[] args) throws RunnerException {
        Options options = new OptionsBuilder()
                .include(MaskBenchmark.class.getSimpleName())
                .forks(1)
                .warmupIterations(3)
                .measurementIterations(5)
                .build();

        new Runner(options).run();
    }
}
