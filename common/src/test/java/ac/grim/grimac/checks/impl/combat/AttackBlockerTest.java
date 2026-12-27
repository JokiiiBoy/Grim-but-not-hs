package ac.grim.grimac.checks.impl.combat;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayDeque;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AttackBlockerTest {
    private static final long SECOND = (long) 1e9;
    private final AttackBlocker blocker = create();

    private static AttackBlocker create() {
        AttackBlocker blocker = mock(AttackBlocker.class, CALLS_REAL_METHODS);
        try {
            Field flags = AttackBlocker.class.getDeclaredField("flags");
            flags.setAccessible(true);
            flags.set(blocker, new ArrayDeque<>());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return blocker;
    }

    @Test
    void aFewFlagsDontBlock() {
        for (int i = 0; i < 3; i++) blocker.onCombatFlag(i * SECOND);
        assertFalse(blocker.isBlocked(3 * SECOND));
    }

    @Test
    void flagsFarApartDontBlock() {
        for (int i = 0; i < 20; i++) {
            blocker.onCombatFlag(i * 4 * SECOND);
            assertFalse(blocker.isBlocked(i * 4 * SECOND));
        }
    }

    @Test
    void blocksUntilTheFlagsStop() {
        for (int i = 0; i < 4; i++) blocker.onCombatFlag(i * SECOND);
        assertTrue(blocker.isBlocked(7 * SECOND));
        blocker.onCombatFlag(7 * SECOND); // still flagging while blocked
        assertTrue(blocker.isBlocked(11 * SECOND));
        assertFalse(blocker.isBlocked(13 * SECOND));
    }
}
