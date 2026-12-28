package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.utils.math.Vector3dm;
import com.github.retrooper.packetevents.util.Vector3d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CursorPlaceTest {
    private CursorPlace check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(CursorPlace.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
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
    void measuresDistanceToTheRay() {
        Vector3d eye = new Vector3d(0, 1.62, 0);
        Vector3dm down = new Vector3dm(0, -1, 0);
        assertEquals(0, CursorPlace.distanceToRay(eye, down, new Vector3d(0, -1, 0)), 1e-9);
        assertEquals(0.5, CursorPlace.distanceToRay(eye, down, new Vector3d(0.3, 0, 0.4)), 1e-9);
        // Behind the player
        assertEquals(2, CursorPlace.distanceToRay(eye, down, new Vector3d(0, 3.62, 0)), 1e-9);
    }

    @Test
    void flagsClicksNextToTheLook() {
        check.onClick(0.5);
        assertEquals(0, flags);
        check.onClick(0.5);
        assertEquals(1, flags);
    }

    @Test
    void flagsInvalidPoints() {
        check.onClick(Double.NaN);
        check.onClick(Double.NaN);
        assertEquals(1, flags);
    }

    @Test
    void ignoresRareMistakes() {
        for (int i = 0; i < 100; i++) check.onClick(i % 10 == 0 ? 0.5 : 0.0005);
        assertEquals(0, flags);
    }
}
