package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.data.KnownInput;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import org.jetbrains.annotations.Contract;

import static com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying.isFlying;

/**
 * Cheats that turn the player without showing it, like scaffolds and killauras, have to change the movement keys so that
 * the player keeps moving where they want to. While they turn around, the keys go through every direction in between, and
 * undo each tick of the turn. A person who turns that fast holds the keys they held before, or goes straight to the
 * opposite one.
 */
@CheckData(name = "AimMoveFix", stableKey = "grim.aim.move_fix", description = "Changed movement keys to undo their turns", setback = 2)
public class AimMoveFix extends Check implements PacketReceiveListener, BlockPlaceListener {
    private static final Verbose V = Verbose.of("score={uint}");

    // The keys only have 8 directions, so a smaller turn may not need other keys
    static final double MIN_TURN = 30;
    // Someone who turns around at once can go straight to the opposite key too, so that says less
    static final double HALF_TURN = 120;
    static final int SCORE_TO_FLAG = 8;
    private static final int MAX_SCORE = 12;
    private static final int BLOCK_PLACE_TICKS = 100;

    private int score;
    // Some cheats choose the keys before they turn in the same tick, so they undo the turn one tick late
    private double lastYaw = Double.NaN, lastTurn = Double.NaN, lastKeys = Double.NaN, lastKeyTurn = Double.NaN;
    private int blockPlaceTicks;

    public AimMoveFix(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell which keys they press
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            if (blockPlaceTicks > 0) blockPlaceTicks--;
            onTick(player.yaw, player.inVehicle() ? Double.NaN : keyDirection(player.packetStateData.knownInput));
        } else if (player.packetStateData.lastPacketWasTeleport && isFlying(event.getPacketType())) {
            lastYaw = Double.NaN; // The server turned the player
        }
    }

    void onTick(double yaw, double keys) {
        double turn = wrap(yaw - lastYaw);
        double keyTurn = wrap(keys - lastKeys);
        boolean flagged = false;

        if (Math.abs(lastTurn) >= MIN_TURN && !Double.isNaN(lastKeyTurn) && !Double.isNaN(keyTurn)) {
            boolean halfTurn = Math.abs(lastTurn) > HALF_TURN;
            if (undoes(lastTurn, lastKeyTurn) || undoes(lastTurn, keyTurn)) {
                score = Math.min(score + (halfTurn ? 1 : 2), MAX_SCORE);
                flagged = score >= SCORE_TO_FLAG;
            } else {
                score = Math.max(score - (halfTurn ? 3 : 4), 0);
            }
        }

        if (flagged) {
            onCorrected();
        } else {
            reward();
        }

        lastYaw = yaw;
        lastTurn = turn;
        lastKeys = keys;
        lastKeyTurn = keyTurn;
    }

    private void onCorrected() {
        if (!flag(V.write(verbose()).uint(score))) return;
        blockPlaceTicks = BLOCK_PLACE_TICKS;
        if (shouldSetback()) player.checkManager.get(AimPath.class).setBackToStart();
    }

    @Override
    public void onBlockPlace(BlockPlace place) {
        if (blockPlaceTicks > 0 && shouldModifyPackets()) place.resync();
    }

    /**
     * @return whether the keys changed by the opposite of the turn, as close as their 8 directions allow
     */
    @Contract(pure = true)
    private static boolean undoes(double turn, double keyTurn) {
        return Math.abs(keyTurn) > 1 && Math.abs(wrap(turn + keyTurn)) <= 45;
    }

    /**
     * @return the direction the keys move the player in, relative to their look, or NaN if they don't
     */
    @Contract(pure = true)
    public static double keyDirection(KnownInput input) {
        int forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
        int right = (input.right() ? 1 : 0) - (input.left() ? 1 : 0);
        return forward == 0 && right == 0 ? Double.NaN : Math.toDegrees(Math.atan2(right, forward));
    }

    @Contract(pure = true)
    private static double wrap(double degrees) {
        return Math.IEEEremainder(degrees, 360);
    }
}
