package com.pitlane.model;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class DtcDescriptionsTest {
    @Test
    public void describesCommonCodesAndFallsBackToCategory() {
        assertTrue(DtcDescriptions.describe("P0171").contains("pauvre"));
        assertTrue(DtcDescriptions.describe("p0300").contains("Ratés"));
        assertTrue(DtcDescriptions.describe("C1234").contains("Châssis"));
        assertTrue(DtcDescriptions.describe("U0999").contains("Réseau"));
    }
}
