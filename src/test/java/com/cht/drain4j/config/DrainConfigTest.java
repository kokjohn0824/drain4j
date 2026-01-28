package com.cht.drain4j.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DrainConfig 單元測試
 */
class DrainConfigTest {

    @Nested
    @DisplayName("defaults() 方法測試")
    class DefaultsTests {

        @Test
        @DisplayName("應該回傳具有預設值的設定")
        void shouldReturnDefaultConfig() {
            DrainConfig config = DrainConfig.defaults();

            assertEquals(DrainConfig.DEFAULT_MAX_DEPTH, config.maxDepth());
            assertEquals(DrainConfig.DEFAULT_MAX_CHILDREN, config.maxChildren());
            assertEquals(DrainConfig.DEFAULT_SIMILARITY_THRESHOLD, config.similarityThreshold());
            assertEquals(DrainConfig.DEFAULT_MAX_CLUSTERS, config.maxClusters());
            assertTrue(config.parameterizeDirect());
        }

        @Test
        @DisplayName("預設值應該符合建議值")
        void defaultsShouldMatchRecommendedValues() {
            assertEquals(4, DrainConfig.DEFAULT_MAX_DEPTH);
            assertEquals(100, DrainConfig.DEFAULT_MAX_CHILDREN);
            assertEquals(0.4, DrainConfig.DEFAULT_SIMILARITY_THRESHOLD);
            assertEquals(0, DrainConfig.DEFAULT_MAX_CLUSTERS);
            assertTrue(DrainConfig.DEFAULT_PARAMETERIZE_DIRECT);
        }
    }

    @Nested
    @DisplayName("參數驗證測試")
    class ValidationTests {

        @Test
        @DisplayName("maxDepth < 2 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaxDepthLessThan2() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(1, 100, 0.4, 0, true)
            );
            assertEquals("maxDepth must be >= 2", exception.getMessage());
        }

        @Test
        @DisplayName("maxDepth = 1 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaxDepthEquals1() {
            assertThrows(
                IllegalArgumentException.class,
                () -> DrainConfig.builder().maxDepth(1).build()
            );
        }

        @Test
        @DisplayName("maxDepth = 0 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaxDepthEquals0() {
            assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(0, 100, 0.4, 0, true)
            );
        }

        @Test
        @DisplayName("maxDepth 為負數時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaxDepthIsNegative() {
            assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(-1, 100, 0.4, 0, true)
            );
        }

        @Test
        @DisplayName("maxChildren < 1 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaxChildrenLessThan1() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(4, 0, 0.4, 0, true)
            );
            assertEquals("maxChildren must be >= 1", exception.getMessage());
        }

        @Test
        @DisplayName("maxChildren 為負數時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaxChildrenIsNegative() {
            assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(4, -1, 0.4, 0, true)
            );
        }

        @Test
        @DisplayName("similarityThreshold < 0 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenSimilarityThresholdLessThan0() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(4, 100, -0.1, 0, true)
            );
            assertEquals("similarityThreshold must be between 0 and 1", exception.getMessage());
        }

        @Test
        @DisplayName("similarityThreshold > 1 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenSimilarityThresholdGreaterThan1() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(4, 100, 1.1, 0, true)
            );
            assertEquals("similarityThreshold must be between 0 and 1", exception.getMessage());
        }

        @Test
        @DisplayName("maxClusters 為負數時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaxClustersIsNegative() {
            assertThrows(
                IllegalArgumentException.class,
                () -> new DrainConfig(4, 100, 0.4, -1, true)
            );
        }
    }

    @Nested
    @DisplayName("有效參數測試")
    class ValidParametersTests {

        @Test
        @DisplayName("邊界值 maxDepth = 2 應該是有效的")
        void shouldAcceptMinValidMaxDepth() {
            DrainConfig config = new DrainConfig(2, 100, 0.4, 0, true);
            assertEquals(2, config.maxDepth());
        }

        @Test
        @DisplayName("邊界值 maxChildren = 1 應該是有效的")
        void shouldAcceptMinValidMaxChildren() {
            DrainConfig config = new DrainConfig(4, 1, 0.4, 0, true);
            assertEquals(1, config.maxChildren());
        }

        @Test
        @DisplayName("邊界值 similarityThreshold = 0 應該是有效的")
        void shouldAcceptMinValidSimilarityThreshold() {
            DrainConfig config = new DrainConfig(4, 100, 0.0, 0, true);
            assertEquals(0.0, config.similarityThreshold());
        }

        @Test
        @DisplayName("邊界值 similarityThreshold = 1 應該是有效的")
        void shouldAcceptMaxValidSimilarityThreshold() {
            DrainConfig config = new DrainConfig(4, 100, 1.0, 0, true);
            assertEquals(1.0, config.similarityThreshold());
        }

        @Test
        @DisplayName("maxClusters = 0 (無限制) 應該是有效的")
        void shouldAcceptZeroMaxClusters() {
            DrainConfig config = new DrainConfig(4, 100, 0.4, 0, true);
            assertEquals(0, config.maxClusters());
        }

        @Test
        @DisplayName("parameterizeDirect = false 應該是有效的")
        void shouldAcceptParameterizeDirectFalse() {
            DrainConfig config = new DrainConfig(4, 100, 0.4, 0, false);
            assertFalse(config.parameterizeDirect());
        }
    }

    @Nested
    @DisplayName("Builder 測試")
    class BuilderTests {

        @Test
        @DisplayName("Builder 應該使用預設值")
        void builderShouldUseDefaultValues() {
            DrainConfig config = DrainConfig.builder().build();

            assertEquals(DrainConfig.DEFAULT_MAX_DEPTH, config.maxDepth());
            assertEquals(DrainConfig.DEFAULT_MAX_CHILDREN, config.maxChildren());
            assertEquals(DrainConfig.DEFAULT_SIMILARITY_THRESHOLD, config.similarityThreshold());
            assertEquals(DrainConfig.DEFAULT_MAX_CLUSTERS, config.maxClusters());
            assertTrue(config.parameterizeDirect());
        }

        @Test
        @DisplayName("Builder 應該能設定所有參數")
        void builderShouldAllowSettingAllParameters() {
            DrainConfig config = DrainConfig.builder()
                .maxDepth(6)
                .maxChildren(200)
                .similarityThreshold(0.5)
                .maxClusters(1000)
                .parameterizeDirect(false)
                .build();

            assertEquals(6, config.maxDepth());
            assertEquals(200, config.maxChildren());
            assertEquals(0.5, config.similarityThreshold());
            assertEquals(1000, config.maxClusters());
            assertFalse(config.parameterizeDirect());
        }

        @Test
        @DisplayName("Builder 應該能部分覆寫預設值")
        void builderShouldAllowPartialOverride() {
            DrainConfig config = DrainConfig.builder()
                .similarityThreshold(0.6)
                .build();

            assertEquals(DrainConfig.DEFAULT_MAX_DEPTH, config.maxDepth());
            assertEquals(DrainConfig.DEFAULT_MAX_CHILDREN, config.maxChildren());
            assertEquals(0.6, config.similarityThreshold());
            assertEquals(DrainConfig.DEFAULT_MAX_CLUSTERS, config.maxClusters());
            assertTrue(config.parameterizeDirect());
        }

        @Test
        @DisplayName("Builder 應該驗證參數")
        void builderShouldValidateParameters() {
            assertThrows(
                IllegalArgumentException.class,
                () -> DrainConfig.builder()
                    .maxDepth(1)
                    .build()
            );
        }
    }

    @Nested
    @DisplayName("Record 功能測試")
    class RecordFeatureTests {

        @Test
        @DisplayName("equals() 應該正確比較兩個相同設定")
        void equalsShouldWorkCorrectly() {
            DrainConfig config1 = new DrainConfig(4, 100, 0.4, 0, true);
            DrainConfig config2 = new DrainConfig(4, 100, 0.4, 0, true);

            assertEquals(config1, config2);
        }

        @Test
        @DisplayName("hashCode() 應該對相同設定產生相同值")
        void hashCodeShouldBeConsistent() {
            DrainConfig config1 = new DrainConfig(4, 100, 0.4, 0, true);
            DrainConfig config2 = new DrainConfig(4, 100, 0.4, 0, true);

            assertEquals(config1.hashCode(), config2.hashCode());
        }

        @Test
        @DisplayName("toString() 應該包含所有參數")
        void toStringShouldContainAllParameters() {
            DrainConfig config = DrainConfig.defaults();
            String str = config.toString();

            assertTrue(str.contains("maxDepth"));
            assertTrue(str.contains("maxChildren"));
            assertTrue(str.contains("similarityThreshold"));
            assertTrue(str.contains("maxClusters"));
            assertTrue(str.contains("parameterizeDirect"));
        }
    }
}
