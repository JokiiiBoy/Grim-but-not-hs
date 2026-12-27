package ac.grim.grimac.checks.impl.vehicle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VehicleJumpTest {
    private static VehicleJump hold(int ticks, boolean onHorse) {
        VehicleJump check = mock(VehicleJump.class, CALLS_REAL_METHODS);
        check.onTick(false, onHorse);
        for (int i = 0; i < ticks; i++) check.onTick(true, onHorse);
        return check;
    }

    @Test
    void strengthMatchesVanilla() {
        assertEquals(0, VehicleJump.boost(0));
        assertEquals(10, VehicleJump.boost(1));
        assertEquals(90, VehicleJump.boost(9));
        assertEquals(100, VehicleJump.boost(10));
        assertEquals(90, VehicleJump.boost(11));
        assertEquals(86, VehicleJump.boost(12));
    }

    @Test
    void everyVanillaJumpIsPossible() {
        for (int held = 1; held < 200; held++) assertTrue(hold(held, true).isPossible(VehicleJump.boost(held - 1)), "held " + held);
    }

    @Test
    void perfectJumpNeedsTheRightTiming() {
        for (int held = 0; held < 200; held++) {
            assertEquals(held >= 10 && held <= 12, hold(held, true).isPossible(100), "held " + held);
        }
    }

    @Test
    void cooldownsAndMountingAreTolerated() {
        assertTrue(hold(60, false).isPossible(100));
        assertTrue(hold(60, false).isPossible(30));
        assertFalse(hold(4, false).isPossible(100));
    }
}
