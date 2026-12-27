package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.combat.AttackBlocker;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

/**
 * Killauras turn to the exact center of their target's hitbox, on both axes, and are only off by the rounding to mouse
 * steps. A person aims somewhere on the target, and rarely gets this close to the center on yaw and pitch at once.
 * <p>
 * When the target moves, we don't know exactly where the client sees it, and killauras also aim ahead of it. The center
 * they aim at is still somewhere on the target's path, so the yaw tells us which point that is, and the pitch has to be
 * exactly right for it. This is easier to get right by accident, so most of the turns have to match.
 * <p>
 * When nobody moves there are no turns, but then every hit is at the exact center, with the same time between them.
 */
@CheckData(name = "AimCenter", stableKey = "grim.aim.center", description = "Repeatedly aimed at the exact center of a hitbox")
public class AimCenter extends Check implements RotationListener, PacketReceiveListener {
    private static final Verbose V = Verbose.of("[at target|on path], centered={uint}/{uint}")
            .or("still, hits={uint}, steady={uint}");
    private static final int KIND_TURN = 0;
    private static final int KIND_STILL = 1;

    // Rounding to mouse steps moves the look by up to 0.08 degrees on the default sensitivity
    static final double MAX_ERROR = 0.2;
    // Smaller turns are the aim staying where it already was, and say nothing new
    private static final double MIN_TURN = 2;
    // Someone who only moves their mouse sideways could stay at the right height by accident
    private static final double MIN_PITCH_CHANGE = 0.3;
    // How far from the target's position on its path the aim can be, in blocks
    private static final double MAX_LEAD = 1;
    // How far the look has to be from parallel to the path, or else every pitch is right for some point on it
    private static final double MIN_CROSSING = 0.35;
    static final int WINDOW = 20;
    static final int CENTERED_TO_FLAG = 3;
    static final int ON_PATH_TO_FLAG = 14;
    static final int STILL_HITS_TO_FLAG = 20;
    static final int STEADY_HITS_TO_FLAG = 8;
    private static final int TARGET_TICKS = 40;
    private static final int PATH_TICKS = 10;

    private final History centered = new History();
    private final History onPath = new History();

    private int targetId;
    private int ticksSinceAttack = TARGET_TICKS + 1;
    // The last turn, if it was made before we knew the player's target
    private Turn pending;
    private float lastPathPitch;
    // Hits in a row at the center, and how many of the last ones had the same number of ticks between them
    private int stillHits, steadyHits, lastGap;

    private Vector3d lastTarget;
    private double pathX, pathZ;
    private int ticksSinceMoved = PATH_TICKS + 1, ticksSinceMovedVertically = PATH_TICKS + 1;

    public AimCenter(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.ATTACK) {
            onAttack(new WrapperPlayClientAttack(event).getEntityId());
        } else if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity packet = new WrapperPlayClientInteractEntity(event);
            if (packet.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) onAttack(packet.getEntityId());
        } else if (isTickPacket(event.getPacketType()) && ticksSinceAttack <= TARGET_TICKS) {
            ticksSinceAttack++;
            trackPath();
        }
    }

    private void onAttack(int entityId) {
        if (targetId != entityId) {
            targetId = entityId;
            lastTarget = null;
            ticksSinceMoved = ticksSinceMovedVertically = PATH_TICKS + 1;
        }

        checkStill();
        ticksSinceAttack = 0;
        if (pending != null) {
            Turn turn = pending;
            pending = null;
            check(turn);
        }
    }

    private void checkStill() {
        SimpleCollisionBox box = getTargetBox();
        Vector3d eye = new Vector3d(player.x, player.y + player.getPossibleEyeHeights()[0], player.z);
        if (box == null || centerError(center(box), eye, player.yaw, player.pitch) > MAX_ERROR) {
            stillHits = steadyHits = 0;
        } else {
            stillHits++;
            steadyHits = ticksSinceAttack == lastGap ? steadyHits + 1 : 0;
        }
        System.out.println("STDBG " + player.user.getName() + " gap=" + ticksSinceAttack + " err=" + (box == null ? "null" : centerError(center(box), eye, player.yaw, player.pitch)) + " yaw=" + player.yaw + " pitch=" + player.pitch + " box=" + box + " eye=" + eye + " still=" + stillHits + " steady=" + steadyHits);
        lastGap = ticksSinceAttack;

        if (stillHits >= STILL_HITS_TO_FLAG || steadyHits >= STEADY_HITS_TO_FLAG) {
            onFlag(V.write(verbose(), KIND_STILL).uint(stillHits).uint(steadyHits));
        }
    }

    private void onFlag(Verbose.Writer details) {
        if (flag(details) && shouldModifyPackets()) player.checkManager.get(AttackBlocker.class).onCombatFlag();
    }

    private void trackPath() {
        SimpleCollisionBox box = getTargetBox();
        if (box == null) return;

        Vector3d target = center(box);
        ticksSinceMoved++;
        ticksSinceMovedVertically++;
        if (lastTarget != null) {
            double x = target.getX() - lastTarget.getX();
            double z = target.getZ() - lastTarget.getZ();
            double length = Math.hypot(x, z);
            if (length > 0.03) {
                pathX = x / length;
                pathZ = z / length;
                ticksSinceMoved = 0;
            }
            if (Math.abs(target.getY() - lastTarget.getY()) > 0.01) ticksSinceMovedVertically = 0;
        }
        lastTarget = target;
    }

    private @Nullable SimpleCollisionBox getTargetBox() {
        PacketEntity target = player.compensatedEntities.entityMap.get(targetId);
        return target == null || !target.isLivingEntity || target.isDead ? null : target.getPossibleCollisionBoxes();
    }

    @Override
    public void process(RotationUpdate update) {
        pending = null;
        if (player.packetStateData.lastPacketWasTeleport || player.inVehicle()) return;
        if (Math.hypot(wrap(update.newYaw() - update.oldYaw()), update.newPitch() - update.oldPitch()) < MIN_TURN) return;

        // The player's position isn't updated yet. We don't know whether they turned before or after moving
        Turn turn = new Turn(new Vector3d(player.x, player.y, player.z), player.packetStateData.lastClaimedPosition,
                update.newYaw(), update.newPitch());
        if (ticksSinceAttack <= TARGET_TICKS) {
            check(turn);
        } else {
            pending = turn;
        }
    }

    private void check(Turn turn) {
        SimpleCollisionBox box = getTargetBox();
        if (box == null) return;

        Vector3d target = center(box);
        double error = Double.MAX_VALUE;
        double pathError = Double.NaN;
        // Only the height of the pose the player is in, the others would only give more ways to match by accident
        double eyeHeight = player.getPossibleEyeHeights()[0];
        for (Vector3d position : new Vector3d[]{turn.from, turn.to}) {
            Vector3d eye = position.add(0, eyeHeight, 0);
            error = Math.min(error, centerError(target, eye, turn.yaw, turn.pitch));
            double newPathError = pathError(target, pathX, pathZ, eye, turn.yaw, turn.pitch);
            if (Double.isNaN(pathError) || newPathError < pathError) pathError = newPathError;
        }

        // Turns that don't go to the target tell nothing about how the player aims at it
        if (error > 30) return;

        boolean flagged = false;
        centered.add(error <= MAX_ERROR);
        if (error <= MAX_ERROR && centered.count() >= CENTERED_TO_FLAG) {
            flagged = true;
            onFlag(V.write(verbose(), KIND_TURN).bool(true).uint(centered.count()).uint(centered.size));
        }

        if (ticksSinceMoved <= PATH_TICKS && ticksSinceMovedVertically > PATH_TICKS && !Double.isNaN(pathError)
                && Math.abs(turn.pitch - lastPathPitch) >= MIN_PITCH_CHANGE) {
            lastPathPitch = turn.pitch;
            onPath.add(pathError <= MAX_ERROR);
            if (!flagged && pathError <= MAX_ERROR && onPath.count() >= ON_PATH_TO_FLAG) {
                flagged = true;
                onFlag(V.write(verbose(), KIND_TURN).bool(false).uint(onPath.count()).uint(onPath.size));
            }
        }

        if (!flagged) reward();
    }

    @Contract(pure = true)
    private static Vector3d center(SimpleCollisionBox box) {
        return new Vector3d((box.minX + box.maxX) / 2, (box.minY + box.maxY) / 2, (box.minZ + box.maxZ) / 2);
    }

    /**
     * @return how far the look is from the target in degrees, on the axis that is further off
     */
    @Contract(pure = true)
    static double centerError(Vector3d target, Vector3d eye, float yaw, float pitch) {
        double x = target.getX() - eye.getX();
        double z = target.getZ() - eye.getZ();
        double centerYaw = Math.toDegrees(Math.atan2(-x, z));
        return Math.max(Math.abs(wrap(yaw - centerYaw)), pitchError(target, eye, Math.hypot(x, z), pitch));
    }

    /**
     * @param pathX the horizontal direction the target moves in, with a length of 1
     * @return how far the pitch is from the point of the target's path that the yaw goes to, in degrees, or NaN if it
     * doesn't go to any point near the target
     */
    @Contract(pure = true)
    static double pathError(Vector3d target, double pathX, double pathZ, Vector3d eye, float yaw, float pitch) {
        double lookX = -Math.sin(Math.toRadians(yaw));
        double lookZ = Math.cos(Math.toRadians(yaw));
        double crossing = lookX * pathZ - lookZ * pathX;
        if (Math.abs(crossing) < MIN_CROSSING) return Double.NaN;

        double x = target.getX() - eye.getX();
        double z = target.getZ() - eye.getZ();
        double distance = (x * pathZ - z * pathX) / crossing;
        double lead = (x * lookZ - z * lookX) / crossing;
        if (distance <= 0 || Math.abs(lead) > MAX_LEAD) return Double.NaN;
        return pitchError(target, eye, distance, pitch);
    }

    @Contract(pure = true)
    private static double pitchError(Vector3d target, Vector3d eye, double distance, float pitch) {
        return Math.abs(pitch - Math.toDegrees(Math.atan2(eye.getY() - target.getY(), distance)));
    }

    @Contract(pure = true)
    private static double wrap(double degrees) {
        return Math.IEEEremainder(degrees, 360);
    }

    private record Turn(Vector3d from, Vector3d to, float yaw, float pitch) {}

    /**
     * Whether each of the last turns matched, one bit per turn
     */
    private static class History {
        private int bits, size;

        private void add(boolean matched) {
            bits = (bits << 1 | (matched ? 1 : 0)) & (1 << WINDOW) - 1;
            size = Math.min(size + 1, WINDOW);
        }

        private int count() {
            return Integer.bitCount(bits);
        }
    }
}
