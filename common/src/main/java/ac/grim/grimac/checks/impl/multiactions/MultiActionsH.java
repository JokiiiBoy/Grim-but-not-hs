package ac.grim.grimac.checks.impl.multiactions;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

/**
 * The client has to open an inventory to click in it, and tells the server when it closes it again. In between, the mouse
 * can't turn the player, attack, mine or use items. Cheats that sort the inventory or put on armor click without opening
 * it, so the player just goes on with all of that.
 */
@CheckData(name = "MultiActionsH", stableKey = "grim.multiactions.act_with_open_inventory", description = "Turned or clicked in the world with an open inventory")
public class MultiActionsH extends Check implements PacketReceiveListener, PacketSendListener {
    private static final Verbose V = Verbose.of("clicks={uint}");

    static final int CLICKS_TO_FLAG = 3;
    static final int FORGET_TICKS = 600;
    private static final int BLOCK_CLICK_TICKS = 100;

    private boolean isOpen, hasTicked;
    private int clicks, ticksSinceClick;
    private int blockClickTicks;
    private float lastYaw, lastPitch;

    public MultiActionsH(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell when their ticks end
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (type == PacketType.Play.Client.CLICK_WINDOW) {
            onClick();
            if (blockClickTicks > 0 && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        } else if (type == PacketType.Play.Client.CLOSE_WINDOW) {
            onClosed();
        } else if (type == PacketType.Play.Client.ATTACK || type == PacketType.Play.Client.INTERACT_ENTITY
                || type == PacketType.Play.Client.USE_ITEM || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                || type == PacketType.Play.Client.PLAYER_DIGGING
                && new WrapperPlayClientPlayerDigging(event).getAction() == DiggingAction.START_DIGGING) {
            onAction();
        } else if (type == PacketType.Play.Client.PLAYER_INPUT) {
            // All keys are let go when an inventory opens
            if (player.packetStateData.knownInput.moving()) onAction();
        } else if (type == PacketType.Play.Client.CLIENT_TICK_END) {
            if (blockClickTicks > 0) blockClickTicks--;
            if ((player.yaw != lastYaw || player.pitch != lastPitch) && !player.inVehicle()) onAction();
            lastYaw = player.yaw;
            lastPitch = player.pitch;
            onTickEnd();
        } else if (player.packetStateData.lastPacketWasTeleport) {
            lastYaw = player.yaw; // The server turned the player
            lastPitch = player.pitch;
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PacketTypeCommon type = event.getPacketType();
        // These close or replace the inventory, or turn the player, and the client doesn't answer
        if (type == PacketType.Play.Server.CLOSE_WINDOW || type == PacketType.Play.Server.OPEN_WINDOW
                || type == PacketType.Play.Server.OPEN_HORSE_WINDOW || type == PacketType.Play.Server.OPEN_SIGN_EDITOR
                || type == PacketType.Play.Server.OPEN_BOOK || type == PacketType.Play.Server.SHOW_DIALOG
                || type == PacketType.Play.Server.RESPAWN || type == PacketType.Play.Server.DEATH_COMBAT_EVENT
                || type == PacketType.Play.Server.FACE_PLAYER || type == PacketType.Play.Server.PLAYER_ROTATION
                || type == PacketType.Play.Server.CAMERA) {
            // They can still click until it arrives
            int transaction = player.lastTransactionSent.get();
            player.latencyUtils.addRealTimeTask(transaction, this::onClosed);
            player.latencyUtils.addRealTimeTask(transaction + 1, this::onClosed);
        }
    }

    void onClick() {
        isOpen = true;
        hasTicked = false;
    }

    void onClosed() {
        isOpen = false;
    }

    // The tick of the click can still have a turn from before they opened it
    void onTickEnd() {
        hasTicked = true;
        if (++ticksSinceClick >= FORGET_TICKS) {
            ticksSinceClick = 0;
            clicks = 0;
        }
    }

    void onAction() {
        if (!isOpen || !hasTicked) return;
        isOpen = false; // Only count each click once
        ticksSinceClick = 0;
        if (++clicks >= CLICKS_TO_FLAG && flag(V.write(verbose()).uint(clicks))) blockClickTicks = BLOCK_CLICK_TICKS;
    }
}
