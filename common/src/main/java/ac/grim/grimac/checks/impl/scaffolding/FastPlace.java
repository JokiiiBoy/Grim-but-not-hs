package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

/**
 * Holding the use key uses the item every 4 ticks. Cheats remove that delay, so it's used exactly once in every tick.
 * People who click can be about as fast, but not that even: some ticks get no click, and others get two. At close to 20
 * clicks per second that can take a while, so this has to wait longer than it would for someone who only holds the key.
 */
@CheckData(name = "FastPlace", stableKey = "grim.scaffolding.fast_place", description = "Used an item in every tick")
public class FastPlace extends Check implements PacketReceiveListener, BlockPlaceListener {
    private static final Verbose V = Verbose.of("ticks={uint}");

    static final int TICKS_TO_FLAG = 60;
    // Flags again after this many more ticks
    private static final int REPEAT_TICKS = 20;
    private static final int BLOCK_PLACE_TICKS = 100;

    private int onBlock, inAir;
    private int streak;
    private int blockPlaceTicks;

    public FastPlace(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        // A single click tries both hands, and the air after the block, so count them on their own
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            if (new WrapperPlayClientPlayerBlockPlacement(event).getHand() == InteractionHand.MAIN_HAND) onBlock++;
        } else if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            if (new WrapperPlayClientUseItem(event).getHand() == InteractionHand.MAIN_HAND) inAir++;
        } else if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            if (blockPlaceTicks > 0) blockPlaceTicks--;
            onTick(Math.max(onBlock, inAir));
            onBlock = inAir = 0;
        }
    }

    void onTick(int uses) {
        if (uses != 1) {
            streak = 0;
            reward();
        } else if (++streak >= TICKS_TO_FLAG) {
            if (flag(V.write(verbose()).uint(streak))) blockPlaceTicks = BLOCK_PLACE_TICKS;
            streak = TICKS_TO_FLAG - REPEAT_TICKS;
        }
    }

    @Override
    public void onBlockPlace(BlockPlace place) {
        if (blockPlaceTicks > 0 && shouldModifyPackets()) place.resync();
    }
}
