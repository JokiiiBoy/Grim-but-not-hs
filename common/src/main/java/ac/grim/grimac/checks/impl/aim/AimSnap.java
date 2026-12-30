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
 * <p>
 * Killauras that turn at the speed of recorded mouse movements stop part of the way instead of at the center. The turn is
 * still a single tick long, and goes straight towards the exact center.
 * <p>
 * They also follow the height of the center when someone jumps or gets knocked up, by going a big part of the way every
 * tick. People react later than that, and mostly don't move their aim up and down at all.
 */
@CheckData(name = "AimSnap", stableKey = "grim.aim.snap", description = "Repeatedly snapped back to the center of a hitbox")
public class AimSnap extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("[snaps|bounces]={uint}/{uint}")
            .or("turns to center={uint}/{uint} (still being tested)")
            .or("height followed={uint}/{uint} (still being tested)");
    private static final int KIND_SNAP = 0;
    private static final int KIND_TOWARDS = 1;
    private static final int KIND_FOLLOWED = 2;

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
    // How far the line of a turn can pass by the center, and how much of the way there it has to go at least and at most
    private static final double MAX_MISS = 1;
    private static final double MIN_WAY = 0.4;
    private static final double MAX_WAY = 1.25;
    // How far the pitch has to be off, and how much of that it has to make up for within the tick at least and at most
    private static final double MIN_PITCH_OFF = 6;
    private static final double MIN_FOLLOWED = 0.35;
    private static final double MAX_FOLLOWED = 1.4;

    static final int WINDOW = 20;
    static final int SNAPS_TO_FLAG = 16;
    static final int TOWARDS_TO_FLAG = 17;
    static final int BOUNCE_WINDOW = 40;
    static final int BOUNCES_TO_FLAG = 9;
    static final int FOLLOW_WINDOW = 40;
    static final int FOLLOWS_TO_FLAG = 30;
    private static final int TARGET_TICKS = 30;

    private int targetId;
    private int ticksSinceAttack = TARGET_TICKS;
    // The last ticks, the newest first
    private @Nullable Tick last, older, oldest;
    // The last snaps, one bit each, set if it landed on the target
    private int snaps;
    // The same, but set if it went straight towards the target
    private int towards;
    // The last ticks, one bit each, set if the turn went against the ones before and after it
    private long bounces;
    // The last ticks that started with the pitch too far off, one bit each, set if it went back to the center
    private long follows;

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

        boolean snapped = false, wentTowards = false;
        if (turned && turn.isAlone(before, after)) {
            snapped = isOnTarget(last.eye, older.target, last.target, last.yaw, last.pitch);
            snaps = (snaps << 1 | (snapped ? 1 : 0)) & (1 << WINDOW) - 1;
            wentTowards = isTowardsTarget(older, last);
            towards = (towards << 1 | (wentTowards ? 1 : 0)) & (1 << WINDOW) - 1;
        }

        boolean followed = false;
        double pitchOff = pitchTo(last.eye, last.target) - older.pitch;
        if (Math.abs(pitchOff) >= MIN_PITCH_OFF && Math.abs(AimCenter.wrap(last.yaw - yawTo(last.eye, last.target))) <= MAX_OFF_TARGET) {
            double part = turn.pitch / pitchOff;
            followed = part >= MIN_FOLLOWED && part <= MAX_FOLLOWED;
            follows = (follows << 1 | (followed ? 1 : 0)) & (1L << FOLLOW_WINDOW) - 1;
        }

        if (snapped && Integer.bitCount(snaps) >= SNAPS_TO_FLAG) {
            onSnapped(V.write(verbose(), KIND_SNAP).bool(true).uint(Integer.bitCount(snaps)).uint(WINDOW));
        } else if (bounced && Long.bitCount(bounces) >= BOUNCES_TO_FLAG) {
            onSnapped(V.write(verbose(), KIND_SNAP).bool(false).uint(Long.bitCount(bounces)).uint(BOUNCE_WINDOW));
        } else if (wentTowards && Integer.bitCount(towards) >= TOWARDS_TO_FLAG) {
            onSnapped(V.write(verbose(), KIND_TOWARDS).uint(Integer.bitCount(towards)).uint(WINDOW));
        } else if (followed && Long.bitCount(follows) >= FOLLOWS_TO_FLAG) {
            onSnapped(V.write(verbose(), KIND_FOLLOWED).uint(Long.bitCount(follows)).uint(FOLLOW_WINDOW));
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

    /**
     * @return whether the turn between two ticks goes straight to the center of the target, or to where it will be within
     * the next ticks. It doesn't have to get all the way there
     */
    @Contract(pure = true)
    static boolean isTowardsTarget(Tick from, Tick to) {
        double centerYaw = yawTo(to.eye, to.target);
        double targetTurn = AimCenter.wrap(centerYaw - yawTo(from.eye, from.target));
        double yaw = AimCenter.wrap(to.yaw - from.yaw);
        double pitch = to.pitch - from.pitch;
        double size = Math.hypot(yaw, pitch);
        double offPitch = pitchTo(to.eye, to.target) - from.pitch;

        for (int ticks = 0; ticks <= MAX_TICKS_AHEAD; ticks++) {
            double offYaw = AimCenter.wrap(centerYaw - from.yaw) + ticks * targetTurn;
            double miss = Math.abs(yaw * offPitch - pitch * offYaw) / size;
            double way = (yaw * offYaw + pitch * offPitch) / size;
            if (miss <= MAX_MISS && size >= way * MIN_WAY && size <= way * MAX_WAY + 1) return true;
        }
        return false;
    }

    @Contract(pure = true)
    private static double pitchTo(Vector3d eye, Vector3d target) {
        return Math.toDegrees(Math.atan2(eye.getY() - target.getY(), Math.hypot(target.getX() - eye.getX(), target.getZ() - eye.getZ())));
    }

    @Contract(pure = true)
    private static double yawTo(Vector3d eye, Vector3d target) {
        return Math.toDegrees(Math.atan2(eye.getX() - target.getX(), target.getZ() - eye.getZ()));
    }

    record Tick(Vector3d eye, Vector3d target, double yaw, double pitch) {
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
