package ac.grim.grimac.checks.impl.multiactions;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MultiActionsITest {
    private MultiActionsI check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(MultiActionsI.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doAnswer(i -> {
            flags++;
            return false;
        }).when(check).flag(any(Verbose.Writer.class));
        doNothing().when(check).reward();
    }

    private void click(int slot, int ticks) {
        for (int i = 0; i < ticks; i++) check.onTickEnd();
        check.onClick(slot);
    }

    private void forget() {
        for (int i = 0; i < MultiActionsI.WINDOW; i++) click(0, 20);
    }

    @Test
    void flagsEmptyingAChestInRandomOrder() {
        int flagged = 0;
        for (int chest = 0; chest < 100; chest++) {
            flags = 0;
            Random random = new Random(chest);
            for (int i = 0; i < 27; i++) click(random.nextInt(27), 1 + random.nextInt(3));
            if (flags > 0) flagged++;
            forget();
        }
        assertTrue(flagged >= 90, flagged + " of 100");
    }

    @Test
    void sweepingOverSlotsAndDoubleClicksDoNot() {
        for (int i = 0; i < 1000; i++) click(i / 9 % 2 == 0 ? i % 9 : 17 - i % 9, 1);
        forget();
        for (int i = 0; i < 1000; i++) click(i * 7 % 27, i % 9 == 0 ? 10 : 0);
        assertEquals(0, flags);
    }

    @Test
    void fastPeopleDoNot() {
        // Time to move a cursor to a target (Fitts's law), faster than people are
        Random random = new Random(1);
        for (int person = 0; person < 3000; person++) {
            double base = 30 + random.nextDouble() * 60;
            double perBit = 55 + random.nextDouble() * 60;
            int last = 0;
            double time = 0;
            for (int i = 0; i < 27; i++) {
                int slot = random.nextInt(27);
                double distance = Math.hypot(slot % 9 - last % 9, slot / 9 - last / 9);
                double next = time + (base + perBit * Math.log(distance + 1) / Math.log(2)) * (1 + random.nextGaussian() * 0.15);
                click(slot, (int) (next / 50) - (int) (time / 50));
                time = next;
                last = slot;
            }
            forget();
        }
        assertEquals(0, flags);
    }
}
