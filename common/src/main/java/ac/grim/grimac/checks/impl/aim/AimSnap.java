package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.combat.AttackBlocker;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

import static com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying.isFlying;

/**
 * Killauras that add noise to their aim don't stay at the exact center of the hitbox, so {@link AimCenter} misses them.
 * But they let their aim wander off, and then put it back within a single tick, onto the center or ahead of a target
 * that moves. A person's mouse needs a few ticks to speed up and slow down again. When they do flick within one tick,
 * they only land that close to the center by accident, and behind a target that moves.
 * <p>
 * With a lot of noise the aim doesn't land close to the center. It's too far off again right away instead, so it bounces
 * back and forth every tick, which is faster than a hand can shake a mouse that far.
 */
@CheckData(name = "AimSnap", stableKey = "grim.aim.snap", description = "Repeatedly snapped back to the center of a hitbox")
public class AimSnap extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("[snaps|bounces]={uint}/{uint}");

    // How much a turn has to differ from the ones before and after it, in degrees and as a part of the turn
    private static final double MIN_JUMP = 2;
    private static final double MIN_JUMP_PART = 0.9;
    // With low FPS the look stays exactly the same for a few ticks, and then makes up for it at once
    private static final double MIN_MOVEMENT = 0.01;
    private static final double MIN_BOUNCE = 1;
    // Bigger turns go to a new target, or away from this one
    private static final double MAX_TURN = 60;
    private static final double MAX_OFF_TARGET = 30;
    // How far from the center it can land, with the noise
    private static final double MAX_YAW_ERROR = 2;
    private static final double MAX_PITCH_ERROR = 1.3;
    // How far ahead of the target it can aim
    private static final int MAX_TICKS_AHEAD = 3;

    static final int WINDOW = 20;
    static final int SNAPS_TO_FLAG = 16;
    static final int BOUNCE_WINDOW = 40;
    static final int BOUNCES_TO_FLAG = 9;
    private static final int TARGET_TICKS = 30;

    private int targetId;
    private int ticksSinceAttack = TARGET_TICKS;
    // The last ticks, the newest first
    private @Nullable Tick last, older, oldest;
    // The last snaps, one bit each, set if it landed on the target
    private int snaps;
    // The last ticks, one bit each, set if the turn went against the ones before and after it
    private long bounces;

    public AimSnap(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.ATTACK) {
            onAttack(new WrapperPlayClientAttack(event).getEntityId());
        } else if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity packet = new WrapperPlayClientInteractEntity(event);
            if (packet.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) onAttack(packet.getEntityId());
        } else if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            onTickEnd();
        } else if (player.packetStateData.lastPacketWasTeleport && isFlying(event.getPacketType())) {
            forgetTicks(); // The server moved or turned the player
        }
    }

    private void onAttack(int entityId) {
        if (targetId != entityId) {
            targetId = entityId;
            forgetTicks();
        }
        ticksSinceAttack = 0;
    }

    private void onTickEnd() {
        PacketEntity target = player.compensatedEntities.entityMap.get(targetId);
        if (ticksSinceAttack >= TARGET_TICKS || player.inVehicle() || target == null || !target.isLivingEntity || target.isDead) {
            forgetTicks();
            return;
        }

        ticksSinceAttack++;
        onTick(new Vector3d(player.x, player.y + player.getPossibleEyeHeights()[0], player.z),
                AimCenter.center(target.getPossibleCollisionBoxes()), player.yaw, player.pitch);
    }

    private void forgetTicks() {
        last = older = oldest = null;
    }

    void onTick(Vector3d eye, Vector3d target, double yaw, double pitch) {
        Tick now = new Tick(eye, target, yaw, pitch);
        if (oldest != null) check(older.turnFrom(oldest), last.turnFrom(older), now.turnFrom(last));

        oldest = older;
        older = last;
        last = now;
    }

    private void check(Turn before, Turn turn, Turn after) {
        boolean turned = turn.size() >= MIN_JUMP && turn.size() <= MAX_TURN
                && Math.abs(AimCenter.wrap(last.yaw - yawTo(last.eye, last.target))) <= MAX_OFF_TARGET;
        boolean bounced = turned && turn.isAgainst(before) && turn.isAgainst(after);
        bounces = (bounces << 1 | (bounced ? 1 : 0)) & (1L << BOUNCE_WINDOW) - 1;

        boolean snapped = false;
        if (turned && turn.isAlone(before, after)) {
            snapped = isOnTarget(last.eye, older.target, last.target, last.yaw, last.pitch);
            snaps = (snaps << 1 | (snapped ? 1 : 0)) & (1 << WINDOW) - 1;
        }

        if (snapped && Integer.bitCount(snaps) >= SNAPS_TO_FLAG) {
            onSnapped(V.write(verbose()).bool(true).uint(Integer.bitCount(snaps)).uint(WINDOW));
        } else if (bounced && Long.bitCount(bounces) >= BOUNCES_TO_FLAG) {
            onSnapped(V.write(verbose()).bool(false).uint(Long.bitCount(bounces)).uint(BOUNCE_WINDOW));
        } else if (turned) {
            reward();
        }
    }

    private void onSnapped(Verbose.Writer details) {
        if (flag(details) && shouldModifyPackets()) player.checkManager.get(AttackBlocker.class).onCombatFlag();
    }

    /**
     * @param before where the target was a tick ago
     * @return whether the look goes to the center of the target, or to where it will be within the next ticks
     */
    @Contract(pure = true)
    static boolean isOnTarget(Vector3d eye, Vector3d before, Vector3d target, double yaw, double pitch) {
        double centerYaw = yawTo(eye, target);
        double yawError = AimCenter.wrap(yaw - centerYaw);
        double ahead = AimCenter.wrap(centerYaw - yawTo(eye, before)) * MAX_TICKS_AHEAD;
        if (yawError < Math.min(0, ahead) - MAX_YAW_ERROR || yawError > Math.max(0, ahead) + MAX_YAW_ERROR) return false;

        double x = target.getX() - eye.getX();
        double z = target.getZ() - eye.getZ();
        if (AimCenter.pitchError(target, eye, Math.hypot(x, z), (float) pitch) <= MAX_PITCH_ERROR) return true;

        double pathX = target.getX() - before.getX();
        double pathZ = target.getZ() - before.getZ();
        double length = Math.hypot(pathX, pathZ);
        return length > 0.03 && AimCenter.pathError(target, pathX / length, pathZ / length, eye, (float) yaw, (float) pitch) <= MAX_PITCH_ERROR;
    }

    @Contract(pure = true)
    private static double yawTo(Vector3d eye, Vector3d target) {
        return Math.toDegrees(Math.atan2(eye.getX() - target.getX(), target.getZ() - eye.getZ()));
    }

    private record Tick(Vector3d eye, Vector3d target, double yaw, double pitch) {
        private Turn turnFrom(Tick before) {
            return new Turn(AimCenter.wrap(yaw - before.yaw), pitch - before.pitch);
        }
    }

    private record Turn(double yaw, double pitch) {
        private double size() {
            return Math.hypot(yaw, pitch);
        }

        private double distance(Turn other) {
            return Math.hypot(yaw - other.yaw, pitch - other.pitch);
        }

        private boolean isAgainst(Turn other) {
            return other.size() >= MIN_BOUNCE && yaw * other.yaw + pitch * other.pitch < 0;
        }

        /**
         * @return whether this turn is on its own, instead of a part of a longer movement of the mouse
         */
        private boolean isAlone(Turn before, Turn after) {
            return Math.min(before.size(), after.size()) > MIN_MOVEMENT
                    && Math.min(distance(before), distance(after)) >= Math.max(MIN_JUMP, MIN_JUMP_PART * size());
        }
    }
}
