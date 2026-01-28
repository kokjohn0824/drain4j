package com.cht.drain4j.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DrainMetrics 介面和 NoopMetrics 實作的單元測試。
 */
@DisplayName("DrainMetrics")
class DrainMetricsTest {

    @Nested
    @DisplayName("noop() 靜態方法")
    class NoopMethodTests {

        @Test
        @DisplayName("應回傳非 null 的實例")
        void shouldReturnNonNullInstance() {
            DrainMetrics metrics = DrainMetrics.noop();
            assertNotNull(metrics);
        }

        @Test
        @DisplayName("應總是回傳相同的單例實例")
        void shouldReturnSameSingletonInstance() {
            DrainMetrics metrics1 = DrainMetrics.noop();
            DrainMetrics metrics2 = DrainMetrics.noop();
            assertSame(metrics1, metrics2);
        }

        @Test
        @DisplayName("回傳的實例應為 DrainMetrics 類型")
        void shouldReturnDrainMetricsType() {
            DrainMetrics metrics = DrainMetrics.noop();
            assertInstanceOf(DrainMetrics.class, metrics);
        }
    }

    @Nested
    @DisplayName("NoopMetrics 實作")
    class NoopMetricsTests {

        @Test
        @DisplayName("recordParse 不應拋出例外")
        void recordParseShouldNotThrowException() {
            DrainMetrics metrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> metrics.recordParse(1000L, true));
            assertDoesNotThrow(() -> metrics.recordParse(0L, false));
            assertDoesNotThrow(() -> metrics.recordParse(Long.MAX_VALUE, true));
            assertDoesNotThrow(() -> metrics.recordParse(-1L, false));
        }

        @Test
        @DisplayName("recordMask 不應拋出例外")
        void recordMaskShouldNotThrowException() {
            DrainMetrics metrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> metrics.recordMask(1000L));
            assertDoesNotThrow(() -> metrics.recordMask(0L));
            assertDoesNotThrow(() -> metrics.recordMask(Long.MAX_VALUE));
            assertDoesNotThrow(() -> metrics.recordMask(-1L));
        }

        @Test
        @DisplayName("recordEviction 不應拋出例外")
        void recordEvictionShouldNotThrowException() {
            DrainMetrics metrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> metrics.recordEviction());
        }

        @Test
        @DisplayName("updateClusterCount 不應拋出例外")
        void updateClusterCountShouldNotThrowException() {
            DrainMetrics metrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> metrics.updateClusterCount(0));
            assertDoesNotThrow(() -> metrics.updateClusterCount(100));
            assertDoesNotThrow(() -> metrics.updateClusterCount(Integer.MAX_VALUE));
            assertDoesNotThrow(() -> metrics.updateClusterCount(-1));
        }

        @Test
        @DisplayName("多次呼叫各方法不應有副作用")
        void multipleCallsShouldHaveNoSideEffects() {
            DrainMetrics metrics = DrainMetrics.noop();

            // 多次呼叫所有方法
            for (int i = 0; i < 1000; i++) {
                final int iteration = i;
                assertDoesNotThrow(() -> {
                    metrics.recordParse(iteration * 100L, iteration % 2 == 0);
                    metrics.recordMask(iteration * 50L);
                    metrics.recordEviction();
                    metrics.updateClusterCount(iteration);
                });
            }
        }
    }

    @Nested
    @DisplayName("介面契約")
    class InterfaceContractTests {

        @Test
        @DisplayName("介面應定義 recordParse 方法")
        void shouldDefineRecordParseMethod() throws NoSuchMethodException {
            assertNotNull(DrainMetrics.class.getMethod("recordParse", long.class, boolean.class));
        }

        @Test
        @DisplayName("介面應定義 recordMask 方法")
        void shouldDefineRecordMaskMethod() throws NoSuchMethodException {
            assertNotNull(DrainMetrics.class.getMethod("recordMask", long.class));
        }

        @Test
        @DisplayName("介面應定義 recordEviction 方法")
        void shouldDefineRecordEvictionMethod() throws NoSuchMethodException {
            assertNotNull(DrainMetrics.class.getMethod("recordEviction"));
        }

        @Test
        @DisplayName("介面應定義 updateClusterCount 方法")
        void shouldDefineUpdateClusterCountMethod() throws NoSuchMethodException {
            assertNotNull(DrainMetrics.class.getMethod("updateClusterCount", int.class));
        }

        @Test
        @DisplayName("介面應定義 noop 靜態方法")
        void shouldDefineNoopStaticMethod() throws NoSuchMethodException {
            assertNotNull(DrainMetrics.class.getMethod("noop"));
        }
    }

    @Nested
    @DisplayName("自訂實作")
    class CustomImplementationTests {

        @Test
        @DisplayName("應可建立自訂實作")
        void shouldAllowCustomImplementation() {
            // 建立一個記錄呼叫次數的實作
            int[] callCounts = new int[4];

            DrainMetrics customMetrics = new DrainMetrics() {
                @Override
                public void recordParse(long durationNanos, boolean isNewCluster) {
                    callCounts[0]++;
                }

                @Override
                public void recordMask(long durationNanos) {
                    callCounts[1]++;
                }

                @Override
                public void recordEviction() {
                    callCounts[2]++;
                }

                @Override
                public void updateClusterCount(int count) {
                    callCounts[3]++;
                }
            };

            // 呼叫各方法
            customMetrics.recordParse(100L, true);
            customMetrics.recordMask(50L);
            customMetrics.recordEviction();
            customMetrics.updateClusterCount(10);

            // 驗證呼叫次數
            assertEquals(1, callCounts[0], "recordParse 應被呼叫一次");
            assertEquals(1, callCounts[1], "recordMask 應被呼叫一次");
            assertEquals(1, callCounts[2], "recordEviction 應被呼叫一次");
            assertEquals(1, callCounts[3], "updateClusterCount 應被呼叫一次");
        }
    }
}
