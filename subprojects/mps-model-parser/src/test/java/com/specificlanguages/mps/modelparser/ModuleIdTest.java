package com.specificlanguages.mps.modelparser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ModuleIdTest {
    @Test
    void readsTheModuleIdOfAModuleReference() {
        assertEquals(
                new ModuleId("11111111-1111-1111-1111-111111111111"),
                ModuleId.ofReference(" 11111111-1111-1111-1111-111111111111(sample.lang)\n"));
    }

    @Test
    void readsAModuleReferenceWithoutName() {
        assertEquals(new ModuleId("~foreign"), ModuleId.ofReference("~foreign"));
    }

    @Test
    void readsAForeignModuleReferenceWithName() {
        assertEquals(new ModuleId("~foreign"), ModuleId.ofReference("~foreign(sample.foreign)"));
    }

    @Test
    void printsAsItsValue() {
        assertEquals(
                "11111111-1111-1111-1111-111111111111",
                new ModuleId("11111111-1111-1111-1111-111111111111").toString());
    }
}
