package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.manager.SetbackTeleportUtil.SetbackPosWithVector;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.SetBackData;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

import static com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying.isFlying;

/**
 * Bots that walk by themselves, like Baritone, follow a path of blocks. Each tick they look at the exact center of the
 * next block and walk forward, so every turn they make ends there. A person's turns only do that by accident.
 */
@CheckData(name = "AimPath", stableKey = "grim.aim.path", description = "Walked from block center to block center like a bot", setback = 3)
public class AimPath extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("[direct|eased], matching={uint}/{uint}");

    // Baritone adds up to 1 degree of noise to its aim
    private static final double MAX_ERROR = 1.1;
    // Smaller turns can be noise, and say nothing about where the player wants to go
    private static final double MIN_TURN = 1.5;
    private static final double MIN_MOVEMENT = 0.05;
    // The direction to a closer block changes too much within a tick
    private static final double MIN_DISTANCE = 0.5;
    // Some bots look further ahead when the path is straight
    private static final int MAX_BLOCKS_AHEAD = 4;
    // Bots with smooth turns keep the same pitch, which is hard to do with a mouse. They do this much of the turn each
    // tick, towards where they wanted to look the tick before
    private static final double EASING = 0.82;

    static final int WINDOW = 20;
    static final int DIRECT_TO_FLAG = 17;
    static final int EASED_TO_FLAG = 13;

    // Setbacks and teleports make the ticks after them unreliable
    private static final int TICKS_AFTER_TELEPORT = 5;
    private static final int HOLD_TICKS = 100;

    // The last turns, one bit each, set if it matched
    private int direct, eased;
    private double lastYaw = Double.NaN, lastPitch;
    private double lastX, lastZ, olderX, olderZ;
    private int ticksSinceTeleport;
    // Where they were set back first. Bots just walk on after a normal setback, so they always have to start again here
    private @Nullable SetbackPosWithVector start;
    private int holdTicks;

    public AimPath(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            if (holdTicks > 0 && --holdTicks == 0) start = null;
            if (player.inVehicle()) {
                ticksSinceTeleport = 0;
            } else {
                onTick(player.x, player.z, player.yaw, player.pitch);
            }
        } else if (player.packetStateData.lastPacketWasTeleport && isFlying(event.getPacketType())) {
            ticksSinceTeleport = 0; // The server moved or turned the player
            SetBackData teleport = player.getSetbackTeleportUtil().getRequiredSetBack();
            if (teleport == null || teleport.isPlugin()) start = null; // Never set back past a real teleport
        }
    }

    void onTick(double x, double z, double yaw, double pitch) {
        double turn = Math.IEEEremainder(yaw - lastYaw, 360);
        if (ticksSinceTeleport >= TICKS_AFTER_TELEPORT && Math.abs(turn) >= MIN_TURN && Math.hypot(x - lastX, z - lastZ) >= MIN_MOVEMENT) {
            boolean isDirect = isAtPath(lastX, lastZ, yaw, 1);
            boolean isEased = pitch == lastPitch && isAtPath(olderX, olderZ, lastYaw + turn / EASING, MAX_BLOCKS_AHEAD);
            direct = add(direct, isDirect);
            eased = add(eased, isEased);

            if (isDirect && Integer.bitCount(direct) >= DIRECT_TO_FLAG) {
                onPath(true, direct);
            } else if (isEased && Integer.bitCount(eased) >= EASED_TO_FLAG) {
                onPath(false, eased);
            } else {
                reward();
            }
        }

        olderX = lastX;
        olderZ = lastZ;
        lastX = x;
        lastZ = z;
        lastYaw = yaw;
        lastPitch = pitch;
        ticksSinceTeleport++;
    }

    private void onPath(boolean isDirect, int turns) {
        if (flag(V.write(verbose()).bool(isDirect).uint(Integer.bitCount(turns)).uint(WINDOW)) && shouldSetback()) {
            setBackToStart();
        }
    }

    /**
     * Sets the player back to where they were when this was first called, until it hasn't been called for 5 seconds.
     */
    void setBackToStart() {
        if (start == null) start = player.getSetbackTeleportUtil().lastKnownGoodPosition;
        if (start == null) return; // Hasn't spawned
        holdTicks = HOLD_TICKS;
        player.getSetbackTeleportUtil().executeRollbackSetback(start);
    }

    @Contract(pure = true)
    private static int add(int turns, boolean matches) {
        return (turns << 1 | (matches ? 1 : 0)) & (1 << WINDOW) - 1;
    }

    /**
     * @return whether the yaw points at the center of a block that a path could go to from here
     */
    @Contract(pure = true)
    static boolean isAtPath(double x, double z, double yaw, int maxAhead) {
        double centerX = Math.floor(x) + 0.5 - x;
        double centerZ = Math.floor(z) + 0.5 - z;
        for (int stepX = -1; stepX <= 1; stepX++) {
            for (int stepZ = -1; stepZ <= 1; stepZ++) {
                int ahead = (stepX == 0) == (stepZ == 0) ? 1 : maxAhead;
                for (int i = 1; i <= ahead; i++) {
                    double toX = centerX + stepX * i;
                    double toZ = centerZ + stepZ * i;
                    if (Math.hypot(toX, toZ) < MIN_DISTANCE) continue;
                    double wanted = Math.toDegrees(Math.atan2(-toX, toZ));
                    if (Math.abs(Math.IEEEremainder(yaw - wanted, 360)) <= MAX_ERROR) return true;
                }
            }
        }
        return false;
    }
}
