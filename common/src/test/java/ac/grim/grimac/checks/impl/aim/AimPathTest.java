package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.api.storage.verbose.VerboseBuf;
import ac.grim.grimac.checks.Check;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AimPathTest {
    private static final double SPEED = 0.28;
    private AimPath check;
    private int flags;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        check = mock(AimPath.class, withSettings().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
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

    private static double bearing(double x, double z, double toX, double toZ) {
        return Math.toDegrees(Math.atan2(x - toX, toZ - z));
    }

    /** Walks along random blocks, always forward, turning by this part of the way each tick */
    private void bot(Random random, int ticks, double noise, double easing) {
        double x = 0.5, z = 0.5, yaw = 0, wanted = 0;
        int blockX = 0, blockZ = 1;
        for (int i = 0; i < ticks; i++) {
            double aim = bearing(x, z, blockX + 0.5, blockZ + 0.5) + (random.nextDouble() * 2 - 1) * noise;
            double target = easing == 1 ? aim : wanted; // Smooth turns are made between the ticks
            wanted = aim;
            yaw = yaw + mouse(Math.IEEEremainder(target - yaw, 360) * easing);
            x -= Math.sin(Math.toRadians(yaw)) * SPEED;
            z += Math.cos(Math.toRadians(yaw)) * SPEED;
            check.onTick(x, z, yaw, 12);
            if (Math.floor(x) == blockX && Math.floor(z) == blockZ) {
                blockX += random.nextInt(3) - 1;
                blockZ++;
            }
        }
    }

    @Test
    void baritone() {
        bot(new Random(1), 200, 1, 1);
        assertTrue(flags > 0);
    }

    @Test
    void botWithSmoothTurns() {
        bot(new Random(1), 300, 0, 0.8);
        assertTrue(flags > 0);
    }

    @Test
    void peopleWalking() {
        // Each of them is different: how fast they turn, how steady they are, and how far ahead they look
        for (int person = 0; person < 3000; person++) {
            Random random = new Random(person);
            for (int i = 0; i < 60; i++) check.onTick(1e6 + 0.1 * i, 1e6, i % 2 * 20, i); // Far away, so nothing carries over from the last one
            double follow = 0.05 + random.nextDouble() * 0.6, shake = random.nextDouble() * 1.5;
            boolean careful = person % 2 == 0; // Walks to the middle of blocks by eye
            double pitch = 0, drift = 0.2 + random.nextDouble() * 0.8; // How often their hand also moves up or down
            double unit = 0.05 + random.nextDouble() * 0.4;
            double x = random.nextDouble(), z = random.nextDouble(), yaw = 0, goalX = 0, goalZ = 0;
            for (int i = 0; i < 1200; i++) {
                if (Math.hypot(goalX - x, goalZ - z) < 1 || i % 40 == 0) {
                    goalX = x + random.nextGaussian() * 4;
                    goalZ = z + 2 + random.nextDouble() * 5;
                    if (careful) {
                        goalX = Math.floor(goalX) + 0.5;
                        goalZ = Math.floor(goalZ) + 0.5;
                    }
                }
                double turn = Math.IEEEremainder(bearing(x, z, goalX, goalZ) - yaw, 360) * follow + random.nextGaussian() * shake;
                yaw += Math.round(turn / unit) * unit;
                x -= Math.sin(Math.toRadians(yaw)) * SPEED;
                z += Math.cos(Math.toRadians(yaw)) * SPEED;
                if (random.nextDouble() < drift) pitch += random.nextBoolean() ? unit : -unit;
                check.onTick(x, z, yaw, pitch);
            }
        }
        assertEquals(0, flags);
    }

    @Test
    void walkingStraightWithoutTurning() {
        for (int i = 0; i < 1000; i++) check.onTick(0.5, 0.5 + i * SPEED, 0, 0);
        assertEquals(0, flags);
    }

    @Test
    void lookingAroundWhileStanding() {
        for (int i = 0; i < 1000; i++) check.onTick(0.5, 0.5, i % 2 * 45, 0);
        assertEquals(0, flags);
    }
}
