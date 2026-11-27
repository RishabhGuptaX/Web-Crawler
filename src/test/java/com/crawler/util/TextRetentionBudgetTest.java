package com.crawler.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextRetentionBudgetTest {
    @Test
    void neverRetainsMoreThanTheRunWideBudget() {
        TextRetentionBudget budget = new TextRetentionBudget(5);
        assertEquals("abcde", budget.retain("abcdef"));
        assertEquals("", budget.retain("def"));
        assertEquals("", budget.retain("more"));
        assertEquals(0, budget.remainingCharacters());
    }

    @Test
    void doesNotSplitASurrogatePairAtBudgetBoundary() {
        TextRetentionBudget budget = new TextRetentionBudget(1);
        assertEquals("", budget.retain("😀"));
        assertEquals(1, budget.remainingCharacters());
    }
}
