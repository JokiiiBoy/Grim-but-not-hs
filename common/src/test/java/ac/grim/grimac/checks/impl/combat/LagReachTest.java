package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LagReachTest {
    private LagReach check;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(LagReach.class, CALLS_REAL_METHODS);
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doReturn(false).when(check).flag(any(Verbose.Writer.class));
    }

    @Test
    void targetLeavesReach() {
        assertTrue(LagReach.isLeaving(2.9, 3.1, 3));
        assertFalse(LagReach.isLeaving(2.0, 2.3, 3)); // Still close
        assertFalse(LagReach.isLeaving(3.5, 3.8, 3)); // Was already gone
        assertFalse(LagReach.isLeaving(3.0, 3.0, 3)); // Stands still
    }

    @Test
    void delaysThatAlwaysHelp() {
        for (int i = 0; i < LagReach.DELAYS_TO_FLAG - 1; i++) check.onDelay(true);
        verify(check, never()).flag(any(Verbose.Writer.class));
        check.onDelay(true);
        verify(check).flag(any(Verbose.Writer.class));
    }

    @Test
    void realLagThatOftenHappensToHelp() {
        Random random = new Random(1);
        for (int i = 0; i < 1000; i++) check.onDelay(random.nextInt(3) == 0);
        verify(check, never()).flag(any(Verbose.Writer.class));
    }
}
