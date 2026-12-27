package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.mockito.Mockito.*;

class AimMoveFixTest {
    private AimMoveFix check;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(AimMoveFix.class, CALLS_REAL_METHODS);
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        for (String name : new String[]{"lastYaw", "lastTurn", "lastKeys", "lastKeyTurn"}) {
            Field field = AimMoveFix.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(check, Double.NaN);
        }
        doReturn(false).when(check).flag(any(Verbose.Writer.class));
        doNothing().when(check).reward();
    }

    private void ticks(double[]... yawAndKeys) {
        for (double[] tick : yawAndKeys) check.onTick(tick[0], tick[1]);
    }

    @Test
    void scaffoldTurningAroundInTheAir() {
        // Recorded from a cheat client
        for (int i = 0; i < 2; i++) {
            ticks(new double[][]{{0, 0}, {46.4, 0}, {96.6, -45}, {150.8, -90}, {180, -135}, {-179.1, 180}, {-177.6, 180}});
        }
        verify(check, atLeastOnce()).flag(any(Verbose.Writer.class));
    }

    @Test
    void keysChangedInTheTickOfTheTurn() {
        for (int i = 0; i < 2; i++) {
            ticks(new double[][]{{0, 0}, {46.4, -45}, {96.6, -90}, {150.8, -135}, {180, 180}});
        }
        verify(check, atLeastOnce()).flag(any(Verbose.Writer.class));
    }

    @Test
    void scaffoldTurningAroundAtOnce() {
        for (int i = 0; i < 6; i++) {
            ticks(new double[][]{{0, 0}, {180, 0}, {180, 180}, {180, 180}, {0, 0}, {0, 0}});
        }
        verify(check, atLeastOnce()).flag(any(Verbose.Writer.class));
    }

    @Test
    void playerTurningAroundAtOnce() {
        // Often gets the opposite key right on the tick, but not every time
        for (int i = 0; i < 50; i++) {
            ticks(new double[][]{{0, 0}, {180, i % 3 == 0 ? 180 : 0}, {180, i % 3 != 2 ? 180 : 0}, {180, 180}, {180, 180}, {0, 180}, {0, 180}, {0, 0}});
        }
        verify(check, never()).flag(any(Verbose.Writer.class));
    }

    @Test
    void playerTurningAroundInTheAir() {
        for (int i = 0; i < 50; i++) {
            // Holds forward until they are turned around, then goes backwards, on a different tick each time
            ticks(new double[][]{{0, 0}, {55, 0}, {115, i % 3 == 0 ? 180 : 0}, {170, i % 3 != 2 ? 180 : 0}, {178, 180}, {178, 180}, {100, 180}, {20, 0}});
        }
        verify(check, never()).flag(any(Verbose.Writer.class));
    }

    @Test
    void fastTurnsWhileHoldingAKey() {
        for (int i = 0; i < 100; i++) check.onTick(i * 50, 0);
        verify(check, never()).flag(any(Verbose.Writer.class));
    }

    @Test
    void strafingWithoutTurning() {
        for (int i = 0; i < 100; i++) check.onTick(i % 5, i % 2 == 0 ? 45 : -45);
        verify(check, never()).flag(any(Verbose.Writer.class));
    }
}
