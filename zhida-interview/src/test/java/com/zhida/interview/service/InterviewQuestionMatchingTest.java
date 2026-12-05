package com.zhida.interview.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 题库标签与面试方向的匹配规则。
 * 背景：旧实现用 position_tag LIKE '%方向%'，职位名"Java后端工程师"永远匹配不到标签"Java后端"，题库实际失效。
 */
class InterviewQuestionMatchingTest {

    @Test
    void positionNameWithSuffixMatchesShortTag() {
        assertTrue(InterviewService.directionMatches("Java后端", "Java后端工程师"));
        assertTrue(InterviewService.directionMatches("AI应用开发", "AI应用开发工程师"));
    }

    @Test
    void shortDirectionMatchesLongerTag() {
        assertTrue(InterviewService.directionMatches("Java后端", "Java"));
    }

    @Test
    void englishTokenNeedsWordBoundary() {
        assertFalse(InterviewService.directionMatches("Java", "JavaScript开发"));
        assertTrue(InterviewService.directionMatches("Java", "Java 后端开发"));
    }

    @Test
    void chineseBoundaryIsNotWordChar() {
        assertTrue(InterviewService.directionMatches("前端", "前端开发工程师"));
        assertFalse(InterviewService.directionMatches("前端", "后端开发"));
    }

    @Test
    void genericTagDoesNotMatchSpecificDirection() {
        assertFalse(InterviewService.directionMatches("通用", "Java后端工程师"));
    }

    @Test
    void blankInputIsNotMatched() {
        assertFalse(InterviewService.directionMatches(null, "Java后端"));
        assertFalse(InterviewService.directionMatches("Java后端", " "));
    }
}
