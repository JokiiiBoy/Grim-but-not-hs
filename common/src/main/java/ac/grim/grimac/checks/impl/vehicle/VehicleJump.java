package ac.grim.grimac.checks.impl.vehicle;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.IntToObjectPair;
import ac.grim.grimac.utils.data.packetentity.JumpableEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import org.jetbrains.annotations.Contract;

/**
 * The strength of a horse's jump only depends on how many ticks the jump key was held for, and the client tells us when
 * it is pressed and released.
 */
@CheckData(name = "VehicleJump", stableKey = "grim.vehicle.jump_strength", description = "Jumped with a strength that doesn't match how long the jump key was held")
public class VehicleJump extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("boost={sint}, expected={sint}, held={uint}");

    // The tick the key was pressed in counts, but doesn't charge the jump
    private int heldTicks;
    // Whether the jump was charging the whole time the key was held
    private boolean charging;

    public VehicleJump(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell which keys they press
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            EntityType vehicle = player.getVehicleType();
            // Others have a cooldown, during which the jump doesn't charge
            onTick(player.packetStateData.knownInput.jump(), vehicle != null
                    && EntityTypes.isTypeInstanceOf(vehicle, EntityTypes.ABSTRACT_HORSE)
                    && !EntityTypes.isTypeInstanceOf(vehicle, EntityTypes.CAMEL));
        } else if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            if (action.getAction() != WrapperPlayClientEntityAction.Action.START_JUMPING_WITH_HORSE) return;

            int boost = action.getJumpBoost();
            if (!isPossible(boost) && flag(V.write(verbose()).sint(boost).sint(boost(heldTicks - 1)).uint(heldTicks)) && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                // Don't predict the jump either, so that the player gets set back
                IntToObjectPair<JumpableEntity> jump = player.vehicleData.pendingJumps.peekLast();
                if (jump != null && jump.first() == boost) player.vehicleData.pendingJumps.removeLast();
            }
        }
    }

    void onTick(boolean jump, boolean onHorse) {
        if (!jump) {
            heldTicks = 0;
            charging = true;
        } else {
            heldTicks++;
            charging &= onHorse;
        }
    }

    boolean isPossible(int boost) {
        int ticks = heldTicks - 1;
        if (charging) {
            // One tick of tolerance
            return boost == boost(ticks) || boost == boost(ticks - 1) || boost == boost(ticks + 1);
        }

        // It may have charged for any part of the time
        for (int i = 0; i <= ticks + 1; i++) {
            if (boost == boost(i)) return true;
        }
        return false;
    }

    /**
     * @return the strength after charging for this many ticks, which is the highest after 10
     */
    @Contract(pure = true)
    static int boost(int ticks) {
        if (ticks <= 0) return 0;
        float scale = ticks < 10 ? ticks * 0.1F : 0.8F + 2.0F / (ticks - 9) * 0.1F;
        return (int) Math.floor(scale * 100.0F);
    }
}
