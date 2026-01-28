package com.cht.drain4j.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MaskConfig 單元測試
 */
class MaskConfigTest {

    @Nested
    @DisplayName("建構子驗證測試")
    class ValidationTests {

        @Test
        @DisplayName("version 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenVersionIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskConfig(null, "<", ">", List.of())
            );
            assertEquals("version must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("version 為空字串時應該拋出 IllegalArgumentException")
        void shouldThrowWhenVersionIsEmpty() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskConfig("", "<", ">", List.of())
            );
            assertEquals("version must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("version 為空白字串時應該拋出 IllegalArgumentException")
        void shouldThrowWhenVersionIsBlank() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskConfig("   ", "<", ">", List.of())
            );
            assertEquals("version must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("prefix 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenPrefixIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskConfig("1.0", null, ">", List.of())
            );
            assertEquals("prefix must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("suffix 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenSuffixIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskConfig("1.0", "<", null, List.of())
            );
            assertEquals("suffix must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("rules 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenRulesIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskConfig("1.0", "<", ">", null)
            );
            assertEquals("rules must not be null", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("有效參數測試")
    class ValidParametersTests {

        @Test
        @DisplayName("有效參數應該能建立實例")
        void shouldCreateInstanceWithValidParameters() {
            List<MaskRule> rules = List.of(
                new MaskRule("<IP>", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                new MaskRule("<NUM>", "\\d+")
            );
            
            MaskConfig config = new MaskConfig("1.0", "<", ">", rules);
            
            assertEquals("1.0", config.version());
            assertEquals("<", config.prefix());
            assertEquals(">", config.suffix());
            assertEquals(2, config.rules().size());
        }

        @Test
        @DisplayName("空字串的 prefix 和 suffix 應該是允許的")
        void shouldAllowEmptyPrefixAndSuffix() {
            MaskConfig config = new MaskConfig("1.0", "", "", List.of());
            
            assertEquals("", config.prefix());
            assertEquals("", config.suffix());
        }

        @Test
        @DisplayName("空的 rules 列表應該是允許的")
        void shouldAllowEmptyRules() {
            MaskConfig config = new MaskConfig("1.0", "<", ">", List.of());
            
            assertTrue(config.rules().isEmpty());
        }
    }

    @Nested
    @DisplayName("防禦性複製測試")
    class DefensiveCopyTests {

        @Test
        @DisplayName("建構子應該對 rules 進行防禦性複製")
        void shouldDefensivelyCopyRules() {
            ArrayList<MaskRule> mutableRules = new ArrayList<>();
            mutableRules.add(new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+"));
            
            MaskConfig config = new MaskConfig("1.0", "<", ">", mutableRules);
            
            // 修改原始列表
            mutableRules.add(new MaskRule("<NUM>", "\\d+"));
            
            // config 中的 rules 應該不受影響
            assertEquals(1, config.rules().size());
        }

        @Test
        @DisplayName("rules() 返回的列表應該是不可變的")
        void rulesListShouldBeImmutable() {
            MaskConfig config = new MaskConfig("1.0", "<", ">", 
                List.of(new MaskRule("<IP>", "\\d+")));
            
            List<MaskRule> rules = config.rules();
            
            assertThrows(UnsupportedOperationException.class, 
                () -> rules.add(new MaskRule("<NUM>", "\\d+")));
        }
    }

    @Nested
    @DisplayName("empty() 靜態方法測試")
    class EmptyMethodTests {

        @Test
        @DisplayName("empty() 應該建立使用預設值的空設定")
        void emptyShouldCreateConfigWithDefaults() {
            MaskConfig config = MaskConfig.empty();
            
            assertEquals("1.0", config.version());
            assertEquals("<", config.prefix());
            assertEquals(">", config.suffix());
            assertTrue(config.rules().isEmpty());
        }

        @Test
        @DisplayName("empty() 應該使用預設前綴")
        void emptyShouldUseDefaultPrefix() {
            MaskConfig config = MaskConfig.empty();
            
            assertEquals(MaskConfig.DEFAULT_PREFIX, config.prefix());
        }

        @Test
        @DisplayName("empty() 應該使用預設後綴")
        void emptyShouldUseDefaultSuffix() {
            MaskConfig config = MaskConfig.empty();
            
            assertEquals(MaskConfig.DEFAULT_SUFFIX, config.suffix());
        }
    }

    @Nested
    @DisplayName("預設常數測試")
    class DefaultConstantsTests {

        @Test
        @DisplayName("DEFAULT_PREFIX 應該是 '<'")
        void defaultPrefixShouldBeLessThan() {
            assertEquals("<", MaskConfig.DEFAULT_PREFIX);
        }

        @Test
        @DisplayName("DEFAULT_SUFFIX 應該是 '>'")
        void defaultSuffixShouldBeGreaterThan() {
            assertEquals(">", MaskConfig.DEFAULT_SUFFIX);
        }
    }

    @Nested
    @DisplayName("Builder 測試")
    class BuilderTests {

        @Test
        @DisplayName("Builder 應該能建立具有自訂值的設定")
        void builderShouldCreateConfigWithCustomValues() {
            List<MaskRule> rules = List.of(new MaskRule("<IP>", "\\d+"));
            
            MaskConfig config = MaskConfig.builder()
                .version("2.0")
                .prefix("[")
                .suffix("]")
                .rules(rules)
                .build();
            
            assertEquals("2.0", config.version());
            assertEquals("[", config.prefix());
            assertEquals("]", config.suffix());
            assertEquals(1, config.rules().size());
        }

        @Test
        @DisplayName("Builder 應該有預設值")
        void builderShouldHaveDefaults() {
            MaskConfig config = MaskConfig.builder().build();
            
            assertEquals("1.0", config.version());
            assertEquals("<", config.prefix());
            assertEquals(">", config.suffix());
            assertTrue(config.rules().isEmpty());
        }
    }

    @Nested
    @DisplayName("Record 功能測試")
    class RecordFeatureTests {

        @Test
        @DisplayName("equals() 應該正確比較兩個相同設定")
        void equalsShouldWorkCorrectly() {
            List<MaskRule> rules = List.of(new MaskRule("<IP>", "\\d+"));
            MaskConfig config1 = new MaskConfig("1.0", "<", ">", rules);
            MaskConfig config2 = new MaskConfig("1.0", "<", ">", rules);

            assertEquals(config1, config2);
        }

        @Test
        @DisplayName("equals() 應該正確區分不同設定")
        void equalsShouldDistinguishDifferentConfigs() {
            MaskConfig config1 = new MaskConfig("1.0", "<", ">", List.of());
            MaskConfig config2 = new MaskConfig("2.0", "<", ">", List.of());

            assertNotEquals(config1, config2);
        }

        @Test
        @DisplayName("hashCode() 應該對相同設定產生相同值")
        void hashCodeShouldBeConsistent() {
            List<MaskRule> rules = List.of(new MaskRule("<IP>", "\\d+"));
            MaskConfig config1 = new MaskConfig("1.0", "<", ">", rules);
            MaskConfig config2 = new MaskConfig("1.0", "<", ">", rules);

            assertEquals(config1.hashCode(), config2.hashCode());
        }

        @Test
        @DisplayName("toString() 應該包含所有欄位")
        void toStringShouldContainAllFields() {
            MaskConfig config = new MaskConfig("1.0", "<", ">", List.of());
            String str = config.toString();

            assertTrue(str.contains("version"));
            assertTrue(str.contains("1.0"));
            assertTrue(str.contains("prefix"));
            assertTrue(str.contains("suffix"));
            assertTrue(str.contains("rules"));
        }
    }
}
