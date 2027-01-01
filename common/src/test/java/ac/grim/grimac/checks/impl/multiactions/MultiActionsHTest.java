package ac.grim.grimac.checks.impl.multiactions;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MultiActionsHTest {
    private MultiActionsH check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(MultiActionsH.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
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
    void flagsTurningAfterClicksWithoutClosing() {
        for (int i = 0; i < MultiActionsH.CLICKS_TO_FLAG; i++) {
            assertEquals(0, flags);
            check.onClick();
            check.onTickEnd();
            check.onAction();
            check.onAction();
        }
        assertEquals(1, flags);
    }

    @Test
    void closingTheInventoryFirstDoesNot() {
        for (int i = 0; i < 100; i++) {
            check.onClick();
            check.onAction(); // Still from before they opened it
            check.onTickEnd();
            check.onClosed();
            check.onAction();
        }
        assertEquals(0, flags);
    }

    @Test
    void rareOnesAreForgotten() {
        for (int i = 0; i < 100; i++) {
            check.onClick();
            check.onTickEnd();
            check.onAction();
            for (int j = 0; j < MultiActionsH.FORGET_TICKS; j++) check.onTickEnd();
        }
        assertEquals(0, flags);
    }
}
