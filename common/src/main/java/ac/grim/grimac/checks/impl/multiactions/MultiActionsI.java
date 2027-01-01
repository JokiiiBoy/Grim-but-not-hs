package ac.grim.grimac.checks.impl.multiactions;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

/**
 * People have to move their cursor from one slot to the next, and stop there, before they can click it. Cheats that
 * empty chests or sort inventories click slots that are far apart within a few ticks, over and over.
 */
@CheckData(name = "MultiActionsI", stableKey = "grim.multiactions.fast_inventory_clicks", description = "Clicked slots faster than a cursor can move")
public class MultiActionsI extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("fast={uint}/{uint}");

    private static final int COLUMNS = 9;
    static final int WINDOW = 16;
    static final int FAST_TO_FLAG = 6;
    private static final int BLOCK_CLICK_TICKS = 100;

    private int lastSlot = -1;
    private int ticks;
    // The last clicks, one bit each, set if the cursor couldn't get there in time
    private int clicks;
    private int blockClickTicks;

    public MultiActionsI(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            onClick(new WrapperPlayClientClickWindow(event).getSlot());
            if (blockClickTicks > 0 && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        } else if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            if (blockClickTicks > 0) blockClickTicks--;
            onTickEnd();
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            lastSlot = -1;
        }
    }

    void onTickEnd() {
        ticks++;
    }

    void onClick(int slot) {
        // A double click or a drag clicks many slots at once
        if (ticks == 0) {
            lastSlot = slot;
            return;
        }

        if (slot >= 0 && lastSlot >= 0) {
            double distance = Math.hypot(slot % COLUMNS - lastSlot % COLUMNS, slot / COLUMNS - lastSlot / COLUMNS);
            // The time to hit a target grows with the logarithm of its distance (Fitts's law). People need at least
            // twice as long as this
            boolean isFast = ticks < Math.log(distance + 1) / Math.log(2);
            clicks = (clicks << 1 | (isFast ? 1 : 0)) & (1 << WINDOW) - 1;
            if (isFast && Integer.bitCount(clicks) >= FAST_TO_FLAG) {
                if (flag(V.write(verbose()).uint(Integer.bitCount(clicks)).uint(WINDOW))) blockClickTicks = BLOCK_CLICK_TICKS;
            } else if (!isFast) {
                reward();
            }
        }
        lastSlot = slot;
        ticks = 0;
    }
}
