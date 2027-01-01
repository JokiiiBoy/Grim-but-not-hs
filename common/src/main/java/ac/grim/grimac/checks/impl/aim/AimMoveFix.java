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
import com.github.retrooper.packetevents.protocol.player.GameMode;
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
    // Mashing the keys while turning fast undoes a few ticks of a turn by chance
    static final int SCORE_TO_FLAG = 12;
    private static final int MAX_SCORE = 16;
    // The keys are at most this far from where the player wants to go, with a bit of room for rounding
    private static final double MAX_KEY_ERROR = 23;
    private static final int BLOCK_PLACE_TICKS = 100;

    private int score;
    // Some cheats choose the keys before they turn in the same tick, so they undo the turn one tick late. That doesn't
    // change in the middle of a turn.
    private final Timing sameTick = new Timing(), tickLate = new Timing();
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
            onTick(player.yaw, player.inVehicle() || player.gamemode == GameMode.SPECTATOR ? Double.NaN : keyDirection(player.packetStateData.knownInput));
        } else if (player.packetStateData.lastPacketWasTeleport && isFlying(event.getPacketType())) {
            lastYaw = Double.NaN; // The server turned the player
        }
    }

    void onTick(double yaw, double keys) {
        double turn = wrap(yaw - lastYaw);
        double keyTurn = wrap(keys - lastKeys);
        boolean flagged = false;

        // Checked one tick after the turn, when both timings are known
        if (Math.abs(lastTurn) >= MIN_TURN && !Double.isNaN(lastKeyTurn) && !Double.isNaN(keyTurn)) {
            boolean halfTurn = Math.abs(lastTurn) > HALF_TURN;
            if (sameTick.undoes(lastTurn, lastKeyTurn) | tickLate.undoes(lastTurn, keyTurn)) {
                score = Math.min(score + (halfTurn ? 1 : 2), MAX_SCORE);
                flagged = score >= SCORE_TO_FLAG;
            } else {
                score = Math.max(score - (halfTurn ? 3 : 4), 0);
                startTurn();
            }
        } else {
            startTurn();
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

    private void startTurn() {
        sameTick.startTurn();
        tickLate.startTurn();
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

    /**
     * Cheats keep walking in the same direction for the whole turn, as close as the 8 directions of the keys allow.
     */
    private static final class Timing {
        // Where the player can want to go if the keys undid every tick of this turn, relative to where the keys go now
        private double min, max;

        private Timing() {
            startTurn();
        }

        /**
         * @return whether the keys undid this tick of the turn, and every tick of it before
         */
        private boolean undoes(double turn, double keyTurn) {
            double moved = wrap(turn + keyTurn);
            min = Math.max(min - moved, -MAX_KEY_ERROR);
            max = Math.min(max - moved, MAX_KEY_ERROR);
            if (Math.abs(keyTurn) > 1 && min <= max) return true;
            min = Double.POSITIVE_INFINITY; // Not for the rest of this turn
            return false;
        }

        private void startTurn() {
            min = -MAX_KEY_ERROR;
            max = MAX_KEY_ERROR;
        }
    }
}
