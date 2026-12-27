package ac.grim.grimac.checks.impl.aim;

import com.github.retrooper.packetevents.util.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AimCenterTest {
    private static final Vector3d EYE = new Vector3d(0, 1.62, 0);
    // The center of a player 2.4 blocks away
    private static final Vector3d TARGET = new Vector3d(0, 0.9, 2.4);

    private static float yawTo(double x, double z) {
        return (float) Math.toDegrees(Math.atan2(-x, z));
    }

    private static float pitchTo(double x, double z) {
        return (float) Math.toDegrees(Math.atan2(EYE.getY() - TARGET.getY(), Math.hypot(x, z)));
    }

    private static double error(float yaw, float pitch) {
        return AimCenter.centerError(TARGET, EYE, yaw, pitch);
    }

    /** The target strafes along the x-axis */
    private static double pathError(float yaw, float pitch) {
        return AimCenter.pathError(TARGET, 1, 0, EYE, yaw, pitch);
    }

    @Test
    void exactCenter() {
        assertEquals(0, error(0, pitchTo(0, 2.4)), 1e-4);
        assertEquals(0, error(720, pitchTo(0, 2.4)), 1e-4);
    }

    @Test
    void roundingToMouseStepsStaysCentered() {
        assertTrue(error(0.075f, pitchTo(0, 2.4) - 0.075f) <= AimCenter.MAX_ERROR);
    }

    @Test
    void bothAxesHaveToBeCentered() {
        assertEquals(3, error(3, pitchTo(0, 2.4)), 1e-3);
        assertEquals(3, error(0, pitchTo(0, 2.4) + 3), 1e-3);
    }

    @Test
    void aimingAheadOfAStrafingTarget() {
        for (double lead : new double[]{-0.9, -0.4, 0.2, 0.5, 0.9}) {
            float yaw = yawTo(lead, 2.4), pitch = pitchTo(lead, 2.4);
            assertEquals(0, pathError(yaw, pitch), 1e-3);
            assertEquals(1, pathError(yaw, pitch + 1), 1e-3);
        }
    }

    @Test
    void pointsAwayFromTheTargetAreNotOnItsPath() {
        assertTrue(Double.isNaN(pathError(yawTo(2, 2.4), pitchTo(2, 2.4))));
        assertTrue(Double.isNaN(pathError(180, pitchTo(0, 2.4))));
    }

    @Test
    void movingAlongTheLookSaysNothing() {
        assertTrue(Double.isNaN(AimCenter.pathError(TARGET, 0, 1, EYE, 0, pitchTo(0, 2.4))));
    }
}
