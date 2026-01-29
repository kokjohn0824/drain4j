package com.cht.drain4j.bench;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BenchmarkReportGenerator 單元測試。
 */
@DisplayName("BenchmarkReportGenerator 測試")
class BenchmarkReportGeneratorTest {

    private BenchmarkReportGenerator generator;

    @BeforeEach
    void setUp() {
        generator = new BenchmarkReportGenerator();
    }

    // ========== JMH 結果載入測試 ==========

    @Nested
    @DisplayName("JMH 結果載入測試")
    class JmhLoadingTests {

        @Test
        @DisplayName("應能解析有效的 JMH JSON")
        void shouldParseValidJmhJson() throws IOException {
            String jmhJson = """
                    [
                      {
                        "benchmark": "com.cht.drain4j.bench.Drain4JVsDrain3Benchmark.parseSequential",
                        "mode": "thrpt",
                        "threads": 1,
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "params": {
                          "dataset": "synthetic",
                          "lineCount": "10000"
                        },
                        "primaryMetric": {
                          "score": 150000.5,
                          "scoreError": 1234.5,
                          "scoreUnit": "ops/s"
                        }
                      }
                    ]
                    """;

            generator.loadJmhResultsFromString(jmhJson);

            List<BenchmarkReportGenerator.JmhResult> results = generator.getJmhResults();
            assertEquals(1, results.size());

            BenchmarkReportGenerator.JmhResult result = results.get(0);
            assertEquals("com.cht.drain4j.bench.Drain4JVsDrain3Benchmark.parseSequential",
                    result.benchmark());
            assertEquals("thrpt", result.mode());
            assertEquals(1, result.forks());
            assertEquals(3, result.warmupIterations());
            assertEquals(5, result.measurementIterations());
            assertEquals("synthetic", result.params().get("dataset"));
            assertEquals("10000", result.params().get("lineCount"));
            assertEquals(150000.5, result.score(), 0.1);
            assertEquals(1234.5, result.scoreError(), 0.1);
            assertEquals("ops/s", result.scoreUnit());
        }

        @Test
        @DisplayName("應能解析多個 benchmark 結果")
        void shouldParseMultipleBenchmarkResults() throws IOException {
            String jmhJson = """
                    [
                      {
                        "benchmark": "test.Benchmark1",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "params": {"dataset": "synthetic"},
                        "primaryMetric": {"score": 100000, "scoreError": 100, "scoreUnit": "ops/s"}
                      },
                      {
                        "benchmark": "test.Benchmark2",
                        "mode": "avgt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "params": {"dataset": "hdfs"},
                        "primaryMetric": {"score": 0.5, "scoreError": 0.01, "scoreUnit": "ms/op"}
                      }
                    ]
                    """;

            generator.loadJmhResultsFromString(jmhJson);

            List<BenchmarkReportGenerator.JmhResult> results = generator.getJmhResults();
            assertEquals(2, results.size());
            assertEquals("test.Benchmark1", results.get(0).benchmark());
            assertEquals("test.Benchmark2", results.get(1).benchmark());
        }

        @Test
        @DisplayName("應能從 InputStream 載入")
        void shouldLoadFromInputStream() throws IOException {
            String jmhJson = """
                    [
                      {
                        "benchmark": "test.Benchmark",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "primaryMetric": {"score": 50000, "scoreError": 50, "scoreUnit": "ops/s"}
                      }
                    ]
                    """;

            ByteArrayInputStream inputStream = new ByteArrayInputStream(
                    jmhJson.getBytes(StandardCharsets.UTF_8));

            generator.loadJmhResults(inputStream);

            assertEquals(1, generator.getJmhResults().size());
        }

        @Test
        @DisplayName("應拒絕 null 輸入")
        void shouldRejectNullInput() {
            assertThrows(IllegalArgumentException.class,
                    () -> generator.loadJmhResultsFromString(null));
        }

        @Test
        @DisplayName("應拒絕空白字串")
        void shouldRejectBlankString() {
            assertThrows(IllegalArgumentException.class,
                    () -> generator.loadJmhResultsFromString("   "));
        }

        @Test
        @DisplayName("應能從檔案載入")
        void shouldLoadFromFile(@TempDir Path tempDir) throws IOException {
            String jmhJson = """
                    [
                      {
                        "benchmark": "test.Benchmark",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "primaryMetric": {"score": 75000, "scoreError": 75, "scoreUnit": "ops/s"}
                      }
                    ]
                    """;

            Path jsonFile = tempDir.resolve("jmh-result.json");
            Files.writeString(jsonFile, jmhJson);

            generator.loadJmhResults(jsonFile);

            assertEquals(1, generator.getJmhResults().size());
            assertEquals(75000, generator.getJmhResults().get(0).score(), 0.1);
        }
    }

    // ========== Drain3 結果載入測試 ==========

    @Nested
    @DisplayName("Drain3 結果載入測試")
    class Drain3LoadingTests {

        @Test
        @DisplayName("應能解析有效的 Drain3 JSON")
        void shouldParseValidDrain3Json() throws IOException {
            String drain3Json = """
                    {
                      "implementation": "Drain3",
                      "version": "0.9.11",
                      "dataset": "HDFS",
                      "input_file": "/path/to/logs.txt",
                      "total_lines": 100000,
                      "warmup_lines": 1000,
                      "total_time_ms": 5000.5,
                      "throughput_lines_per_sec": 20000.0,
                      "avg_time_per_line_us": 50.0,
                      "cluster_count": 150,
                      "memory_peak_mb": 256.5,
                      "memory_current_mb": 128.2,
                      "parameters": {
                        "depth": 4,
                        "sim_th": 0.4,
                        "max_children": 100
                      },
                      "timestamp": "2024-01-15T10:30:00"
                    }
                    """;

            generator.loadDrain3ResultsFromString(drain3Json);

            BenchmarkReportGenerator.Drain3BenchmarkResult result = generator.getDrain3Result();
            assertNotNull(result);
            assertEquals("Drain3", result.implementation());
            assertEquals("0.9.11", result.version());
            assertEquals("HDFS", result.dataset());
            assertEquals(100000, result.totalLines());
            assertEquals(1000, result.warmupLines());
            assertEquals(5000.5, result.totalTimeMs(), 0.1);
            assertEquals(20000.0, result.throughput(), 0.1);
            assertEquals(50.0, result.avgTimeUs(), 0.1);
            assertEquals(150, result.clusterCount());
            assertEquals(256.5, result.memoryPeakMb(), 0.1);
            assertEquals(128.2, result.memoryCurrentMb(), 0.1);
            assertEquals(4, result.parameters().get("depth"));
        }

        @Test
        @DisplayName("應拒絕 null 輸入")
        void shouldRejectNullInput() {
            assertThrows(IllegalArgumentException.class,
                    () -> generator.loadDrain3ResultsFromString(null));
        }

        @Test
        @DisplayName("應能從檔案載入")
        void shouldLoadFromFile(@TempDir Path tempDir) throws IOException {
            String drain3Json = """
                    {
                      "implementation": "Drain3",
                      "version": "0.9.11",
                      "dataset": "Apache",
                      "total_lines": 50000,
                      "warmup_lines": 500,
                      "total_time_ms": 2500.0,
                      "throughput_lines_per_sec": 20000.0,
                      "avg_time_per_line_us": 50.0,
                      "cluster_count": 75,
                      "memory_peak_mb": 128.0,
                      "memory_current_mb": 64.0,
                      "parameters": {},
                      "timestamp": "2024-01-15T10:30:00"
                    }
                    """;

            Path jsonFile = tempDir.resolve("drain3-result.json");
            Files.writeString(jsonFile, drain3Json);

            generator.loadDrain3Results(jsonFile);

            assertNotNull(generator.getDrain3Result());
            assertEquals("Apache", generator.getDrain3Result().dataset());
        }
    }

    // ========== 報告產生測試 ==========

    @Nested
    @DisplayName("報告產生測試")
    class ReportGenerationTests {

        @Test
        @DisplayName("應能產生基本報告")
        void shouldGenerateBasicReport() {
            String report = generator.generateReport();

            assertNotNull(report);
            assertTrue(report.contains("# Drain4J vs Drain3 效能比較報告"));
            assertTrue(report.contains("## 目錄"));
            assertTrue(report.contains("## 測試環境"));
            assertTrue(report.contains("## 測試參數"));
            assertTrue(report.contains("## 效能比較"));
            assertTrue(report.contains("## 叢集比較"));
            assertTrue(report.contains("## 結論"));
        }

        @Test
        @DisplayName("應能產生包含 JMH 結果的報告")
        void shouldGenerateReportWithJmhResults() throws IOException {
            String jmhJson = """
                    [
                      {
                        "benchmark": "com.cht.drain4j.bench.Drain4JVsDrain3Benchmark.parseSequential",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "params": {"dataset": "synthetic", "lineCount": "10000"},
                        "primaryMetric": {"score": 150000, "scoreError": 1000, "scoreUnit": "ops/s"}
                      }
                    ]
                    """;

            generator.loadJmhResultsFromString(jmhJson);
            String report = generator.generateReport();

            assertTrue(report.contains("synthetic"));
            assertTrue(report.contains("### JMH 測試配置"));
            assertTrue(report.contains("Forks"));
            assertTrue(report.contains("Warmup 迭代"));
        }

        @Test
        @DisplayName("應能產生包含 Drain3 結果的報告")
        void shouldGenerateReportWithDrain3Results() throws IOException {
            String drain3Json = """
                    {
                      "implementation": "Drain3",
                      "version": "0.9.11",
                      "dataset": "HDFS",
                      "total_lines": 100000,
                      "warmup_lines": 1000,
                      "total_time_ms": 5000,
                      "throughput_lines_per_sec": 20000,
                      "avg_time_per_line_us": 50,
                      "cluster_count": 150,
                      "memory_peak_mb": 256,
                      "memory_current_mb": 128,
                      "parameters": {"depth": 4, "sim_th": 0.4, "max_children": 100},
                      "timestamp": "2024-01-15T10:30:00"
                    }
                    """;

            generator.loadDrain3ResultsFromString(drain3Json);
            String report = generator.generateReport();

            assertTrue(report.contains("0.9.11"));
            assertTrue(report.contains("HDFS"));
            assertTrue(report.contains("### 資料集"));
        }

        @Test
        @DisplayName("應能自訂報告標題")
        void shouldAllowCustomTitle() {
            generator.setReportTitle("自訂測試報告");
            String report = generator.generateReport();

            assertTrue(report.contains("# 自訂測試報告"));
        }

        @Test
        @DisplayName("null 標題應使用預設值")
        void shouldUseDefaultTitleForNull() {
            generator.setReportTitle(null);
            String report = generator.generateReport();

            assertTrue(report.contains("# " + BenchmarkReportGenerator.DEFAULT_TITLE));
        }
    }

    // ========== 報告儲存測試 ==========

    @Nested
    @DisplayName("報告儲存測試")
    class ReportSavingTests {

        @Test
        @DisplayName("應能儲存報告至檔案")
        void shouldSaveReportToFile(@TempDir Path tempDir) throws IOException {
            Path outputPath = tempDir.resolve("report.md");

            generator.saveReport(outputPath);

            assertTrue(Files.exists(outputPath));
            String content = Files.readString(outputPath);
            assertTrue(content.contains("# Drain4J vs Drain3 效能比較報告"));
        }

        @Test
        @DisplayName("應能儲存報告至 OutputStream")
        void shouldSaveReportToOutputStream() throws IOException {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

            generator.saveReport(outputStream);

            String content = outputStream.toString(StandardCharsets.UTF_8);
            assertTrue(content.contains("# Drain4J vs Drain3 效能比較報告"));
        }

        @Test
        @DisplayName("應拒絕 null 輸出路徑")
        void shouldRejectNullOutputPath() {
            assertThrows(IllegalArgumentException.class,
                    () -> generator.saveReport((Path) null));
        }
    }

    // ========== 環境資訊測試 ==========

    @Nested
    @DisplayName("環境資訊測試")
    class EnvironmentInfoTests {

        @Test
        @DisplayName("應能偵測環境資訊")
        void shouldDetectEnvironmentInfo() {
            BenchmarkReportGenerator.EnvironmentInfo info =
                    BenchmarkReportGenerator.EnvironmentInfo.detect();

            assertNotNull(info);
            assertNotNull(info.osName());
            assertNotNull(info.osVersion());
            assertNotNull(info.osArch());
            assertNotNull(info.javaVersion());
            assertNotNull(info.javaVmName());
            assertTrue(info.availableProcessors() > 0);
            assertTrue(info.maxMemory() > 0);
        }

        @Test
        @DisplayName("應能設定環境資訊")
        void shouldAllowSettingEnvironmentInfo() {
            BenchmarkReportGenerator.EnvironmentInfo customInfo =
                    new BenchmarkReportGenerator.EnvironmentInfo(
                            "TestOS", "1.0", "amd64", "17", "OpenJDK", 8, 4L * 1024 * 1024 * 1024);

            generator.setEnvironmentInfo(customInfo);

            assertEquals(customInfo, generator.getEnvironmentInfo());
        }
    }

    // ========== JmhResult 測試 ==========

    @Nested
    @DisplayName("JmhResult 測試")
    class JmhResultTests {

        @Test
        @DisplayName("應能取得短名稱")
        void shouldGetShortName() throws IOException {
            String jmhJson = """
                    [
                      {
                        "benchmark": "com.cht.drain4j.bench.Drain4JVsDrain3Benchmark.parseSequential",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "primaryMetric": {"score": 100000, "scoreError": 100, "scoreUnit": "ops/s"}
                      }
                    ]
                    """;

            generator.loadJmhResultsFromString(jmhJson);
            BenchmarkReportGenerator.JmhResult result = generator.getJmhResults().get(0);

            assertEquals("parseSequential", result.getShortName());
        }

        @Test
        @DisplayName("沒有點的 benchmark 名稱應返回完整名稱")
        void shouldReturnFullNameWhenNoDot() throws IOException {
            String jmhJson = """
                    [
                      {
                        "benchmark": "SimpleBenchmark",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "primaryMetric": {"score": 100000, "scoreError": 100, "scoreUnit": "ops/s"}
                      }
                    ]
                    """;

            generator.loadJmhResultsFromString(jmhJson);
            BenchmarkReportGenerator.JmhResult result = generator.getJmhResults().get(0);

            assertEquals("SimpleBenchmark", result.getShortName());
        }
    }

    // ========== 鏈式呼叫測試 ==========

    @Nested
    @DisplayName("鏈式呼叫測試")
    class FluentApiTests {

        @Test
        @DisplayName("所有設定方法應支援鏈式呼叫")
        void shouldSupportFluentApi() throws IOException {
            String jmhJson = """
                    [{"benchmark": "test", "mode": "thrpt", "forks": 1, 
                      "warmupIterations": 3, "measurementIterations": 5,
                      "primaryMetric": {"score": 100, "scoreError": 1, "scoreUnit": "ops/s"}}]
                    """;

            String drain3Json = """
                    {"implementation": "Drain3", "version": "0.9.11", "dataset": "test",
                     "total_lines": 1000, "warmup_lines": 100, "total_time_ms": 100,
                     "throughput_lines_per_sec": 10000, "avg_time_per_line_us": 100,
                     "cluster_count": 10, "memory_peak_mb": 10, "memory_current_mb": 5,
                     "parameters": {}, "timestamp": "2024-01-01"}
                    """;

            BenchmarkReportGenerator result = generator
                    .setReportTitle("Test Report")
                    .loadJmhResultsFromString(jmhJson)
                    .loadDrain3ResultsFromString(drain3Json)
                    .setEnvironmentInfo(BenchmarkReportGenerator.EnvironmentInfo.detect());

            assertSame(generator, result);
            assertEquals(1, generator.getJmhResults().size());
            assertNotNull(generator.getDrain3Result());
        }
    }

    // ========== 整合測試 ==========

    @Nested
    @DisplayName("整合測試")
    class IntegrationTests {

        @Test
        @DisplayName("應能產生完整報告")
        void shouldGenerateCompleteReport(@TempDir Path tempDir) throws IOException {
            // 準備 JMH 結果
            String jmhJson = """
                    [
                      {
                        "benchmark": "com.cht.drain4j.bench.Drain4JVsDrain3Benchmark.parseSequential",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "params": {"dataset": "synthetic", "lineCount": "100000"},
                        "primaryMetric": {"score": 250000, "scoreError": 5000, "scoreUnit": "ops/s"}
                      },
                      {
                        "benchmark": "com.cht.drain4j.bench.Drain4JVsDrain3Benchmark.parseBatch1000",
                        "mode": "thrpt",
                        "forks": 1,
                        "warmupIterations": 3,
                        "measurementIterations": 5,
                        "params": {"dataset": "synthetic", "lineCount": "100000"},
                        "primaryMetric": {"score": 300, "scoreError": 10, "scoreUnit": "ops/s"}
                      }
                    ]
                    """;

            // 準備 Drain3 結果
            String drain3Json = """
                    {
                      "implementation": "Drain3",
                      "version": "0.9.11",
                      "dataset": "synthetic",
                      "input_file": "/path/to/logs.txt",
                      "total_lines": 100000,
                      "warmup_lines": 1000,
                      "total_time_ms": 10000,
                      "throughput_lines_per_sec": 10000,
                      "avg_time_per_line_us": 100,
                      "cluster_count": 50,
                      "memory_peak_mb": 128,
                      "memory_current_mb": 64,
                      "parameters": {"depth": 4, "sim_th": 0.4, "max_children": 100},
                      "timestamp": "2024-01-15T10:30:00"
                    }
                    """;

            // 產生報告
            generator.loadJmhResultsFromString(jmhJson)
                    .loadDrain3ResultsFromString(drain3Json)
                    .setReportTitle("完整測試報告");

            Path outputPath = tempDir.resolve("complete-report.md");
            generator.saveReport(outputPath);

            // 驗證報告內容
            String report = Files.readString(outputPath);

            assertTrue(report.contains("# 完整測試報告"));
            assertTrue(report.contains("## 測試環境"));
            assertTrue(report.contains("0.9.11")); // Drain3 版本
            assertTrue(report.contains("synthetic")); // 資料集
            assertTrue(report.contains("100,000")); // 行數（有千分位）
            assertTrue(report.contains("### 吞吐量比較"));
            assertTrue(report.contains("### 延遲比較"));
            assertTrue(report.contains("### 記憶體使用量"));
            assertTrue(report.contains("## 結論"));
        }
    }
}
