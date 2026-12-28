package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.math.Vector3dm;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import org.jetbrains.annotations.Contract;

import java.util.ArrayList;
import java.util.List;

import static com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying.isFlying;

/**
 * The client sends which point of a block it clicked. It gets that point from its own ray trace, so it is always on the
 * line the player looks along. Scaffolds that make it up, like always the middle of the face, are next to that line.
 * The shape of the block doesn't matter for this.
 */
@CheckData(name = "CursorPlace", stableKey = "grim.scaffolding.cursor_place", description = "Clicked a point they weren't looking at")
public class CursorPlace extends Check implements BlockPlaceListener, PacketReceiveListener {
    private static final Verbose V = Verbose.of("distance={f64:%.3f}");

    // Vanilla is off by less than 0.001
    static final double MAX_DISTANCE = 0.1;
    private static final double SCORE_TO_FLAG = 2;
    private static final double MAX_SCORE = 4;
    private static final int TICKS_AFTER_TELEPORT = 3;
    private static final int BLOCK_PLACE_TICKS = 100;

    // The look of the tick they clicked in is only sent after the click
    private final List<Click> clicks = new ArrayList<>();
    private double score;
    private int ticksSinceTeleport;
    private int blockPlaceTicks;

    public CursorPlace(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onBlockPlace(BlockPlace place) {
        if (blockPlaceTicks > 0 && shouldModifyPackets()) place.resync();
        if (place.cursor == null || place.material == StateTypes.SCAFFOLDING || player.inVehicle() || !player.cameraEntity.isSelf()) return;

        clicks.add(new Click(new Vector3d(player.x, player.y, player.z), player.getPossibleEyeHeights().clone(), new Vector3d(
                place.position.getX() + place.cursor.getX(),
                place.position.getY() + place.cursor.getY(),
                place.position.getZ() + place.cursor.getZ())));
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            if (blockPlaceTicks > 0) blockPlaceTicks--;
            ticksSinceTeleport++;
            if (!clicks.isEmpty()) checkClicks();
        } else if (player.packetStateData.lastPacketWasTeleport && isFlying(event.getPacketType())) {
            ticksSinceTeleport = 0; // The server moved or turned the player
        }
    }

    private void checkClicks() {
        if (ticksSinceTeleport > TICKS_AFTER_TELEPORT) {
            Vector3dm look = ReachUtils.getLook(player, player.yaw, player.pitch);
            Vector3dm lastLook = ReachUtils.getLook(player, player.lastTickYaw, player.lastTickPitch);
            for (Click click : clicks) {
                double distance = Double.MAX_VALUE;
                for (double eyeHeight : click.eyeHeights) {
                    Vector3d eye = click.feet.add(0, eyeHeight, 0);
                    distance = Math.min(distance, Math.min(distanceToRay(eye, look, click.point), distanceToRay(eye, lastLook, click.point)));
                }
                onClick(distance);
            }
        }
        clicks.clear();
    }

    void onClick(double distance) {
        if (distance <= MAX_DISTANCE) {
            score = Math.max(0, score - 0.25);
            reward();
            return;
        }

        score = Math.min(MAX_SCORE, score + 1);
        if (score >= SCORE_TO_FLAG && flag(V.write(verbose()).f64(distance))) {
            blockPlaceTicks = BLOCK_PLACE_TICKS;
        }
    }

    /**
     * @param look the direction of the ray, with a length of 1
     */
    @Contract(pure = true)
    static double distanceToRay(Vector3d eye, Vector3dm look, Vector3d point) {
        double x = point.getX() - eye.getX();
        double y = point.getY() - eye.getY();
        double z = point.getZ() - eye.getZ();
        double along = Math.max(0, x * look.getX() + y * look.getY() + z * look.getZ());
        x -= look.getX() * along;
        y -= look.getY() * along;
        z -= look.getZ() * along;
        return Math.sqrt(x * x + y * y + z * z);
    }

    private record Click(Vector3d feet, double[] eyeHeights, Vector3d point) {}
}
