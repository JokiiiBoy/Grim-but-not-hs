package ac.grim.grimac.checks.impl.velocity;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.mockito.Mockito.*;

class KnockbackJumpTest {
    private KnockbackJump check;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(KnockbackJump.class, CALLS_REAL_METHODS);
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doReturn(false).when(check).flag(any(Verbose.Writer.class));
    }

    @Test
    void cheatJumpsEveryTime() {
        for (int i = 0; i < KnockbackJump.JUMPS_TO_FLAG - 1; i++) check.onChance(true);
        verify(check, never()).flag(any(Verbose.Writer.class));
        check.onChance(true);
        verify(check).flag(any(Verbose.Writer.class));
    }

    @Test
    void playerWhoTimesEverySecondJump() {
        Random random = new Random(1);
        for (int i = 0; i < 200; i++) check.onChance(random.nextBoolean());
        verify(check, never()).flag(any(Verbose.Writer.class));
    }
}
