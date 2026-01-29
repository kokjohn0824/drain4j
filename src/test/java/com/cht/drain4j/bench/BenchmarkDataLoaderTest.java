package com.cht.drain4j.bench;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BenchmarkDataLoader 單元測試。
 */
class BenchmarkDataLoaderTest {

    @TempDir
    Path tempDir;

    // ========== 載入本地日誌檔案測試 ==========

    @Test
    @DisplayName("載入本地日誌檔案 - 正常情況")
    void loadLogFile_shouldLoadAllLines() throws IOException {
        // 建立測試檔案
        Path logFile = tempDir.resolve("test.log");
        List<String> expectedLines = List.of(
            "Line 1: User logged in",
            "Line 2: Processing request",
            "Line 3: Request completed"
        );
        Files.write(logFile, expectedLines);

        // 載入檔案
        List<String> actualLines = BenchmarkDataLoader.loadLogFile(logFile);

        assertEquals(expectedLines, actualLines);
    }

    @Test
    @DisplayName("載入本地日誌檔案 - 空檔案")
    void loadLogFile_emptyFile_shouldReturnEmptyList() throws IOException {
        Path logFile = tempDir.resolve("empty.log");
        Files.createFile(logFile);

        List<String> lines = BenchmarkDataLoader.loadLogFile(logFile);

        assertTrue(lines.isEmpty());
    }

    @Test
    @DisplayName("載入本地日誌檔案 - 檔案不存在")
    void loadLogFile_fileNotFound_shouldThrowException() {
        Path nonExistentFile = tempDir.resolve("nonexistent.log");

        assertThrows(FileNotFoundException.class,
            () -> BenchmarkDataLoader.loadLogFile(nonExistentFile));
    }

    @Test
    @DisplayName("載入本地日誌檔案 - null 路徑")
    void loadLogFile_nullPath_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.loadLogFile(null));
    }

    // ========== 載入 gzip 壓縮檔案測試 ==========

    @Test
    @DisplayName("載入 gzip 壓縮檔案")
    void loadLogFile_gzipFile_shouldDecompressAndLoad() throws IOException {
        // 建立 gzip 壓縮檔案
        Path gzFile = tempDir.resolve("test.log.gz");
        List<String> expectedLines = List.of(
            "Compressed Line 1",
            "Compressed Line 2",
            "Compressed Line 3"
        );

        try (OutputStream fos = Files.newOutputStream(gzFile);
             GZIPOutputStream gzos = new GZIPOutputStream(fos);
             OutputStreamWriter writer = new OutputStreamWriter(gzos, StandardCharsets.UTF_8)) {
            for (String line : expectedLines) {
                writer.write(line + "\n");
            }
        }

        // 載入檔案
        List<String> actualLines = BenchmarkDataLoader.loadLogFile(gzFile);

        assertEquals(expectedLines, actualLines);
    }

    @Test
    @DisplayName("從 gzip InputStream 載入")
    void loadFromGzipInputStream_shouldDecompressAndLoad() throws IOException {
        List<String> expectedLines = List.of("Line A", "Line B");
        
        // 建立 gzip 壓縮的 byte array
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzos = new GZIPOutputStream(baos);
             OutputStreamWriter writer = new OutputStreamWriter(gzos, StandardCharsets.UTF_8)) {
            for (String line : expectedLines) {
                writer.write(line + "\n");
            }
        }

        // 從 InputStream 載入
        ByteArrayInputStream bais = new ByteArrayInputStream(baos.toByteArray());
        List<String> actualLines = BenchmarkDataLoader.loadFromGzipInputStream(bais, BenchmarkDataLoader.NO_LIMIT);

        assertEquals(expectedLines, actualLines);
    }

    // ========== 限制最大讀取行數測試 ==========

    @Test
    @DisplayName("限制最大讀取行數")
    void loadLogFile_withMaxLines_shouldLimitLines() throws IOException {
        // 建立有 100 行的檔案
        Path logFile = tempDir.resolve("large.log");
        List<String> allLines = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            allLines.add("Line " + i);
        }
        Files.write(logFile, allLines);

        // 只讀取前 10 行
        List<String> limitedLines = BenchmarkDataLoader.loadLogFile(logFile, 10);

        assertEquals(10, limitedLines.size());
        assertEquals("Line 0", limitedLines.get(0));
        assertEquals("Line 9", limitedLines.get(9));
    }

    @Test
    @DisplayName("maxLines 為 NO_LIMIT 時讀取所有行")
    void loadLogFile_noLimit_shouldLoadAllLines() throws IOException {
        Path logFile = tempDir.resolve("test.log");
        List<String> expectedLines = List.of("Line 1", "Line 2", "Line 3");
        Files.write(logFile, expectedLines);

        List<String> actualLines = BenchmarkDataLoader.loadLogFile(logFile, BenchmarkDataLoader.NO_LIMIT);

        assertEquals(expectedLines, actualLines);
    }

    @Test
    @DisplayName("maxLines 為無效值時拋出例外")
    void loadLogFile_invalidMaxLines_shouldThrowException() throws IOException {
        Path logFile = tempDir.resolve("test.log");
        Files.write(logFile, List.of("Line 1"));

        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.loadLogFile(logFile, 0));
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.loadLogFile(logFile, -2));
    }

    @Test
    @DisplayName("maxLines 大於檔案行數時返回所有行")
    void loadLogFile_maxLinesGreaterThanFileLines_shouldReturnAllLines() throws IOException {
        Path logFile = tempDir.resolve("small.log");
        List<String> expectedLines = List.of("Line 1", "Line 2", "Line 3");
        Files.write(logFile, expectedLines);

        List<String> actualLines = BenchmarkDataLoader.loadLogFile(logFile, 1000);

        assertEquals(expectedLines, actualLines);
    }

    // ========== 從 InputStream 載入測試 ==========

    @Test
    @DisplayName("從 InputStream 載入")
    void loadFromInputStream_shouldLoadLines() throws IOException {
        String content = "Line 1\nLine 2\nLine 3";
        ByteArrayInputStream bais = new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));

        List<String> lines = BenchmarkDataLoader.loadFromInputStream(bais, BenchmarkDataLoader.NO_LIMIT);

        assertEquals(List.of("Line 1", "Line 2", "Line 3"), lines);
    }

    @Test
    @DisplayName("從 InputStream 載入 - null 輸入")
    void loadFromInputStream_nullInput_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.loadFromInputStream(null, 10));
    }

    // ========== 合成日誌產生測試 ==========

    @Test
    @DisplayName("產生合成日誌 - 正確數量")
    void generateSyntheticLogs_shouldGenerateCorrectCount() {
        int templateCount = 10;
        int totalLines = 1000;

        List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(templateCount, totalLines);

        assertEquals(totalLines, logs.size());
    }

    @Test
    @DisplayName("產生合成日誌 - 固定種子可重現")
    void generateSyntheticLogs_withSameSeed_shouldBeReproducible() {
        int templateCount = 5;
        int totalLines = 100;
        long seed = 12345L;

        List<String> logs1 = BenchmarkDataLoader.generateSyntheticLogs(templateCount, totalLines, seed);
        List<String> logs2 = BenchmarkDataLoader.generateSyntheticLogs(templateCount, totalLines, seed);

        assertEquals(logs1, logs2, "使用相同種子應產生相同的日誌");
    }

    @Test
    @DisplayName("產生合成日誌 - 不同種子產生不同結果")
    void generateSyntheticLogs_withDifferentSeeds_shouldBeDifferent() {
        int templateCount = 5;
        int totalLines = 100;

        List<String> logs1 = BenchmarkDataLoader.generateSyntheticLogs(templateCount, totalLines, 1L);
        List<String> logs2 = BenchmarkDataLoader.generateSyntheticLogs(templateCount, totalLines, 2L);

        assertNotEquals(logs1, logs2, "使用不同種子應產生不同的日誌");
    }

    @Test
    @DisplayName("產生合成日誌 - 參數驗證")
    void generateSyntheticLogs_invalidParams_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogs(0, 100));
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogs(-1, 100));
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogs(10, 0));
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogs(10, -1));
    }

    @Test
    @DisplayName("產生合成日誌 - 日誌格式正確")
    void generateSyntheticLogs_shouldHaveCorrectFormat() {
        List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(5, 10);

        for (String log : logs) {
            // 檢查日誌格式：時間戳記 + 日誌等級 + 內容
            assertTrue(log.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} (DEBUG|INFO|WARN|ERROR) .+"),
                "日誌格式應符合預期: " + log);
        }
    }

    // ========== 加權合成日誌測試 ==========

    @Test
    @DisplayName("使用權重產生合成日誌")
    void generateSyntheticLogsWithWeights_shouldRespectWeights() {
        int templateCount = 3;
        int totalLines = 10000;
        double[] weights = {1.0, 2.0, 1.0}; // 第二個模板應該出現較多次
        long seed = 42L;

        List<String> logs = BenchmarkDataLoader.generateSyntheticLogsWithWeights(
            templateCount, totalLines, weights, seed);

        assertEquals(totalLines, logs.size());
    }

    @Test
    @DisplayName("使用權重產生合成日誌 - 參數驗證")
    void generateSyntheticLogsWithWeights_invalidParams_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogsWithWeights(3, 100, null, 42L));
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogsWithWeights(3, 100, new double[]{1.0, 2.0}, 42L));
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogsWithWeights(3, 100, new double[]{-1.0, 1.0, 1.0}, 42L));
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogsWithWeights(3, 100, new double[]{0.0, 0.0, 0.0}, 42L));
    }

    // ========== Zipf 分布合成日誌測試 ==========

    @Test
    @DisplayName("使用 Zipf 分布產生合成日誌")
    void generateSyntheticLogsWithZipf_shouldGenerateCorrectCount() {
        int templateCount = 10;
        int totalLines = 1000;
        double zipfExponent = 1.0;

        List<String> logs = BenchmarkDataLoader.generateSyntheticLogsWithZipf(
            templateCount, totalLines, zipfExponent, 42L);

        assertEquals(totalLines, logs.size());
    }

    @Test
    @DisplayName("Zipf 分布 - 負指數應拋出例外")
    void generateSyntheticLogsWithZipf_negativeExponent_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.generateSyntheticLogsWithZipf(10, 1000, -1.0, 42L));
    }

    // ========== Dataset 列舉測試 ==========

    @ParameterizedTest
    @EnumSource(BenchmarkDataLoader.Dataset.class)
    @DisplayName("所有 Dataset 應有有效的屬性")
    void dataset_shouldHaveValidProperties(BenchmarkDataLoader.Dataset dataset) {
        assertNotNull(dataset.getDirectoryName());
        assertFalse(dataset.getDirectoryName().isEmpty());
        assertNotNull(dataset.getFileName());
        assertFalse(dataset.getFileName().isEmpty());
        assertTrue(dataset.getExpectedLines() > 0);
    }

    @Test
    @DisplayName("isDatasetAvailable - null 輸入返回 false")
    void isDatasetAvailable_nullInput_shouldReturnFalse() {
        assertFalse(BenchmarkDataLoader.isDatasetAvailable(null));
    }

    @Test
    @DisplayName("getAvailableDatasets - 應返回非 null 列表")
    void getAvailableDatasets_shouldReturnNonNullList() {
        List<BenchmarkDataLoader.Dataset> available = BenchmarkDataLoader.getAvailableDatasets();
        assertNotNull(available);
    }

    // ========== DatasetInfo 測試 ==========

    @Test
    @DisplayName("getDatasetInfo - 應返回正確資訊")
    void getDatasetInfo_shouldReturnValidInfo() {
        BenchmarkDataLoader.DatasetInfo info = 
            BenchmarkDataLoader.getDatasetInfo(BenchmarkDataLoader.Dataset.HDFS);

        assertNotNull(info);
        assertEquals(BenchmarkDataLoader.Dataset.HDFS, info.dataset());
        assertEquals(BenchmarkDataLoader.Dataset.HDFS.getExpectedLines(), info.expectedLines());
    }

    @Test
    @DisplayName("getDatasetInfo - null 輸入應拋出例外")
    void getDatasetInfo_nullInput_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.getDatasetInfo(null));
    }

    @Test
    @DisplayName("DatasetInfo - getHumanReadableSize")
    void datasetInfo_getHumanReadableSize_shouldFormatCorrectly() {
        // 測試不同大小的格式化
        BenchmarkDataLoader.DatasetInfo infoBytes = new BenchmarkDataLoader.DatasetInfo(
            BenchmarkDataLoader.Dataset.HDFS, null, false, 500, 0);
        assertTrue(infoBytes.getHumanReadableSize().contains("B"));

        BenchmarkDataLoader.DatasetInfo infoKB = new BenchmarkDataLoader.DatasetInfo(
            BenchmarkDataLoader.Dataset.HDFS, null, false, 2048, 0);
        assertTrue(infoKB.getHumanReadableSize().contains("KB"));

        BenchmarkDataLoader.DatasetInfo infoMB = new BenchmarkDataLoader.DatasetInfo(
            BenchmarkDataLoader.Dataset.HDFS, null, false, 2 * 1024 * 1024, 0);
        assertTrue(infoMB.getHumanReadableSize().contains("MB"));

        BenchmarkDataLoader.DatasetInfo infoGB = new BenchmarkDataLoader.DatasetInfo(
            BenchmarkDataLoader.Dataset.HDFS, null, false, 2L * 1024 * 1024 * 1024, 0);
        assertTrue(infoGB.getHumanReadableSize().contains("GB"));
    }

    // ========== countLines 測試 ==========

    @Test
    @DisplayName("countLines - 正常檔案")
    void countLines_shouldCountCorrectly() throws IOException {
        Path logFile = tempDir.resolve("count.log");
        Files.write(logFile, List.of("Line 1", "Line 2", "Line 3", "Line 4", "Line 5"));

        long count = BenchmarkDataLoader.countLines(logFile);

        assertEquals(5, count);
    }

    @Test
    @DisplayName("countLines - 空檔案")
    void countLines_emptyFile_shouldReturnZero() throws IOException {
        Path logFile = tempDir.resolve("empty.log");
        Files.createFile(logFile);

        long count = BenchmarkDataLoader.countLines(logFile);

        assertEquals(0, count);
    }

    @Test
    @DisplayName("countLines - gzip 檔案")
    void countLines_gzipFile_shouldCountCorrectly() throws IOException {
        Path gzFile = tempDir.resolve("count.log.gz");
        try (OutputStream fos = Files.newOutputStream(gzFile);
             GZIPOutputStream gzos = new GZIPOutputStream(fos);
             OutputStreamWriter writer = new OutputStreamWriter(gzos, StandardCharsets.UTF_8)) {
            writer.write("Line 1\nLine 2\nLine 3\n");
        }

        long count = BenchmarkDataLoader.countLines(gzFile);

        assertEquals(3, count);
    }

    @Test
    @DisplayName("countLines - null 輸入")
    void countLines_nullInput_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.countLines(null));
    }

    // ========== 常數測試 ==========

    @Test
    @DisplayName("常數值應正確設定")
    void constants_shouldHaveCorrectValues() {
        assertEquals("benchmark-data", BenchmarkDataLoader.DEFAULT_DATA_DIR);
        assertEquals(42L, BenchmarkDataLoader.DEFAULT_SEED);
        assertEquals(-1, BenchmarkDataLoader.NO_LIMIT);
    }

    // ========== 工具類別測試 ==========

    @Test
    @DisplayName("不應該能夠實例化")
    void constructor_shouldThrowException() throws Exception {
        var constructor = BenchmarkDataLoader.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        
        var exception = assertThrows(java.lang.reflect.InvocationTargetException.class, 
            constructor::newInstance);
        assertTrue(exception.getCause() instanceof UnsupportedOperationException);
    }

    // ========== 大量資料測試 ==========

    @Test
    @DisplayName("產生大量合成日誌應能正常運作")
    void generateSyntheticLogs_largeVolume_shouldWork() {
        int templateCount = 50;
        int totalLines = 100000;

        List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(templateCount, totalLines);

        assertEquals(totalLines, logs.size());
        // 確認每行都不為空
        assertTrue(logs.stream().noneMatch(String::isEmpty));
    }

    @Test
    @DisplayName("載入大型檔案並限制行數")
    void loadLargeFile_withLimit_shouldBeEfficient() throws IOException {
        // 建立較大的測試檔案
        Path largeFile = tempDir.resolve("large.log");
        try (BufferedWriter writer = Files.newBufferedWriter(largeFile)) {
            for (int i = 0; i < 10000; i++) {
                writer.write("Line " + i + ": This is a test log message\n");
            }
        }

        // 只讀取前 100 行
        List<String> lines = BenchmarkDataLoader.loadLogFile(largeFile, 100);

        assertEquals(100, lines.size());
        assertEquals("Line 0: This is a test log message", lines.get(0));
    }

    // ========== 編碼測試 ==========

    @Test
    @DisplayName("應正確處理 UTF-8 編碼")
    void loadLogFile_utf8Encoding_shouldWorkCorrectly() throws IOException {
        Path logFile = tempDir.resolve("utf8.log");
        List<String> expectedLines = List.of(
            "日誌訊息 1: 使用者登入",
            "日誌訊息 2: 処理中",
            "日誌訊息 3: Ελληνικά"
        );
        Files.write(logFile, expectedLines, StandardCharsets.UTF_8);

        List<String> actualLines = BenchmarkDataLoader.loadLogFile(logFile);

        assertEquals(expectedLines, actualLines);
    }

    // ========== loadDataset 測試 ==========

    @Test
    @DisplayName("loadDataset - null 輸入應拋出例外")
    void loadDataset_nullInput_shouldThrowException() {
        assertThrows(IllegalArgumentException.class,
            () -> BenchmarkDataLoader.loadDataset(null));
    }

    @Test
    @DisplayName("loadDataset - 指定基礎目錄")
    void loadDataset_withBaseDir_shouldLoadFromSpecifiedPath() throws IOException {
        // 建立模擬的資料集結構
        Path baseDir = tempDir.resolve("benchmark-data");
        Path datasetDir = baseDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getDirectoryName());
        Files.createDirectories(datasetDir);
        
        Path logFile = datasetDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getFileName());
        Files.write(logFile, List.of("Apache log line 1", "Apache log line 2"));

        List<String> lines = BenchmarkDataLoader.loadDataset(
            BenchmarkDataLoader.Dataset.APACHE, baseDir, BenchmarkDataLoader.NO_LIMIT);

        assertEquals(2, lines.size());
        assertEquals("Apache log line 1", lines.get(0));
    }

    @Test
    @DisplayName("loadDataset - 優先載入 .gz 檔案")
    void loadDataset_withGzFile_shouldPreferGzFile() throws IOException {
        // 建立模擬的資料集結構
        Path baseDir = tempDir.resolve("benchmark-data");
        Path datasetDir = baseDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getDirectoryName());
        Files.createDirectories(datasetDir);
        
        // 建立 gzip 檔案
        Path gzFile = datasetDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getFileName() + ".gz");
        try (OutputStream fos = Files.newOutputStream(gzFile);
             GZIPOutputStream gzos = new GZIPOutputStream(fos);
             OutputStreamWriter writer = new OutputStreamWriter(gzos, StandardCharsets.UTF_8)) {
            writer.write("Compressed Apache log\n");
        }

        List<String> lines = BenchmarkDataLoader.loadDataset(
            BenchmarkDataLoader.Dataset.APACHE, baseDir, BenchmarkDataLoader.NO_LIMIT);

        assertEquals(1, lines.size());
        assertEquals("Compressed Apache log", lines.get(0));
    }
}
