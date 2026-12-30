package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import com.github.retrooper.packetevents.util.Vector3d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AimSnapTest {
    private static final Vector3d EYE = new Vector3d(0, 1.62, 0);
    private AimSnap check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(AimSnap.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        Field verbose = Check.class.getDeclaredField("verbose");
        verbose.setAccessible(true);
        verbose.set(check, new VerboseBuf());
        doAnswer(i -> {
            flags++;
            return false;
        }).when(check).flag(any(Verbose.Writer.class));
        doNothing().when(check).reward();
    }

    private static double mouse(double degrees) {
        return Math.round(degrees / 0.15) * 0.15;
    }

    private static double yawTo(Vector3d target) {
        return Math.toDegrees(Math.atan2(-target.getX(), target.getZ()));
    }

    private static double pitchTo(Vector3d target) {
        return Math.toDegrees(Math.atan2(EYE.getY() - target.getY(), Math.hypot(target.getX(), target.getZ())));
    }

    /** Strafes from side to side, turning around every 9 ticks */
    private static Vector3d target(int tick, double speed) {
        int phase = tick % 18;
        return new Vector3d((Math.min(phase, 18 - phase) - 4.5) * speed, 0.9, 2.4);
    }

    /** Keeps its aim until it's 6 degrees off the center, and adds smooth noise to it each tick */
    private void noisyAura(Random random, int ticks, double speed, double jitter) {
        double yaw = 0, pitch = 0, leadYaw = 0, noiseYaw = 0, noisePitch = 0, wantedYaw = 0, wantedPitch = 0;
        for (int i = 1; i <= ticks; i++) {
            Vector3d target = target(i, speed);
            Vector3d ahead = target.add(target.subtract(target(i - 1, speed)).multiply(2));
            double baseYaw = yaw - leadYaw, basePitch = pitch;
            if (Math.abs(baseYaw - yawTo(target)) + Math.abs(basePitch - pitchTo(target)) > 6) {
                baseYaw = yawTo(target);
                basePitch = pitchTo(target);
            }
            leadYaw = yawTo(ahead) - yawTo(target);
            if (i % 8 == 0) {
                wantedYaw = (random.nextDouble() * 2 - 1) * jitter;
                wantedPitch = (random.nextDouble() * 2 - 1) * jitter * 0.6;
            }
            noiseYaw += (wantedYaw - noiseYaw) * 0.2;
            noisePitch += (wantedPitch - noisePitch) * 0.2;
            yaw += mouse(baseYaw + leadYaw + noiseYaw - yaw);
            pitch += mouse(basePitch + noisePitch - pitch);
            check.onTick(EYE, target, yaw, pitch);
        }
    }

    /** The same with a standing target, but it only goes a part of the way, at the speed of recorded mouse movements */
    private void recordedAura(Random random, int ticks) {
        Vector3d target = target(0, 0);
        double yaw = 0, pitch = 0, noiseYaw = 0, noisePitch = 0, wantedYaw = 0, wantedPitch = 0;
        for (int i = 1; i <= ticks; i++) {
            boolean keep = Math.abs(yaw - yawTo(target)) + Math.abs(pitch - pitchTo(target)) <= 6;
            if (i % 5 == 0) {
                wantedYaw = (random.nextDouble() * 2 - 1) * 2.5;
                wantedPitch = (random.nextDouble() * 2 - 1) * 1.5;
            }
            noiseYaw += (wantedYaw - noiseYaw) * 0.2;
            noisePitch += (wantedPitch - noisePitch) * 0.2;
            double offYaw = (keep ? yaw : yawTo(target)) + noiseYaw - yaw, offPitch = (keep ? pitch : pitchTo(target)) + noisePitch - pitch;
            double speed = 5 + random.nextDouble() * 30;
            double part = Math.min(speed / Math.hypot(offYaw, offPitch), 0.5 + 0.5 * speed / 35);
            yaw += mouse(offYaw * part);
            pitch += mouse(offPitch * part);
            check.onTick(EYE, target, yaw, pitch);
        }
    }

    /** Follows where the target was a moment ago, and flicks back when they are too far off */
    private void person(Random random, int ticks, double speed, int delay, int ticksPerFrame) {
        double height = random.nextGaussian() * 3, side = random.nextGaussian(), yaw = 0, pitch = 10, shownYaw = 0, shownPitch = 10;
        for (int i = delay; i < ticks + delay; i++) {
            Vector3d seen = target(i - delay, speed);
            double offYaw = yawTo(seen) + side - yaw, offPitch = pitchTo(seen) + height - pitch;
            double part = Math.hypot(offYaw, offPitch) > 5 ? 0.6 : 0.2;
            yaw += mouse(offYaw * part + random.nextGaussian() * 0.4);
            pitch += mouse(offPitch * part + random.nextGaussian() * 0.3);
            if (i % ticksPerFrame == 0) {
                shownYaw = yaw;
                shownPitch = pitch;
            }
            check.onTick(EYE, target(i, speed), shownYaw, shownPitch);
        }
    }

    /** Jumps over and over, 12 ticks each */
    private static Vector3d jumping(int tick) {
        double time = tick % 12 / 12D;
        return new Vector3d(0, 0.9 + 1.25 * 4 * time * (1 - time), 2.4);
    }

    /** Follows the height of the target from a moment ago, going the given part of the way each tick */
    private void followHeight(Random random, int ticks, int delay, double minPart, double maxPart) {
        double pitch = 10;
        for (int i = delay; i < ticks + delay; i++) {
            double part = minPart + random.nextDouble() * (maxPart - minPart);
            pitch += mouse((pitchTo(jumping(i - delay)) - pitch) * part + random.nextGaussian() * 0.3);
            check.onTick(EYE, jumping(i), random.nextGaussian(), pitch);
        }
    }

    @Test
    void followingTheHeightWithoutADelayIsFlagged() {
        for (int seed = 0; seed < 20; seed++) {
            flags = 0;
            followHeight(new Random(seed), 600, 0, 0.4, 0.7);
            assertTrue(flags >= 4, "seed " + seed + ", flags: " + flags);
        }
    }

    @Test
    void followingTheHeightLateIsNotFlagged() {
        for (int seed = 0; seed < 300; seed++) {
            followHeight(new Random(seed), 600, 2 + seed % 4, 0.1 + seed % 3 * 0.1, 0.7);
            assertEquals(0, flags, "seed " + seed);
        }
    }

    @Test
    void noisyAuraAgainstAStandingTarget() {
        noisyAura(new Random(1), 400, 0, 2);
        assertTrue(flags >= 4, "flags: " + flags);
    }

    @Test
    void noisyAuraAgainstAStrafingTarget() {
        noisyAura(new Random(2), 400, 0.15, 2);
        assertTrue(flags >= 4, "flags: " + flags);
    }

    @Test
    void recordedSpeedsAgainstAStandingTarget() {
        for (int seed = 0; seed < 20; seed++) {
            flags = 0;
            recordedAura(new Random(seed), 600);
            assertTrue(flags >= 4, "seed " + seed + ", flags: " + flags);
        }
    }

    @Test
    void turnsHaveToGoStraightToTheTarget() {
        Vector3d target = target(0, 0);
        double yaw = yawTo(target), pitch = pitchTo(target);
        AimSnap.Tick from = new AimSnap.Tick(EYE, target, yaw + 6, pitch - 3);
        assertTrue(AimSnap.isTowardsTarget(from, new AimSnap.Tick(EYE, target, yaw + 3, pitch - 1.5)));
        assertTrue(AimSnap.isTowardsTarget(from, new AimSnap.Tick(EYE, target, yaw, pitch)));
        assertFalse(AimSnap.isTowardsTarget(from, new AimSnap.Tick(EYE, target, yaw + 3, pitch - 3)));
        assertFalse(AimSnap.isTowardsTarget(from, new AimSnap.Tick(EYE, target, yaw + 9, pitch - 4.5)));
        assertFalse(AimSnap.isTowardsTarget(from, new AimSnap.Tick(EYE, target, yaw - 6, pitch + 3)));
    }

    @Test
    void strongNoiseBouncesBackAndForth() {
        noisyAura(new Random(3), 400, 0, 6);
        assertTrue(flags >= 4, "flags: " + flags);
    }

    @Test
    void peopleAreNotFlagged() {
        for (int seed = 0; seed < 600; seed++) {
            person(new Random(seed), 600, seed % 3 * 0.1, 2 + seed % 4, 1);
            assertEquals(0, flags, "seed " + seed);
        }
    }

    @Test
    void lowFpsIsNotFlagged() {
        for (int seed = 0; seed < 600; seed++) {
            person(new Random(seed), 600, seed % 3 * 0.1, 2 + seed % 4, 2 + seed % 3);
            assertEquals(0, flags, "seed " + seed);
        }
    }

    @Test
    void steadyAimIsNotFlagged() {
        for (int i = 0; i < 600; i++) check.onTick(EYE, target(0, 0), 0, 16.7);
        assertEquals(0, flags);
    }

    @Test
    void landingAheadOfTheTargetMatchesButBehindItDoesNot() {
        Vector3d before = new Vector3d(0, 0.9, 2.4), now = new Vector3d(-0.2, 0.9, 2.4);
        double yaw = yawTo(now), pitch = pitchTo(now);
        assertTrue(AimSnap.isOnTarget(EYE, before, now, yaw, pitch));
        assertTrue(AimSnap.isOnTarget(EYE, before, now, yaw + 9, pitch));
        assertFalse(AimSnap.isOnTarget(EYE, before, now, yaw - 4, pitch));
        assertFalse(AimSnap.isOnTarget(EYE, before, now, yaw, pitch + 4));
    }
}
