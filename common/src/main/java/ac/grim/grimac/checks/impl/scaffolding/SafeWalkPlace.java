package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.aim.AimMoveFix;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.math.GrimMath;
import ac.grim.grimac.utils.nmsutil.Collisions;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.attribute.Attributes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;

/**
 * The client only stops at an edge while sneaking. Cheats make it stop without sneaking, so the player holds a movement
 * key towards a drop, with nothing in the way, and still doesn't move there at all. Simulation only sees the small
 * part of a step right before the edge, and nothing after that, because a player who doesn't move sends no position.
 * <p>
 * Setting them back to where they stand would only help them, so they are moved over the edge like without the cheat.
 */
@CheckData(name = "SafeWalkPlace", stableKey = "grim.scaffolding.safe_walk", description = "Stopped at an edge without sneaking", setback = 2)
public class SafeWalkPlace extends Check implements PacketReceiveListener, BlockPlaceListener {
    private static final Verbose V = Verbose.of("ticks={uint}");

    static final int STOPS_TO_FLAG = 4;
    // One stop is forgotten after this many ticks without another one
    static final int FORGET_TICKS = 20;
    // The client lets go of sneak, and the server hears about it, in different ticks
    private static final int SNEAK_TICKS = 5;
    private static final int TELEPORT_TICKS = 5;
    private static final int BLOCK_PLACE_TICKS = 100;

    // The client goes back in steps of 0.05 until it stands on something, so one more step is over the edge
    private static final double EDGE_STEP = 0.0501;
    private static final double MIN_DIRECTION = 0.5;
    private static final double MAX_MOVEMENT = 1.0E-4;
    private static final double MIN_SPEED = 0.05;
    private static final double WALK_SPEED = 0.2;

    private double lastX, lastY, lastZ;
    private double lastKeys = Double.NaN;
    private int ticksSinceSneak, ticksSinceTeleport;
    private int stops, ticksSinceStop;
    private int blockPlaceTicks;

    public SafeWalkPlace(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell which keys they press
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.packetStateData.lastPacketWasTeleport) ticksSinceTeleport = 0;
        if (event.getPacketType() != PacketType.Play.Client.CLIENT_TICK_END) return;

        if (blockPlaceTicks > 0) blockPlaceTicks--;
        ticksSinceSneak = player.isSneaking || player.packetStateData.knownInput.shift() ? 0 : ticksSinceSneak + 1;
        ticksSinceTeleport++;
        double keys = AimMoveFix.keyDirection(player.packetStateData.knownInput);
        // They may not have moved yet in the tick they pressed the key
        onTick(keys == lastKeys && isStopped(keys));
        lastKeys = keys;
        lastX = player.x;
        lastY = player.y;
        lastZ = player.z;
    }

    void onTick(boolean isStopped) {
        if (!isStopped) {
            if (++ticksSinceStop >= FORGET_TICKS) {
                ticksSinceStop = 0;
                if (stops > 0) stops--;
            }
            reward();
            return;
        }

        ticksSinceStop = 0;
        if (++stops < STOPS_TO_FLAG) return;
        if (flag(V.write(verbose()).uint(stops))) {
            blockPlaceTicks = BLOCK_PLACE_TICKS;
            if (shouldSetback()) {
                double direction = Math.toRadians(player.yaw + lastKeys);
                player.getSetbackTeleportUtil().executeMovingSetback(-Math.sin(direction) * WALK_SPEED, Math.cos(direction) * WALK_SPEED);
            }
        }
        stops = 0;
    }

    @Override
    public void onBlockPlace(BlockPlace place) {
        if (blockPlaceTicks > 0 && shouldModifyPackets()) place.resync();
    }

    private boolean isStopped(double keys) {
        if (!player.onGround || !player.lastOnGround || player.y != lastY
                || ticksSinceSneak <= SNEAK_TICKS || ticksSinceTeleport <= TELEPORT_TICKS
                || player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead || player.isFlying || player.isGliding || player.wasTouchingWater || player.wasTouchingLava
                || player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(3)
                || player.getSetbackTeleportUtil().shouldBlockMovement()
                || player.compensatedEntities.self.getAttributeValue(Attributes.MOVEMENT_SPEED) < MIN_SPEED) {
            return false;
        }

        double direction = Math.toRadians(player.yaw + keys);
        return isStopped(-Math.sin(direction), player.x - lastX, true) || isStopped(Math.cos(direction), player.z - lastZ, false);
    }

    private boolean isStopped(double direction, double moved, boolean isX) {
        if (Math.abs(direction) < MIN_DIRECTION || Math.abs(moved) > MAX_MOVEMENT) return false;

        double step = Math.copySign(EDGE_STEP, direction);
        double x = isX ? step : 0;
        double z = isX ? 0 : step;
        // In from the other sides, so that the ground or a wall next to the player doesn't count as in the way
        double insetX = isX ? 0 : 1.0E-5;
        double insetZ = isX ? 1.0E-5 : 0;
        SimpleCollisionBox box = player.boundingBox;
        SimpleCollisionBox ahead = new SimpleCollisionBox(
                box.minX + insetX + x, box.minY + 1.0E-5, box.minZ + insetZ + z,
                box.maxX - insetX + x, box.maxY, box.maxZ - insetZ + z, false);
        int chunkX = GrimMath.floor(player.x + x) >> 4;
        int chunkZ = GrimMath.floor(player.z + z) >> 4;
        return player.compensatedWorld.getChunk(chunkX, chunkZ) != null
                && Collisions.canFallAtLeast(player, x, z, player.getMaxUpStep()) && Collisions.isEmpty(player, ahead);
    }
}
