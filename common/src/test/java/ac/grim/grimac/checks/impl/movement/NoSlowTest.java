package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.manager.SetbackTeleportUtil;
import ac.grim.grimac.manager.SetbackTeleportUtil.SetbackPosWithVector;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.data.PacketStateData;
import ac.grim.grimac.utils.math.Vector3dm;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.util.Vector3d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.mockito.Mockito.*;

class NoSlowTest {
    private NoSlow check;
    private SetbackTeleportUtil setbacks;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        GrimPlayer player = mock(GrimPlayer.class);
        PacketStateData state = mock(PacketStateData.class);
        when(state.isSlowedByUsingItem()).thenReturn(true);
        when(state.isUsingItemInOffHand()).thenReturn(false);
        when(state.getSlowedByUsingItemSlot()).thenReturn((byte) 0);
        set(GrimPlayer.class, player, "packetStateData", state);
        setbacks = mock(SetbackTeleportUtil.class);
        when(player.getSetbackTeleportUtil()).thenReturn(setbacks);

        check = mock(NoSlow.class, CALLS_REAL_METHODS);
        set(GrimProcessor.class, check, "player", player);
        set(NoSlow.class, check, "offsetToFlag", 0.001);
        set(NoSlow.class, check, "bestOffset", 1.0);
        check.flaggedMainHandSlotLastTick = -1;
        doReturn(true).when(check).flag();
        doReturn(true).when(check).shouldSetback();
        doReturn(true).when(check).executeViolationSetback();
    }

    private static void set(Class<?> type, Object owner, String name, Object value) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    private SetbackPosWithVector at(double z) {
        SetbackPosWithVector position = new SetbackPosWithVector(new Vector3d(0, 0, z), new Vector3dm(0, 0, 0.2));
        setbacks.lastKnownGoodPosition = position;
        return position;
    }

    private void tick(boolean slowed, boolean checked) {
        if (slowed) check.handlePredictionAnalysis(0);
        check.onPredictionComplete(new PredictionComplete(0, null, checked));
    }

    @Test
    void everySecondTickUnslowedGoesBackToBeforeIt() {
        SetbackPosWithVector before = at(0);
        tick(false, true);
        at(0.2);
        tick(true, true);
        verify(setbacks).executeRollbackSetback(before);
    }

    @Test
    void neverUnslowedIsNotSetBack() {
        for (int i = 0; i < 10; i++) {
            at(i * 0.05);
            tick(true, true);
        }
        verify(check, never()).flag();
    }

    @Test
    void doesNotRollBackPastATeleport() {
        SetbackPosWithVector before = at(0);
        tick(false, true);
        at(100);
        tick(true, false);
        verify(setbacks, never()).executeRollbackSetback(before);
    }
}
