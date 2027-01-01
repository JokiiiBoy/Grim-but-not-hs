package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FastPlaceTest {
    private FastPlace check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(FastPlace.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doAnswer(i -> {
            flags++;
            return false;
        }).when(check).flag(any(Verbose.Writer.class));
        doNothing().when(check).reward();
    }

    @Test
    void flagsAUseInEveryTick() {
        for (int i = 0; i < FastPlace.TICKS_TO_FLAG - 1; i++) check.onTick(1);
        assertEquals(0, flags);
        check.onTick(1);
        assertEquals(1, flags);
    }

    @Test
    void holdingTheKeyDoesNot() {
        for (int i = 0; i < 10000; i++) check.onTick(i % 4 == 0 ? 1 : 0);
        assertEquals(0, flags);
    }

    @Test
    void fastClickersDoNot() {
        Random random = new Random(1);
        for (int person = 0; person < 3000; person++) {
            double interval = 1000 / (12 + random.nextDouble() * 18); // 12 to 30 clicks per second
            double spread = 0.2 + random.nextDouble() * 0.2;
            double next = 0;
            for (int tick = 0; tick < 200; tick++) { // 10 seconds
                int uses = 0;
                while (next < (tick + 1) * 50) {
                    uses++;
                    next += Math.max(5, interval * (1 + random.nextGaussian() * spread));
                }
                check.onTick(uses);
            }
            check.onTick(0);
        }
        assertEquals(0, flags);
    }
}
