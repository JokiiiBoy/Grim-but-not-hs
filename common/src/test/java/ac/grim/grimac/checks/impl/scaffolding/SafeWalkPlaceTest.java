package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SafeWalkPlaceTest {
    private SafeWalkPlace check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(SafeWalkPlace.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doAnswer(i -> {
            flags++;
            return false;
        }).when(check).flag(any(Verbose.Writer.class));
        doNothing().when(check).reward();
    }

    private void tick(int ticks, boolean isStopped) {
        for (int i = 0; i < ticks; i++) check.onTick(isStopped);
    }

    @Test
    void flagsStandingAtAnEdge() {
        tick(SafeWalkPlace.STOPS_TO_FLAG - 1, true);
        assertEquals(0, flags);
        tick(1, true);
        assertEquals(1, flags);
    }

    @Test
    void flagsStoppingForEachBlockOfABridge() {
        for (int block = 0; block < SafeWalkPlace.STOPS_TO_FLAG; block++) {
            tick(1, true);
            tick(5, false);
        }
        assertEquals(1, flags);
    }

    @Test
    void forgetsRareStops() {
        for (int i = 0; i < 100; i++) {
            tick(1, true);
            tick(SafeWalkPlace.FORGET_TICKS, false);
        }
        assertEquals(0, flags);
    }
}
