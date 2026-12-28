package ac.grim.grimac.checks.impl.packetorder;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;

/**
 * The client tells which slot is selected once per tick, and again only when it's about to use the item. Cheats switch to
 * another slot and back at once to make the server stop using an item. With lucky timing a person could do that as well,
 * but not a few times in a row.
 */
@CheckData(name = "PacketOrderQ", stableKey = "grim.packetorder.slot_round_trip", description = "Repeatedly switched to another slot and back at once")
public class PacketOrderQ extends Check implements PacketReceiveListener {
    private static final int SWAPS_TO_FLAG = 3;
    private static final int MAX_TICKS_BETWEEN = 20;

    private int slot = -1;
    // The slot before the last switch, if nothing else was sent since then
    private int slotBefore = -1;
    private int swaps, ticksSinceSwap;

    public PacketOrderQ(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            onSlot(new WrapperPlayClientHeldItemChange(event).getSlot());
        } else if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            onTickEnd();
        } else if (!isTransaction(event.getPacketType()) && !isAsync(event.getPacketType())) {
            onOtherPacket();
        }
    }

    void onSlot(int newSlot) {
        if (slotBefore != -1 && newSlot == slotBefore && newSlot != slot) {
            swaps = ticksSinceSwap <= MAX_TICKS_BETWEEN ? swaps + 1 : 1;
            ticksSinceSwap = 0;
            if (swaps >= SWAPS_TO_FLAG) flag();
        }
        slotBefore = slot;
        slot = newSlot;
    }

    void onTickEnd() {
        slotBefore = -1;
        ticksSinceSwap++;
    }

    void onOtherPacket() {
        slotBefore = -1;
    }
}
