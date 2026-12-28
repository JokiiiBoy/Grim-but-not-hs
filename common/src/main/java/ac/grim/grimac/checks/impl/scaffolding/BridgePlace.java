package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.math.GrimMath;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3i;

/**
 * Someone who bridges at full speed without sneaking has about 1.4 ticks for each block, between when they can see the
 * side of the last one and when they fall. People hit that by clicking fast, so most of their clicks do nothing, or they
 * sneak. A scaffold needs exactly one click for each block, every time.
 * <p>
 * Some also have to look somewhere else for every block. They turn right after a block, and don't move the mouse at all
 * until the next one.
 */
@CheckData(name = "BridgePlace", stableKey = "grim.scaffolding.bridge_place", description = "Bridged with perfect timing")
public class BridgePlace extends Check implements BlockPlaceListener, PacketReceiveListener {
    private static final Verbose V = Verbose.of("perfect={uint}, turned={uint}");

    static final int PERFECT_TO_FLAG = 12;
    static final int TURNED_TO_FLAG = 5;
    // It takes 4.6 ticks to walk a block
    private static final int MAX_TICKS_BETWEEN = 6;
    private static final int TURN_TICKS = 2;
    private static final double MIN_TURN = 0.5;
    private static final int BLOCK_PLACE_TICKS = 100;

    private int perfect, turned;
    private Vector3i lastBlock;
    private int ticks;
    private boolean hasSneaked, hasTurned, hasTurnedLate;
    private double lastYaw, lastPitch;
    private int blockPlaceTicks;

    public BridgePlace(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            if (blockPlaceTicks > 0) blockPlaceTicks--;
            onTick(player.yaw, player.pitch, player.isSneaking);
        } else if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            onUselessClick();
        }
    }

    @Override
    public void onBlockPlace(BlockPlace place) {
        if (blockPlaceTicks > 0 && shouldModifyPackets()) {
            place.resync();
            onUselessClick();
            return;
        }

        Vector3i block = new Vector3i(
                place.position.getX() + place.getFace().getModX(),
                place.position.getY(),
                place.position.getZ() + place.getFace().getModZ());
        // They stand over the edge, where there is no block below them yet
        if (place.isFaceHorizontal() && player.onGround && !player.inVehicle()
                && block.getX() == GrimMath.floor(player.x)
                && block.getY() == GrimMath.floor(player.y) - 1
                && block.getZ() == GrimMath.floor(player.z)) {
            onBridge(place.position, block);
        } else {
            onUselessClick();
        }
    }

    void onTick(double yaw, double pitch, boolean isSneaking) {
        ticks++;
        hasSneaked |= isSneaking;
        double turn = Math.hypot(Math.IEEEremainder(yaw - lastYaw, 360), pitch - lastPitch);
        if (ticks > TURN_TICKS) {
            hasTurnedLate |= turn > 0;
        } else {
            hasTurned |= turn >= MIN_TURN;
        }
        lastYaw = yaw;
        lastPitch = pitch;
    }

    void onUselessClick() {
        perfect = turned = 0;
        lastBlock = null;
    }

    void onBridge(Vector3i clicked, Vector3i placed) {
        if (clicked.equals(lastBlock) && ticks <= MAX_TICKS_BETWEEN && !hasSneaked) {
            perfect++;
            turned = hasTurned && !hasTurnedLate ? turned + 1 : 0;
        } else {
            perfect = turned = 0;
        }

        lastBlock = placed;
        ticks = 0;
        hasSneaked = hasTurned = hasTurnedLate = false;

        if (perfect >= PERFECT_TO_FLAG || turned >= TURNED_TO_FLAG) {
            if (flag(V.write(verbose()).uint(perfect).uint(turned))) blockPlaceTicks = BLOCK_PLACE_TICKS;
        }
    }
}
