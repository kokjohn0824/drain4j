package com.cht.drain4j.bench;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TemplateSimilarity 類別的單元測試。
 * <p>
 * 涵蓋 Jaccard 相似度、Levenshtein 編輯距離、模板集合相似度和萬用字元處理等功能。
 * </p>
 */
@DisplayName("TemplateSimilarity 測試")
class TemplateSimilarityTest {

    private static final double DELTA = 0.0001;

    // ========== Jaccard 相似度測試 ==========

    @Nested
    @DisplayName("Jaccard 相似度測試")
    class JaccardSimilarityTests {

        @Test
        @DisplayName("相同模板應返回 1.0")
        void identicalTemplates_shouldReturnOne() {
            String template = "User <*> logged in from <*>";
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity(template, template), DELTA);
        }

        @Test
        @DisplayName("完全不同的模板應返回 0.0")
        void completelyDifferentTemplates_shouldReturnZero() {
            String template1 = "aaa bbb ccc";
            String template2 = "xxx yyy zzz";
            assertEquals(0.0, TemplateSimilarity.jaccardSimilarity(template1, template2), DELTA);
        }

        @Test
        @DisplayName("空模板比較應正確處理")
        void emptyTemplates_shouldHandleCorrectly() {
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity("", ""), DELTA);
            assertEquals(0.0, TemplateSimilarity.jaccardSimilarity("", "hello"), DELTA);
            assertEquals(0.0, TemplateSimilarity.jaccardSimilarity("hello", ""), DELTA);
        }

        @Test
        @DisplayName("部分重疊的模板應返回正確的相似度")
        void partialOverlap_shouldReturnCorrectSimilarity() {
            // "User logged in" 與 "User logged out"
            // 交集: {User, logged} = 2
            // 聯集: {User, logged, in, out} = 4
            // 相似度 = 2/4 = 0.5
            String template1 = "User logged in";
            String template2 = "User logged out";
            assertEquals(0.5, TemplateSimilarity.jaccardSimilarity(template1, template2), DELTA);
        }

        @Test
        @DisplayName("不同萬用字元格式應被視為相同")
        void differentWildcardFormats_shouldBeTreatedAsEqual() {
            String template1 = "User <*> logged in";
            String template2 = "User <NUM> logged in";
            // 萬用字元被正規化後相同
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity(template1, template2), DELTA);
        }

        @Test
        @DisplayName("null 參數應拋出 IllegalArgumentException")
        void nullParameter_shouldThrowException() {
            assertThrows(IllegalArgumentException.class, 
                () -> TemplateSimilarity.jaccardSimilarity(null, "test"));
            assertThrows(IllegalArgumentException.class, 
                () -> TemplateSimilarity.jaccardSimilarity("test", null));
        }

        @Test
        @DisplayName("基於列表的 Jaccard 相似度計算")
        void listBasedJaccard_shouldCalculateCorrectly() {
            List<String> tokens1 = Arrays.asList("User", "<*>", "logged", "in");
            List<String> tokens2 = Arrays.asList("User", "<*>", "logged", "out");
            // 交集: {User, <*>, logged} = 3
            // 聯集: {User, <*>, logged, in, out} = 5
            // 相似度 = 3/5 = 0.6
            assertEquals(0.6, TemplateSimilarity.jaccardSimilarity(tokens1, tokens2), DELTA);
        }

        @Test
        @DisplayName("重複 token 應正確計算（多重集語意）")
        void duplicateTokens_shouldUseMultisetSemantics() {
            List<String> tokens1 = Arrays.asList("a", "a", "b");
            List<String> tokens2 = Arrays.asList("a", "b", "b");
            // 多重集：
            // tokens1: {a:2, b:1}
            // tokens2: {a:1, b:2}
            // 交集: min(2,1) + min(1,2) = 1 + 1 = 2
            // 聯集: max(2,1) + max(1,2) = 2 + 2 = 4
            // 相似度 = 2/4 = 0.5
            assertEquals(0.5, TemplateSimilarity.jaccardSimilarity(tokens1, tokens2), DELTA);
        }
    }

    @Nested
    @DisplayName("位置 Jaccard 相似度測試")
    class PositionalJaccardSimilarityTests {

        @Test
        @DisplayName("相同模板應返回 1.0")
        void identicalTemplates_shouldReturnOne() {
            String template = "User <*> logged in from <*>";
            assertEquals(1.0, TemplateSimilarity.positionalJaccardSimilarity(template, template), DELTA);
        }

        @Test
        @DisplayName("只有最後一個 token 不同")
        void lastTokenDifferent_shouldReturnCorrectSimilarity() {
            String template1 = "User logged in";
            String template2 = "User logged out";
            // 3 個位置，2 個匹配
            assertEquals(2.0 / 3.0, 
                TemplateSimilarity.positionalJaccardSimilarity(template1, template2), DELTA);
        }

        @Test
        @DisplayName("長度不同的模板應正確處理")
        void differentLengths_shouldHandleCorrectly() {
            String template1 = "a b c";
            String template2 = "a b c d e";
            // 最大長度 5，匹配 3 個位置
            assertEquals(3.0 / 5.0, 
                TemplateSimilarity.positionalJaccardSimilarity(template1, template2), DELTA);
        }
    }

    // ========== Levenshtein 編輯距離測試 ==========

    @Nested
    @DisplayName("Levenshtein 編輯距離測試")
    class LevenshteinDistanceTests {

        @Test
        @DisplayName("相同字串應返回 0")
        void identicalStrings_shouldReturnZero() {
            assertEquals(0, TemplateSimilarity.levenshteinDistance("hello", "hello"));
            assertEquals(0, TemplateSimilarity.levenshteinDistance("", ""));
        }

        @Test
        @DisplayName("空字串比較應返回另一字串的長度")
        void emptyString_shouldReturnOtherLength() {
            assertEquals(5, TemplateSimilarity.levenshteinDistance("", "hello"));
            assertEquals(5, TemplateSimilarity.levenshteinDistance("hello", ""));
        }

        @ParameterizedTest
        @CsvSource({
            "kitten, sitting, 3",      // 經典測試案例
            "saturday, sunday, 3",     // 另一經典案例
            "hello, hallo, 1",         // 單一替換
            "abc, abcd, 1",            // 單一插入
            "abcd, abc, 1",            // 單一刪除
            "ab, ba, 2",               // 兩次操作
            "a, b, 1",                 // 最小不同
            "abc, xyz, 3",             // 全部替換
        })
        @DisplayName("經典測試案例")
        void classicTestCases(String s1, String s2, int expectedDistance) {
            assertEquals(expectedDistance, TemplateSimilarity.levenshteinDistance(s1, s2));
        }

        @Test
        @DisplayName("對稱性：distance(a,b) == distance(b,a)")
        void symmetricProperty_shouldHold() {
            String s1 = "algorithm";
            String s2 = "altruistic";
            assertEquals(
                TemplateSimilarity.levenshteinDistance(s1, s2),
                TemplateSimilarity.levenshteinDistance(s2, s1)
            );
        }

        @Test
        @DisplayName("null 參數應拋出 IllegalArgumentException")
        void nullParameter_shouldThrowException() {
            assertThrows(IllegalArgumentException.class, 
                () -> TemplateSimilarity.levenshteinDistance(null, "test"));
            assertThrows(IllegalArgumentException.class, 
                () -> TemplateSimilarity.levenshteinDistance("test", null));
        }
    }

    @Nested
    @DisplayName("Token Levenshtein 編輯距離測試")
    class TokenLevenshteinDistanceTests {

        @Test
        @DisplayName("相同模板應返回 0")
        void identicalTemplates_shouldReturnZero() {
            String template = "User <*> logged in from <*>";
            assertEquals(0, TemplateSimilarity.tokenLevenshteinDistance(template, template));
        }

        @Test
        @DisplayName("單一 token 不同應返回 1")
        void singleTokenDifferent_shouldReturnOne() {
            String template1 = "User logged in";
            String template2 = "User logged out";
            assertEquals(1, TemplateSimilarity.tokenLevenshteinDistance(template1, template2));
        }

        @Test
        @DisplayName("萬用字元應被視為相同")
        void wildcardsShouldBeEqual() {
            String template1 = "User <*> logged in";
            String template2 = "User <NUM> logged in";
            assertEquals(0, TemplateSimilarity.tokenLevenshteinDistance(template1, template2));
        }

        @Test
        @DisplayName("新增 token 的編輯距離")
        void additionalToken_shouldIncreaseDistance() {
            String template1 = "a b c";
            String template2 = "a b c d";
            assertEquals(1, TemplateSimilarity.tokenLevenshteinDistance(template1, template2));
        }
    }

    @Nested
    @DisplayName("正規化 Levenshtein 相似度測試")
    class NormalizedLevenshteinSimilarityTests {

        @Test
        @DisplayName("相同字串應返回 1.0")
        void identicalStrings_shouldReturnOne() {
            assertEquals(1.0, 
                TemplateSimilarity.normalizedLevenshteinSimilarity("hello", "hello"), DELTA);
        }

        @Test
        @DisplayName("空字串比較應正確處理")
        void emptyStrings_shouldHandleCorrectly() {
            assertEquals(1.0, 
                TemplateSimilarity.normalizedLevenshteinSimilarity("", ""), DELTA);
            assertEquals(0.0, 
                TemplateSimilarity.normalizedLevenshteinSimilarity("", "hello"), DELTA);
        }

        @Test
        @DisplayName("相似度應在 0 到 1 之間")
        void similarity_shouldBeBetweenZeroAndOne() {
            double similarity = TemplateSimilarity.normalizedLevenshteinSimilarity("kitten", "sitting");
            assertTrue(similarity >= 0.0 && similarity <= 1.0);
            // distance = 3, maxLen = 7, similarity = 1 - 3/7 ≈ 0.571
            assertEquals(1.0 - 3.0 / 7.0, similarity, DELTA);
        }

        @Test
        @DisplayName("Token 正規化 Levenshtein 相似度")
        void tokenNormalizedSimilarity_shouldCalculateCorrectly() {
            String template1 = "User logged in successfully";
            String template2 = "User logged out successfully";
            // 4 tokens, 1 different, distance = 1
            // similarity = 1 - 1/4 = 0.75
            assertEquals(0.75, 
                TemplateSimilarity.normalizedTokenLevenshteinSimilarity(template1, template2), DELTA);
        }
    }

    // ========== 模板集合相似度測試 ==========

    @Nested
    @DisplayName("模板集合相似度測試")
    class TemplateCollectionSimilarityTests {

        @Test
        @DisplayName("相同集合應返回 1.0")
        void identicalSets_shouldReturnOne() {
            Set<String> templates = Set.of(
                "User <*> logged in",
                "Error: <*> not found"
            );
            assertEquals(1.0, 
                TemplateSimilarity.templateCollectionSimilarity(templates, templates), DELTA);
        }

        @Test
        @DisplayName("空集合比較應正確處理")
        void emptySets_shouldHandleCorrectly() {
            assertEquals(1.0, 
                TemplateSimilarity.templateCollectionSimilarity(Set.of(), Set.of()), DELTA);
            assertEquals(0.0, 
                TemplateSimilarity.templateCollectionSimilarity(Set.of(), Set.of("a")), DELTA);
            assertEquals(0.0, 
                TemplateSimilarity.templateCollectionSimilarity(Set.of("a"), Set.of()), DELTA);
        }

        @Test
        @DisplayName("完全不同的集合應返回較低相似度")
        void completelyDifferentSets_shouldReturnLowSimilarity() {
            Set<String> templates1 = Set.of("aaa bbb", "ccc ddd");
            Set<String> templates2 = Set.of("xxx yyy", "zzz www");
            double similarity = TemplateSimilarity.templateCollectionSimilarity(templates1, templates2);
            assertTrue(similarity < 0.1, "Similarity should be very low for completely different sets");
        }

        @Test
        @DisplayName("部分重疊的集合")
        void partialOverlap_shouldReturnMiddleSimilarity() {
            Set<String> templates1 = Set.of(
                "User <*> logged in",
                "Error in module <*>"
            );
            Set<String> templates2 = Set.of(
                "User <*> logged in",
                "Warning in module <*>"
            );
            double similarity = TemplateSimilarity.templateCollectionSimilarity(templates1, templates2);
            assertTrue(similarity > 0.5 && similarity < 1.0);
        }

        @Test
        @DisplayName("null 參數應拋出 IllegalArgumentException")
        void nullParameter_shouldThrowException() {
            assertThrows(IllegalArgumentException.class, 
                () -> TemplateSimilarity.templateCollectionSimilarity(null, Set.of()));
            assertThrows(IllegalArgumentException.class, 
                () -> TemplateSimilarity.templateCollectionSimilarity(Set.of(), null));
        }
    }

    @Nested
    @DisplayName("模板集合 Jaccard 相似度測試")
    class TemplateSetJaccardSimilarityTests {

        @Test
        @DisplayName("相同集合應返回 1.0")
        void identicalSets_shouldReturnOne() {
            Set<String> templates = Set.of("User <*> login", "Error <*>");
            assertEquals(1.0, 
                TemplateSimilarity.templateSetJaccardSimilarity(templates, templates), DELTA);
        }

        @Test
        @DisplayName("萬用字元正規化後應視為相同模板")
        void normalizedWildcards_shouldBeEqual() {
            Set<String> templates1 = Set.of("User <*> login");
            Set<String> templates2 = Set.of("User <NUM> login");
            assertEquals(1.0, 
                TemplateSimilarity.templateSetJaccardSimilarity(templates1, templates2), DELTA);
        }

        @Test
        @DisplayName("部分重疊的集合")
        void partialOverlap_shouldCalculateCorrectly() {
            Set<String> templates1 = Set.of("a", "b", "c");
            Set<String> templates2 = Set.of("a", "b", "d");
            // 交集: {a, b} = 2
            // 聯集: {a, b, c, d} = 4
            // Jaccard = 2/4 = 0.5
            assertEquals(0.5, 
                TemplateSimilarity.templateSetJaccardSimilarity(templates1, templates2), DELTA);
        }
    }

    @Nested
    @DisplayName("最佳匹配測試")
    class FindBestMatchesTests {

        @Test
        @DisplayName("應找到最相似的配對")
        void shouldFindBestMatches() {
            Set<String> templates1 = Set.of(
                "User login success",
                "File not found"
            );
            Set<String> templates2 = Set.of(
                "User login failed",
                "File deleted"
            );

            List<TemplateSimilarity.TemplateMatch> matches = 
                TemplateSimilarity.findBestMatches(templates1, templates2);

            assertEquals(2, matches.size());
            
            // 結果應按相似度降序排列
            for (int i = 0; i < matches.size() - 1; i++) {
                assertTrue(matches.get(i).similarity() >= matches.get(i + 1).similarity());
            }
        }

        @Test
        @DisplayName("空集合應返回空結果")
        void emptySets_shouldReturnEmptyList() {
            assertTrue(TemplateSimilarity.findBestMatches(Set.of(), Set.of("a")).isEmpty());
        }
    }

    @Nested
    @DisplayName("集合比較統計測試")
    class CompareCollectionsTests {

        @Test
        @DisplayName("應返回完整的統計資訊")
        void shouldReturnCompleteStats() {
            Set<String> templates1 = Set.of("a b c", "d e f", "g h i");
            Set<String> templates2 = Set.of("a b c", "d e x", "y z w");

            TemplateSimilarity.CollectionComparisonStats stats = 
                TemplateSimilarity.compareCollections(templates1, templates2);

            assertEquals(3, stats.size1());
            assertEquals(3, stats.size2());
            assertTrue(stats.overallSimilarity() >= 0 && stats.overallSimilarity() <= 1);
            assertTrue(stats.setJaccardSimilarity() >= 0 && stats.setJaccardSimilarity() <= 1);
            assertTrue(stats.avgMatchSimilarity() >= 0 && stats.avgMatchSimilarity() <= 1);
            assertTrue(stats.minMatchSimilarity() <= stats.maxMatchSimilarity());
            assertTrue(stats.perfectMatchCount() >= 0);
            assertNotNull(stats.matches());
        }

        @Test
        @DisplayName("完美匹配應被正確計數")
        void perfectMatches_shouldBeCounted() {
            Set<String> templates1 = Set.of("User <*> login", "Error <*>");
            Set<String> templates2 = Set.of("User <*> login", "Error <*>");

            TemplateSimilarity.CollectionComparisonStats stats = 
                TemplateSimilarity.compareCollections(templates1, templates2);

            assertEquals(2, stats.perfectMatchCount());
        }
    }

    // ========== 萬用字元處理測試 ==========

    @Nested
    @DisplayName("萬用字元處理測試")
    class WildcardHandlingTests {

        @ParameterizedTest
        @CsvSource({
            "<*>, true",
            "<NUM>, true",
            "<IP>, true",
            "<HEX>, true",
            "*, true",
            "<custom>, true",
            "<>, true",          // 空的角括號也被視為萬用字元格式
            "hello, false",
            "123, false",
            "<, false",
            ">, false",
        })
        @DisplayName("萬用字元識別")
        void wildcardIdentification(String token, boolean isWildcard) {
            assertEquals(isWildcard, TemplateSimilarity.isWildcard(token));
        }

        @Test
        @DisplayName("null 應不被識別為萬用字元")
        void null_shouldNotBeWildcard() {
            assertFalse(TemplateSimilarity.isWildcard(null));
        }

        @ParameterizedTest
        @CsvSource({
            "<*>, <*>",
            "<NUM>, <*>",
            "<IP>, <*>",
            "*, <*>",
            "hello, hello",
            "123, 123",
        })
        @DisplayName("萬用字元正規化")
        void wildcardNormalization(String input, String expected) {
            assertEquals(expected, TemplateSimilarity.normalizeWildcard(input));
        }

        @Test
        @DisplayName("null 正規化應返回 null")
        void nullNormalization_shouldReturnNull() {
            assertNull(TemplateSimilarity.normalizeWildcard(null));
        }

        @Test
        @DisplayName("模板正規化")
        void templateNormalization() {
            String template = "User <NUM> logged in from <IP>";
            String normalized = TemplateSimilarity.normalizeTemplate(template);
            assertEquals("User <*> logged in from <*>", normalized);
        }

        @Test
        @DisplayName("null 模板正規化應返回 null")
        void nullTemplateNormalization_shouldReturnNull() {
            assertNull(TemplateSimilarity.normalizeTemplate(null));
        }

        @Test
        @DisplayName("萬用字元在相似度計算中應被視為相等")
        void wildcards_shouldBeEqualInSimilarity() {
            String template1 = "User <*> from <*>";
            String template2 = "User <NUM> from <IP>";
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity(template1, template2), DELTA);
        }
    }

    // ========== 邊界情況測試 ==========

    @Nested
    @DisplayName("邊界情況測試")
    class EdgeCaseTests {

        @Test
        @DisplayName("單一 token 模板")
        void singleTokenTemplate() {
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity("hello", "hello"), DELTA);
            assertEquals(0.0, TemplateSimilarity.jaccardSimilarity("hello", "world"), DELTA);
        }

        @Test
        @DisplayName("大量重複 token")
        void manyDuplicateTokens() {
            String template1 = "a a a a a";
            String template2 = "a a a a a";
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity(template1, template2), DELTA);
        }

        @Test
        @DisplayName("空白字串處理")
        void whitespaceHandling() {
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity("  hello  world  ", "hello world"), DELTA);
        }

        @Test
        @DisplayName("長模板效能測試")
        void longTemplates_shouldNotTimeout() {
            StringBuilder sb1 = new StringBuilder();
            StringBuilder sb2 = new StringBuilder();
            for (int i = 0; i < 100; i++) {
                sb1.append("token").append(i).append(" ");
                sb2.append("token").append(i).append(" ");
            }
            String template1 = sb1.toString().trim();
            String template2 = sb2.toString().trim();

            // 應能快速計算
            long start = System.currentTimeMillis();
            double similarity = TemplateSimilarity.jaccardSimilarity(template1, template2);
            long duration = System.currentTimeMillis() - start;

            assertEquals(1.0, similarity, DELTA);
            assertTrue(duration < 1000, "Should complete within 1 second");
        }

        @Test
        @DisplayName("Unicode 字元處理")
        void unicodeCharacters_shouldBeHandled() {
            String template1 = "使用者 <*> 登入成功";
            String template2 = "使用者 <*> 登入失敗";
            double similarity = TemplateSimilarity.jaccardSimilarity(template1, template2);
            // tokens1: [使用者, <*>, 登入成功]
            // tokens2: [使用者, <*>, 登入失敗]
            // 交集: {使用者, <*>} = 2
            // 聯集: {使用者, <*>, 登入成功, 登入失敗} = 4
            // 相似度 = 2/4 = 0.5
            assertEquals(0.5, similarity, DELTA);
        }

        @Test
        @DisplayName("特殊字元處理")
        void specialCharacters_shouldBeHandled() {
            String template1 = "Error: [code=<*>] message: <*>";
            String template2 = "Error: [code=<*>] message: <*>";
            assertEquals(1.0, TemplateSimilarity.jaccardSimilarity(template1, template2), DELTA);
        }
    }

    // ========== Record 類別測試 ==========

    @Nested
    @DisplayName("Record 類別測試")
    class RecordTests {

        @Test
        @DisplayName("TemplateMatch toString")
        void templateMatch_toString() {
            TemplateSimilarity.TemplateMatch match = 
                new TemplateSimilarity.TemplateMatch("a b c", "a b d", 0.6667);
            String str = match.toString();
            assertTrue(str.contains("0.6667"));
            assertTrue(str.contains("a b c"));
            assertTrue(str.contains("a b d"));
        }

        @Test
        @DisplayName("CollectionComparisonStats toString")
        void collectionComparisonStats_toString() {
            TemplateSimilarity.CollectionComparisonStats stats = 
                new TemplateSimilarity.CollectionComparisonStats(
                    5, 5, 0.9, 0.8, 0.85, 0.7, 1.0, 3, List.of()
                );
            String str = stats.toString();
            assertTrue(str.contains("size1=5"));
            assertTrue(str.contains("size2=5"));
            assertTrue(str.contains("overall=0.9"));
        }
    }

    // ========== 實際使用場景測試 ==========

    @Nested
    @DisplayName("實際使用場景測試")
    class RealWorldScenarioTests {

        @Test
        @DisplayName("Drain4J 與 Drain3 典型模板比較")
        void drain4jVsDrain3_typicalTemplates() {
            // 模擬 Drain4J 輸出
            Set<String> drain4jTemplates = Set.of(
                "Connection from <*> port <*> accepted",
                "User <*> logged in from <*>",
                "Error processing request: <*>",
                "Request <*> completed in <*> ms"
            );

            // 模擬 Drain3 輸出（萬用字元格式可能不同）
            Set<String> drain3Templates = Set.of(
                "Connection from <*> port <*> accepted",
                "User <*> logged in from <*>",
                "Error processing request: <*>",
                "Request <*> completed in <*> ms"
            );

            TemplateSimilarity.CollectionComparisonStats stats = 
                TemplateSimilarity.compareCollections(drain4jTemplates, drain3Templates);

            assertEquals(1.0, stats.overallSimilarity(), DELTA);
            assertEquals(4, stats.perfectMatchCount());
        }

        @Test
        @DisplayName("略有差異的模板集合比較")
        void slightlyDifferentTemplates() {
            Set<String> drain4jTemplates = Set.of(
                "User <*> logged in",
                "Connection timeout from <*>",
                "Error: file not found"
            );

            Set<String> drain3Templates = Set.of(
                "User <*> logged in",
                "Connection timeout at <*>",  // 略有不同
                "Error: file not found"
            );

            TemplateSimilarity.CollectionComparisonStats stats = 
                TemplateSimilarity.compareCollections(drain4jTemplates, drain3Templates);

            // 應有 2 個完美匹配
            assertEquals(2, stats.perfectMatchCount());
            assertTrue(stats.overallSimilarity() > 0.8);
        }

        @Test
        @DisplayName("計算大型模板集合的相似度")
        void largeTemplateSets() {
            Set<String> templates1 = new HashSet<>();
            Set<String> templates2 = new HashSet<>();

            for (int i = 0; i < 100; i++) {
                templates1.add("Template " + i + " with param <*>");
                templates2.add("Template " + i + " with param <*>");
            }

            // 修改一些模板
            templates2.remove("Template 50 with param <*>");
            templates2.add("Template 50 with different param <*>");

            long start = System.currentTimeMillis();
            TemplateSimilarity.CollectionComparisonStats stats = 
                TemplateSimilarity.compareCollections(templates1, templates2);
            long duration = System.currentTimeMillis() - start;

            assertTrue(stats.overallSimilarity() > 0.9);
            assertTrue(duration < 5000, "Should complete within 5 seconds");
        }
    }
}
