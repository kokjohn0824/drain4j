package com.cht.drain4j.mask;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MaskerHolder record 的單元測試。
 */
@DisplayName("MaskerHolder 容器測試")
class MaskerHolderTest {

    /**
     * 用於測試的簡單 Masker 實作。
     */
    private static class TestMasker implements Masker {
        
        private static final String VERSION = "1.0.0-test";

        @Override
        public String mask(String raw) {
            if (raw == null) {
                return null;
            }
            return raw.replaceAll("\\d+", "<NUM>");
        }

        @Override
        public String getVersion() {
            return VERSION;
        }
    }

    @Nested
    @DisplayName("完整建構子測試")
    class CanonicalConstructorTests {

        @Test
        @DisplayName("應能建立包含所有欄位的 MaskerHolder")
        void shouldCreateHolderWithAllFields() {
            Masker masker = new TestMasker();
            String version = "2.0.0";
            int versionNumber = 2;
            long loadedAt = System.currentTimeMillis();

            MaskerHolder holder = new MaskerHolder(masker, version, versionNumber, loadedAt);

            assertNotNull(holder);
            assertSame(masker, holder.masker());
            assertEquals(version, holder.version());
            assertEquals(versionNumber, holder.versionNumber());
            assertEquals(loadedAt, holder.loadedAtEpochMillis());
        }

        @Test
        @DisplayName("當 masker 為 null 時應拋出 NullPointerException")
        void shouldThrowExceptionWhenMaskerIsNull() {
            assertThrows(NullPointerException.class, () ->
                    new MaskerHolder(null, "1.0.0", 1, System.currentTimeMillis())
            );
        }

        @Test
        @DisplayName("當 version 為 null 時應拋出 NullPointerException")
        void shouldThrowExceptionWhenVersionIsNull() {
            Masker masker = new TestMasker();
            
            assertThrows(NullPointerException.class, () ->
                    new MaskerHolder(masker, null, 1, System.currentTimeMillis())
            );
        }
    }

    @Nested
    @DisplayName("便捷建構子測試")
    class ConvenienceConstructorTests {

        @Test
        @DisplayName("應能使用 Masker 和 versionNumber 建立 MaskerHolder")
        void shouldCreateHolderWithMaskerAndVersionNumber() {
            Masker masker = new TestMasker();
            int versionNumber = 5;
            long beforeCreation = System.currentTimeMillis();

            MaskerHolder holder = new MaskerHolder(masker, versionNumber);

            long afterCreation = System.currentTimeMillis();

            assertNotNull(holder);
            assertSame(masker, holder.masker());
            assertEquals(versionNumber, holder.versionNumber());
        }

        @Test
        @DisplayName("便捷建構子應從 Masker 取得版本字串")
        void shouldGetVersionFromMasker() {
            Masker masker = new TestMasker();

            MaskerHolder holder = new MaskerHolder(masker, 1);

            assertEquals("1.0.0-test", holder.version());
        }

        @Test
        @DisplayName("便捷建構子應自動設定載入時間為當前時間")
        void shouldSetLoadedAtToCurrentTime() {
            Masker masker = new TestMasker();
            long beforeCreation = System.currentTimeMillis();

            MaskerHolder holder = new MaskerHolder(masker, 1);

            long afterCreation = System.currentTimeMillis();

            assertTrue(holder.loadedAtEpochMillis() >= beforeCreation,
                    "loadedAtEpochMillis should be >= beforeCreation");
            assertTrue(holder.loadedAtEpochMillis() <= afterCreation,
                    "loadedAtEpochMillis should be <= afterCreation");
        }

        @Test
        @DisplayName("當 masker 為 null 時便捷建構子應拋出 NullPointerException")
        void shouldThrowExceptionWhenMaskerIsNullInConvenienceConstructor() {
            assertThrows(NullPointerException.class, () ->
                    new MaskerHolder(null, 1)
            );
        }
    }

    @Nested
    @DisplayName("Record 特性測試")
    class RecordCharacteristicsTests {

        @Test
        @DisplayName("MaskerHolder 應為 record 類型")
        void shouldBeRecord() {
            assertTrue(MaskerHolder.class.isRecord());
        }

        @Test
        @DisplayName("兩個相同內容的 MaskerHolder 應該相等")
        void shouldBeEqualWhenContentsAreEqual() {
            Masker masker = new TestMasker();
            long timestamp = System.currentTimeMillis();

            MaskerHolder holder1 = new MaskerHolder(masker, "1.0.0", 1, timestamp);
            MaskerHolder holder2 = new MaskerHolder(masker, "1.0.0", 1, timestamp);

            assertEquals(holder1, holder2);
            assertEquals(holder1.hashCode(), holder2.hashCode());
        }

        @Test
        @DisplayName("不同內容的 MaskerHolder 不應該相等")
        void shouldNotBeEqualWhenContentsAreDifferent() {
            Masker masker = new TestMasker();
            long timestamp = System.currentTimeMillis();

            MaskerHolder holder1 = new MaskerHolder(masker, "1.0.0", 1, timestamp);
            MaskerHolder holder2 = new MaskerHolder(masker, "1.0.0", 2, timestamp);

            assertNotEquals(holder1, holder2);
        }

        @Test
        @DisplayName("toString() 應包含所有欄位資訊")
        void toStringShouldContainAllFields() {
            Masker masker = new TestMasker();
            MaskerHolder holder = new MaskerHolder(masker, "1.0.0", 1, 123456789L);

            String str = holder.toString();

            assertTrue(str.contains("masker"));
            assertTrue(str.contains("version"));
            assertTrue(str.contains("versionNumber"));
            assertTrue(str.contains("loadedAtEpochMillis"));
        }
    }

    @Nested
    @DisplayName("不可變性測試")
    class ImmutabilityTests {

        @Test
        @DisplayName("MaskerHolder 應為不可變")
        void shouldBeImmutable() {
            Masker masker = new TestMasker();
            MaskerHolder holder = new MaskerHolder(masker, 1);

            // Record 類型的欄位都是 final 的，無法在建立後修改
            // 此測試驗證沒有 setter 方法
            assertEquals(0, java.util.Arrays.stream(MaskerHolder.class.getMethods())
                    .filter(m -> m.getName().startsWith("set"))
                    .count());
        }

        @Test
        @DisplayName("多次存取應回傳相同值")
        void shouldReturnSameValuesOnMultipleAccess() {
            Masker masker = new TestMasker();
            MaskerHolder holder = new MaskerHolder(masker, "1.0.0", 1, 123456789L);

            assertSame(holder.masker(), holder.masker());
            assertEquals(holder.version(), holder.version());
            assertEquals(holder.versionNumber(), holder.versionNumber());
            assertEquals(holder.loadedAtEpochMillis(), holder.loadedAtEpochMillis());
        }
    }

    @Nested
    @DisplayName("邊界值測試")
    class BoundaryTests {

        @Test
        @DisplayName("應能處理 versionNumber 為 0")
        void shouldHandleZeroVersionNumber() {
            Masker masker = new TestMasker();

            MaskerHolder holder = new MaskerHolder(masker, 0);

            assertEquals(0, holder.versionNumber());
        }

        @Test
        @DisplayName("應能處理負數 versionNumber")
        void shouldHandleNegativeVersionNumber() {
            Masker masker = new TestMasker();

            MaskerHolder holder = new MaskerHolder(masker, -1);

            assertEquals(-1, holder.versionNumber());
        }

        @Test
        @DisplayName("應能處理空字串 version")
        void shouldHandleEmptyVersion() {
            Masker masker = new TestMasker();

            MaskerHolder holder = new MaskerHolder(masker, "", 1, System.currentTimeMillis());

            assertEquals("", holder.version());
        }

        @Test
        @DisplayName("應能處理 loadedAtEpochMillis 為 0")
        void shouldHandleZeroLoadedAt() {
            Masker masker = new TestMasker();

            MaskerHolder holder = new MaskerHolder(masker, "1.0.0", 1, 0L);

            assertEquals(0L, holder.loadedAtEpochMillis());
        }
    }
}
