package ac.grim.grimac.checks.impl.packetorder;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PacketOrderQTest {
    private PacketOrderQ check;
    private int flags;

    @BeforeEach
    void setUp() {
        check = mock(PacketOrderQ.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        doAnswer(i -> {
            flags++;
            return false;
        }).when(check).flag();
        check.onSlot(0);
        check.onOtherPacket();
    }

    private void ticks(int ticks) {
        for (int i = 0; i < ticks; i++) check.onTickEnd();
    }

    @Test
    void repeatedlySwappingAwayAndBackFlags() {
        for (int i = 0; i < 5; i++) {
            check.onSlot(1);
            check.onSlot(0);
            ticks(2);
        }
        assertEquals(3, flags);
    }

    @Test
    void scrollingBackAndForthOverSeveralTicksDoesNot() {
        for (int i = 0; i < 100; i++) {
            check.onSlot(1);
            ticks(1);
            check.onSlot(0);
            ticks(1);
        }
        assertEquals(0, flags);
    }

    @Test
    void usingTheOtherItemInBetweenDoesNot() {
        for (int i = 0; i < 100; i++) {
            check.onSlot(1);
            check.onOtherPacket();
            check.onSlot(0);
            ticks(1);
        }
        assertEquals(0, flags);
    }

    @Test
    void rareSwapsDoNot() {
        for (int i = 0; i < 20; i++) {
            check.onSlot(1);
            check.onSlot(0);
            ticks(50);
        }
        assertEquals(0, flags);
    }
}
