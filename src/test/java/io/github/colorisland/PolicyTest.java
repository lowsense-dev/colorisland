package io.github.colorisland;

import static org.junit.Assert.*;
import org.junit.Test;

public final class PolicyTest {
    @Test public void selectionModesAndProgressBounds() {
        assertFalse(Policy.allows(false, true, 2, true, true, false));
        assertFalse(Policy.allows(true, false, 2, true, true, false));
        assertFalse(Policy.allows(true, true, 2, true, true, true));
        assertFalse(Policy.allows(true, true, 0, true, false, false));
        assertTrue(Policy.allows(true, true, 0, false, true, false));
        assertFalse(Policy.allows(true, true, 1, false, false, false));
        assertTrue(Policy.allows(true, true, 1, true, false, false));
        assertTrue(Policy.allows(true, true, 2, false, false, false));
        assertFalse(Policy.allows(true, true, -1, true, true, false));
        assertEquals(0, Policy.progress(-5, 100));
        assertEquals(50, Policy.progress(50, 100));
        assertEquals(100, Policy.progress(Integer.MAX_VALUE, 100));
    }
}
