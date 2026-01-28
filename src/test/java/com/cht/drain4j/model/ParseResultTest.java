package com.cht.drain4j.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ParseResult 單元測試
 */
class ParseResultTest {

    @Test
    @DisplayName("應該能夠建立完整的 ParseResult")
    void shouldCreateParseResultWithAllFields() {
        List<String> params = List.of("192.168.1.1", "8080");
        
        ParseResult result = new ParseResult(
                1L,
                "Connection from <IP> on port <NUM>",
                "Connection from <IP> on port <NUM>",
                params,
                0.85,
                "v1",
                false
        );
        
        assertEquals(1L, result.clusterId());
        assertEquals("Connection from <IP> on port <NUM>", result.template());
        assertEquals("Connection from <IP> on port <NUM>", result.maskedLine());
        assertEquals(params, result.parameters());
        assertEquals(0.85, result.similarity(), 0.001);
        assertEquals("v1", result.maskVersion());
        assertFalse(result.isNewCluster());
    }

    @Test
    @DisplayName("newCluster() 應該建立新叢集結果")
    void newClusterShouldCreateNewClusterResult() {
        ParseResult result = ParseResult.newCluster(
                1L,
                "User logged in from <IP>",
                "User logged in from <IP>",
                "v1"
        );
        
        assertEquals(1L, result.clusterId());
        assertEquals("User logged in from <IP>", result.template());
        assertEquals("User logged in from <IP>", result.maskedLine());
        assertTrue(result.parameters().isEmpty());
        assertEquals(1.0, result.similarity(), 0.001);
        assertEquals("v1", result.maskVersion());
        assertTrue(result.isNewCluster());
    }

    @Test
    @DisplayName("matched() 應該建立匹配結果")
    void matchedShouldCreateMatchedResult() {
        ParseResult result = ParseResult.matched(
                2L,
                "Connection from <*> on port <*>",
                "Connection from <IP> on port <NUM>",
                0.75,
                "v2"
        );
        
        assertEquals(2L, result.clusterId());
        assertEquals("Connection from <*> on port <*>", result.template());
        assertEquals("Connection from <IP> on port <NUM>", result.maskedLine());
        assertTrue(result.parameters().isEmpty());
        assertEquals(0.75, result.similarity(), 0.001);
        assertEquals("v2", result.maskVersion());
        assertFalse(result.isNewCluster());
    }

    @Test
    @DisplayName("matchedWithParameters() 應該建立含參數的匹配結果")
    void matchedWithParametersShouldIncludeParameters() {
        List<String> params = List.of("admin", "10.0.0.1");
        
        ParseResult result = ParseResult.matchedWithParameters(
                3L,
                "User <*> logged in from <*>",
                "User admin logged in from <IP>",
                params,
                0.9,
                "v1"
        );
        
        assertEquals(3L, result.clusterId());
        assertEquals(params, result.parameters());
        assertEquals(0.9, result.similarity(), 0.001);
        assertFalse(result.isNewCluster());
    }

    @Test
    @DisplayName("parameters 應該是不可變的")
    void parametersShouldBeImmutable() {
        List<String> originalParams = List.of("param1", "param2");
        ParseResult result = ParseResult.matchedWithParameters(
                1L,
                "template",
                "masked",
                originalParams,
                0.8,
                "v1"
        );
        
        assertThrows(UnsupportedOperationException.class, () -> {
            result.parameters().add("newParam");
        });
    }

    @Test
    @DisplayName("當 template 為 null 時應該拋出例外")
    void shouldThrowExceptionWhenTemplateIsNull() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ParseResult(1L, null, "masked", List.of(), 0.5, "v1", false)
        );
        assertEquals("template cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("當 maskedLine 為 null 時應該拋出例外")
    void shouldThrowExceptionWhenMaskedLineIsNull() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ParseResult(1L, "template", null, List.of(), 0.5, "v1", false)
        );
        assertEquals("maskedLine cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("當 parameters 為 null 時應該拋出例外")
    void shouldThrowExceptionWhenParametersIsNull() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ParseResult(1L, "template", "masked", null, 0.5, "v1", false)
        );
        assertEquals("parameters cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("當 maskVersion 為 null 時應該拋出例外")
    void shouldThrowExceptionWhenMaskVersionIsNull() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ParseResult(1L, "template", "masked", List.of(), 0.5, null, false)
        );
        assertEquals("maskVersion cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("當 similarity 小於 0 時應該拋出例外")
    void shouldThrowExceptionWhenSimilarityBelowZero() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ParseResult(1L, "template", "masked", List.of(), -0.1, "v1", false)
        );
        assertEquals("similarity must be between 0.0 and 1.0", exception.getMessage());
    }

    @Test
    @DisplayName("當 similarity 大於 1 時應該拋出例外")
    void shouldThrowExceptionWhenSimilarityAboveOne() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ParseResult(1L, "template", "masked", List.of(), 1.1, "v1", false)
        );
        assertEquals("similarity must be between 0.0 and 1.0", exception.getMessage());
    }

    @Test
    @DisplayName("similarity 邊界值 0.0 和 1.0 應該有效")
    void similarityBoundaryValuesShouldBeValid() {
        assertDoesNotThrow(() -> 
                new ParseResult(1L, "template", "masked", List.of(), 0.0, "v1", false));
        assertDoesNotThrow(() -> 
                new ParseResult(1L, "template", "masked", List.of(), 1.0, "v1", true));
    }

    @Test
    @DisplayName("record 應該正確實作 equals 和 hashCode")
    void shouldImplementEqualsAndHashCode() {
        ParseResult result1 = ParseResult.newCluster(1L, "template", "masked", "v1");
        ParseResult result2 = ParseResult.newCluster(1L, "template", "masked", "v1");
        ParseResult result3 = ParseResult.newCluster(2L, "template", "masked", "v1");
        
        assertEquals(result1, result2);
        assertEquals(result1.hashCode(), result2.hashCode());
        assertNotEquals(result1, result3);
    }

    @Test
    @DisplayName("record 應該有合理的 toString 輸出")
    void shouldHaveReasonableToString() {
        ParseResult result = ParseResult.newCluster(1L, "template", "masked", "v1");
        String str = result.toString();
        
        assertTrue(str.contains("clusterId=1"));
        assertTrue(str.contains("template=template"));
        assertTrue(str.contains("maskedLine=masked"));
        assertTrue(str.contains("maskVersion=v1"));
        assertTrue(str.contains("isNewCluster=true"));
    }
}
