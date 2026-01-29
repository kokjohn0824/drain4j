package com.cht.drain4j.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TokenPool 單元測試。
 */
@DisplayName("TokenPool 測試")
class TokenPoolTest {

    private TokenPool pool;

    @BeforeEach
    void setUp() {
        pool = new TokenPool();
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("預設建構子應使用預設值")
        void defaultConstructor_shouldUseDefaultValues() {
            TokenPool defaultPool = new TokenPool();

            assertEquals(TokenPool.DEFAULT_MAX_SIZE, defaultPool.getMaxSize());
            assertEquals(TokenPool.DEFAULT_MAX_STRING_LENGTH, defaultPool.getMaxStringLength());
        }

        @Test
        @DisplayName("預設最大容量應為 100,000")
        void defaultMaxSize_shouldBe100000() {
            assertEquals(100_000, TokenPool.DEFAULT_MAX_SIZE);
        }

        @Test
        @DisplayName("預設最大字串長度應為 256")
        void defaultMaxStringLength_shouldBe256() {
            assertEquals(256, TokenPool.DEFAULT_MAX_STRING_LENGTH);
        }

        @Test
        @DisplayName("單參數建構子應使用指定容量")
        void singleParamConstructor_shouldUseSpecifiedMaxSize() {
            TokenPool customPool = new TokenPool(500);

            assertEquals(500, customPool.getMaxSize());
            assertEquals(TokenPool.DEFAULT_MAX_STRING_LENGTH, customPool.getMaxStringLength());
        }

        @Test
        @DisplayName("雙參數建構子應使用指定值")
        void twoParamConstructor_shouldUseSpecifiedValues() {
            TokenPool customPool = new TokenPool(500, 100);

            assertEquals(500, customPool.getMaxSize());
            assertEquals(100, customPool.getMaxStringLength());
        }

        @Test
        @DisplayName("maxSize 為 0 應拋出 IllegalArgumentException")
        void constructor_withZeroMaxSize_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new TokenPool(0)
            );
            assertTrue(exception.getMessage().contains("maxSize"));
        }

        @Test
        @DisplayName("maxSize 為負數應拋出 IllegalArgumentException")
        void constructor_withNegativeMaxSize_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new TokenPool(-1)
            );
            assertTrue(exception.getMessage().contains("maxSize"));
        }

        @Test
        @DisplayName("maxStringLength 為 0 應拋出 IllegalArgumentException")
        void constructor_withZeroMaxStringLength_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new TokenPool(100, 0)
            );
            assertTrue(exception.getMessage().contains("maxStringLength"));
        }

        @Test
        @DisplayName("maxStringLength 為負數應拋出 IllegalArgumentException")
        void constructor_withNegativeMaxStringLength_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new TokenPool(100, -1)
            );
            assertTrue(exception.getMessage().contains("maxStringLength"));
        }
    }

    @Nested
    @DisplayName("intern() 方法測試")
    class InternTests {

        @Test
        @DisplayName("null 輸入應回傳 null")
        void intern_withNull_shouldReturnNull() {
            assertNull(pool.intern(null));
        }

        @Test
        @DisplayName("空字串應正確 intern")
        void intern_withEmptyString_shouldWork() {
            String result = pool.intern("");
            assertEquals("", result);
            assertTrue(pool.contains(""));
        }

        @Test
        @DisplayName("相同字串應回傳同一實例")
        void intern_withSameString_shouldReturnSameInstance() {
            String s1 = new String("ERROR"); // 明確建立新實例
            String s2 = new String("ERROR"); // 另一個新實例

            // 確認它們不是同一實例
            assertNotSame(s1, s2);

            String interned1 = pool.intern(s1);
            String interned2 = pool.intern(s2);

            // intern 後應該是同一實例
            assertSame(interned1, interned2);
        }

        @Test
        @DisplayName("不同字串應回傳不同實例")
        void intern_withDifferentStrings_shouldReturnDifferentInstances() {
            String interned1 = pool.intern("ERROR");
            String interned2 = pool.intern("INFO");

            assertNotSame(interned1, interned2);
            assertEquals("ERROR", interned1);
            assertEquals("INFO", interned2);
        }

        @Test
        @DisplayName("超過最大字串長度的字串不應被 intern")
        void intern_withOverlyLongString_shouldNotBeInterned() {
            TokenPool smallPool = new TokenPool(100, 5);
            String longString = "123456"; // 超過 5 個字元

            String result = smallPool.intern(longString);

            assertEquals(longString, result);
            assertFalse(smallPool.contains(longString));
        }

        @Test
        @DisplayName("剛好達到最大字串長度的字串應被 intern")
        void intern_withExactMaxLengthString_shouldBeInterned() {
            TokenPool smallPool = new TokenPool(100, 5);
            String exactString = "12345"; // 剛好 5 個字元

            String result = smallPool.intern(exactString);

            assertEquals(exactString, result);
            assertTrue(smallPool.contains(exactString));
        }

        @Test
        @DisplayName("池滿時新字串不應被加入")
        void intern_whenPoolIsFull_shouldNotAddNewString() {
            TokenPool smallPool = new TokenPool(3, 256);

            smallPool.intern("one");
            smallPool.intern("two");
            smallPool.intern("three");

            assertTrue(smallPool.isFull());
            assertEquals(3, smallPool.size());

            // 嘗試加入第四個
            String result = smallPool.intern("four");

            assertEquals("four", result);
            assertFalse(smallPool.contains("four"));
            assertEquals(3, smallPool.size());
        }

        @Test
        @DisplayName("池滿時已存在的字串仍能命中")
        void intern_whenPoolIsFull_existingStringShouldStillHit() {
            TokenPool smallPool = new TokenPool(3, 256);

            String original = smallPool.intern("one");
            smallPool.intern("two");
            smallPool.intern("three");

            assertTrue(smallPool.isFull());

            // 再次 intern 已存在的字串
            String result = smallPool.intern("one");

            assertSame(original, result);
        }

        @Test
        @DisplayName("應正確處理 Unicode 字元")
        void intern_withUnicodeCharacters_shouldWork() {
            String unicode = "日誌訊息";
            String result = pool.intern(unicode);

            assertEquals(unicode, result);
            assertTrue(pool.contains(unicode));

            // 再次 intern
            String result2 = pool.intern(new String("日誌訊息"));
            assertSame(result, result2);
        }

        @Test
        @DisplayName("應正確處理特殊字元")
        void intern_withSpecialCharacters_shouldWork() {
            String special = "line with\ttab and\nnewline";
            String result = pool.intern(special);

            assertEquals(special, result);
            assertTrue(pool.contains(special));
        }
    }

    @Nested
    @DisplayName("contains() 方法測試")
    class ContainsTests {

        @Test
        @DisplayName("null 應回傳 false")
        void contains_withNull_shouldReturnFalse() {
            assertFalse(pool.contains(null));
        }

        @Test
        @DisplayName("未 intern 的字串應回傳 false")
        void contains_withUnInternedString_shouldReturnFalse() {
            assertFalse(pool.contains("unknown"));
        }

        @Test
        @DisplayName("已 intern 的字串應回傳 true")
        void contains_withInternedString_shouldReturnTrue() {
            pool.intern("test");
            assertTrue(pool.contains("test"));
        }
    }

    @Nested
    @DisplayName("size() 和容量測試")
    class SizeAndCapacityTests {

        @Test
        @DisplayName("新建池應為空")
        void newPool_shouldBeEmpty() {
            assertTrue(pool.isEmpty());
            assertEquals(0, pool.size());
        }

        @Test
        @DisplayName("intern 後大小應增加")
        void intern_shouldIncreaseSize() {
            pool.intern("one");
            assertEquals(1, pool.size());

            pool.intern("two");
            assertEquals(2, pool.size());
        }

        @Test
        @DisplayName("重複 intern 相同字串不應增加大小")
        void intern_sameString_shouldNotIncreaseSize() {
            pool.intern("one");
            pool.intern("one");
            pool.intern("one");

            assertEquals(1, pool.size());
        }

        @Test
        @DisplayName("isFull 應正確判斷池容量")
        void isFull_shouldCorrectlyIndicateCapacity() {
            TokenPool smallPool = new TokenPool(2, 256);

            assertFalse(smallPool.isFull());

            smallPool.intern("one");
            assertFalse(smallPool.isFull());

            smallPool.intern("two");
            assertTrue(smallPool.isFull());
        }
    }

    @Nested
    @DisplayName("clear() 方法測試")
    class ClearTests {

        @Test
        @DisplayName("clear 應清空池")
        void clear_shouldEmptyThePool() {
            pool.intern("one");
            pool.intern("two");
            pool.intern("three");

            assertEquals(3, pool.size());

            pool.clear();

            assertEquals(0, pool.size());
            assertTrue(pool.isEmpty());
            assertFalse(pool.contains("one"));
        }

        @Test
        @DisplayName("clear 後應可重新 intern")
        void afterClear_shouldAllowNewInterns() {
            pool.intern("old");
            pool.clear();
            pool.intern("new");

            assertEquals(1, pool.size());
            assertTrue(pool.contains("new"));
            assertFalse(pool.contains("old"));
        }
    }

    @Nested
    @DisplayName("統計資訊測試")
    class StatsTests {

        @Test
        @DisplayName("新建池的統計資訊應為零")
        void newPool_statsShouldBeZero() {
            TokenPool.Stats stats = pool.getStats();

            assertEquals(0, stats.size());
            assertEquals(0, stats.hitCount());
            assertEquals(0, stats.missCount());
            assertEquals(0, stats.totalRequests());
            assertEquals(0.0, stats.hitRate(), 0.001);
        }

        @Test
        @DisplayName("miss 應正確計數")
        void missCount_shouldBeTracked() {
            pool.intern("one");
            pool.intern("two");

            TokenPool.Stats stats = pool.getStats();

            assertEquals(2, stats.missCount());
            assertEquals(0, stats.hitCount());
        }

        @Test
        @DisplayName("hit 應正確計數")
        void hitCount_shouldBeTracked() {
            pool.intern("test");
            pool.intern("test");
            pool.intern("test");

            TokenPool.Stats stats = pool.getStats();

            assertEquals(1, stats.missCount()); // 第一次是 miss
            assertEquals(2, stats.hitCount());  // 後兩次是 hit
        }

        @Test
        @DisplayName("hitRate 應正確計算")
        void hitRate_shouldBeCalculatedCorrectly() {
            pool.intern("test");
            pool.intern("test");
            pool.intern("test");
            pool.intern("test");

            TokenPool.Stats stats = pool.getStats();

            // 1 miss + 3 hits = 4 total, hitRate = 3/4 = 0.75
            assertEquals(4, stats.totalRequests());
            assertEquals(0.75, stats.hitRate(), 0.001);
        }

        @Test
        @DisplayName("超過長度限制的字串應計為 miss")
        void overLengthString_shouldCountAsMiss() {
            TokenPool smallPool = new TokenPool(100, 5);
            smallPool.intern("123456"); // 太長

            TokenPool.Stats stats = smallPool.getStats();

            assertEquals(1, stats.missCount());
            assertEquals(0, stats.hitCount());
        }

        @Test
        @DisplayName("池滿時新字串應計為 miss")
        void poolFull_newStringShouldCountAsMiss() {
            TokenPool smallPool = new TokenPool(1, 256);
            smallPool.intern("one");
            smallPool.intern("two"); // 池已滿

            TokenPool.Stats stats = smallPool.getStats();

            assertEquals(2, stats.missCount());
        }

        @Test
        @DisplayName("resetStats 應重置計數器")
        void resetStats_shouldResetCounters() {
            pool.intern("test");
            pool.intern("test");

            pool.resetStats();
            TokenPool.Stats stats = pool.getStats();

            assertEquals(0, stats.hitCount());
            assertEquals(0, stats.missCount());
            assertEquals(1, stats.size()); // 池中的字串不受影響
        }

        @Test
        @DisplayName("utilizationRate 應正確計算")
        void utilizationRate_shouldBeCalculatedCorrectly() {
            TokenPool smallPool = new TokenPool(4, 256);

            smallPool.intern("one");
            smallPool.intern("two");

            TokenPool.Stats stats = smallPool.getStats();

            // 2 out of 4 = 0.5
            assertEquals(0.5, stats.utilizationRate(), 0.001);
        }

        @Test
        @DisplayName("Stats.toString 應包含正確資訊")
        void statsToString_shouldContainCorrectInfo() {
            pool.intern("test");
            pool.intern("test");

            TokenPool.Stats stats = pool.getStats();
            String str = stats.toString();

            assertTrue(str.contains("size=1"));
            assertTrue(str.contains("hitCount=1"));
            assertTrue(str.contains("missCount=1"));
        }
    }

    @Nested
    @DisplayName("toString() 方法測試")
    class ToStringTests {

        @Test
        @DisplayName("toString 應包含基本資訊")
        void toString_shouldContainBasicInfo() {
            TokenPool smallPool = new TokenPool(100, 50);
            smallPool.intern("test");

            String result = smallPool.toString();

            assertTrue(result.contains("TokenPool"));
            assertTrue(result.contains("1")); // size
            assertTrue(result.contains("100")); // maxSize
        }
    }

    @Nested
    @DisplayName("執行緒安全測試")
    class ThreadSafetyTests {

        @Test
        @DisplayName("多執行緒並發 intern 應安全")
        void concurrentIntern_shouldBeSafe() throws InterruptedException {
            TokenPool concurrentPool = new TokenPool(10000, 256);
            int threadCount = 10;
            int operationsPerThread = 1000;
            CountDownLatch latch = new CountDownLatch(threadCount);
            AtomicInteger successCount = new AtomicInteger(0);

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);

            for (int t = 0; t < threadCount; t++) {
                final int threadId = t;
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < operationsPerThread; i++) {
                            // 每個執行緒 intern 相同的字串集合
                            String str = "token_" + (i % 100);
                            String result = concurrentPool.intern(str);
                            if (result.equals(str)) {
                                successCount.incrementAndGet();
                            }
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            // 驗證所有操作都成功
            assertEquals(threadCount * operationsPerThread, successCount.get());

            // 驗證池中只有 100 個唯一字串
            assertEquals(100, concurrentPool.size());
        }

        @Test
        @DisplayName("多執行緒 intern 相同字串應回傳同一實例")
        void concurrentIntern_sameString_shouldReturnSameInstance() throws InterruptedException {
            TokenPool concurrentPool = new TokenPool();
            int threadCount = 10;
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount);
            List<String> results = new ArrayList<>();

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);

            for (int t = 0; t < threadCount; t++) {
                executor.submit(() -> {
                    try {
                        startLatch.await(); // 等待所有執行緒就緒
                        String result = concurrentPool.intern(new String("SHARED"));
                        synchronized (results) {
                            results.add(result);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown(); // 同時開始
            endLatch.await(10, TimeUnit.SECONDS);
            executor.shutdown();

            // 驗證所有結果都是同一實例
            assertEquals(threadCount, results.size());
            String first = results.get(0);
            for (String result : results) {
                assertSame(first, result);
            }
        }
    }

    @Nested
    @DisplayName("整合情境測試")
    class IntegrationScenarioTests {

        @Test
        @DisplayName("日誌 token 場景：常見關鍵字的高命中率")
        void scenario_logTokensWithHighHitRate() {
            TokenPool logPool = new TokenPool(1000, 256);

            // 模擬日誌中常見的 token
            String[] commonTokens = {"ERROR", "INFO", "WARN", "DEBUG", "at", "com", "java", "lang"};

            // 模擬解析 1000 條日誌
            for (int i = 0; i < 1000; i++) {
                for (String token : commonTokens) {
                    logPool.intern(token);
                }
            }

            TokenPool.Stats stats = logPool.getStats();

            // 應該只有 8 個唯一字串
            assertEquals(8, stats.size());

            // 高命中率
            assertTrue(stats.hitRate() > 0.99);
        }

        @Test
        @DisplayName("混合 token 場景：常見 token 和動態值")
        void scenario_mixedTokens() {
            TokenPool mixedPool = new TokenPool(100, 256);

            // 模擬日誌中的混合 token
            for (int i = 0; i < 100; i++) {
                // 常見 token
                mixedPool.intern("ERROR");
                mixedPool.intern("User");
                mixedPool.intern("logged");
                mixedPool.intern("in");

                // 動態值（如用戶 ID）- 可能會很多不同的值
                mixedPool.intern("user_" + (i % 20)); // 20 個不同的用戶
            }

            TokenPool.Stats stats = mixedPool.getStats();

            // 應該有 4 個常見 token + 20 個用戶 ID = 24 個
            assertEquals(24, stats.size());
        }

        @Test
        @DisplayName("容量限制場景：避免記憶體無限增長")
        void scenario_capacityLimit() {
            TokenPool limitedPool = new TokenPool(50, 256);

            // 嘗試加入超過容量的字串
            for (int i = 0; i < 100; i++) {
                limitedPool.intern("unique_" + i);
            }

            // 應該限制在 50 個
            assertEquals(50, limitedPool.size());
            assertTrue(limitedPool.isFull());
        }
    }
}
