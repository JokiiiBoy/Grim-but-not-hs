package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.mockito.Mockito.*;

class CrystalPlaceTest {
    private CrystalPlace check;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(CrystalPlace.class, CALLS_REAL_METHODS);
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doReturn(false).when(check).flag(any(Verbose.Writer.class));
    }

    @Test
    void snapsBetweenCrystalAndBlock() {
        for (int i = 0; i < 20; i++) check.onTick(i % 2 * 13, 30 + i % 2 * 11, true);
        verify(check, atLeastOnce()).flag(any(Verbose.Writer.class));
    }

    @Test
    void clicksWithoutTurning() {
        for (int i = 0; i < 200; i++) check.onTick(20, 40, true);
        verify(check, never()).flag(any(Verbose.Writer.class));
    }

    /** Moves between targets like a hand, and clicks all the time */
    @Test
    void flicksAndSpamsClicks() {
        Random random = new Random(1);
        float yaw = 0;
        for (int i = 0; i < 500; i++) {
            int ticks = 2 + random.nextInt(3);
            double turn = random.nextGaussian() * 30;
            for (int tick = 1; tick <= ticks; tick++) {
                double part = (double) tick / ticks;
                check.onTick((float) (yaw + turn * part * part * (3 - 2 * part)), 30, true);
            }
            yaw += (float) turn;
            for (int still = random.nextInt(6); still > 0; still--) check.onTick(yaw, 30, true);
        }
        verify(check, never()).flag(any(Verbose.Writer.class));
    }
}
