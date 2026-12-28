package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import com.github.retrooper.packetevents.util.Vector3i;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BridgePlaceTest {
    private BridgePlace check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(BridgePlace.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doAnswer(i -> {
            flags++;
            return false;
        }).when(check).flag(any(Verbose.Writer.class));
        doNothing().when(check).reward();
    }

    private void bridge(int blocks, int ticks, boolean sneaks, int uselessClicks, double turn, int turnTick) {
        double pitch = 80;
        for (int z = 0; z < blocks; z++) {
            check.onBridge(new Vector3i(0, 0, z), new Vector3i(0, 0, z + 1));
            for (int i = 1; i <= ticks; i++) {
                if (i == turnTick) pitch += z % 2 == 0 ? turn : -turn;
                check.onTick(180, pitch, sneaks && i == 2);
                if (i <= uselessClicks) check.onUselessClick();
            }
        }
    }

    @Test
    void flagsOneClickForEachBlock() {
        bridge(BridgePlace.PERFECT_TO_FLAG, 5, false, 0, 0, 0);
        assertEquals(0, flags);
        setUpAgain();
        bridge(BridgePlace.PERFECT_TO_FLAG + 1, 5, false, 0, 0, 0);
        assertEquals(1, flags);
    }

    @Test
    void flagsTurningOnlyAfterEachBlock() {
        bridge(BridgePlace.TURNED_TO_FLAG + 1, 5, false, 0, 3, 1);
        assertEquals(1, flags);
    }

    @Test
    void ignoresTurningBetweenBlocks() {
        bridge(BridgePlace.PERFECT_TO_FLAG, 5, false, 0, 3, 4);
        assertEquals(0, flags);
    }

    @Test
    void ignoresSneakingSlowAndFastClicking() {
        bridge(60, 5, true, 0, 3, 1);
        bridge(60, 7, false, 0, 3, 1);
        bridge(60, 5, false, 1, 3, 1);
        assertEquals(0, flags);
    }

    /** People who walk backwards at full speed and click a fixed number of times each second, with a random rhythm */
    @Test
    void ignoresFastClickers() {
        Random random = new Random(3);
        for (int person = 0; person < 3000; person++) {
            setUpAgain();
            double edge = 0, z = 0, clicksPerTick = (5 + random.nextInt(16)) / 20.0;
            int block = 0;
            for (int tick = 0; tick < 1200; tick++) {
                for (int i = 0; i < (random.nextDouble() < clicksPerTick % 1 ? 1 : 0) + (int) clicksPerTick; i++) {
                    if (z > edge) {
                        check.onBridge(new Vector3i(0, 0, block), new Vector3i(0, 0, ++block));
                        edge++;
                    } else {
                        check.onUselessClick();
                    }
                }
                check.onTick(180, 78, false);
                z = Math.min(z + 0.2158, edge + 0.3); // They get to stay at the edge instead of falling
            }
            assertEquals(0, flags, "clicks per tick " + clicksPerTick);
        }
    }

    private void setUpAgain() {
        flags = 0;
        check.onUselessClick();
    }
}
