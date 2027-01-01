package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;

/**
 * Crystal auras turn to a crystal or its block and click it within the same tick, then turn to the next one. A hand needs
 * longer to speed up, stop and turn around, and people click when they get there, not on the way.
 */
@CheckData(name = "CrystalPlace", stableKey = "grim.combat.crystal_place", description = "Clicked end crystals during turns that are a single tick long")
public class CrystalPlace extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("turns={uint}/{uint}");

    static final int WINDOW = 16;
    static final int TURNS_TO_FLAG = 15;
    private static final double MIN_TURN = 8;
    // How much of the turn has to be new, compared to the ticks before and after it
    private static final double MIN_CHANGE = 0.75;

    private boolean isClick, wasClick;
    private float lastYaw, lastPitch;
    // The turns of the last two ticks
    private double yaw1, pitch1, yaw2, pitch2;
    // The last clicks, one bit each, set if they were made during such a turn
    private int turns;

    public CrystalPlace(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        var type = event.getPacketType();
        if (type == PacketType.Play.Client.ATTACK) {
            onAttack(new WrapperPlayClientAttack(event).getEntityId());
        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) onAttack(interact.getEntityId());
        } else if (type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            WrapperPlayClientPlayerBlockPlacement place = new WrapperPlayClientPlayerBlockPlacement(event);
            if (player.inventory.getItemInHand(place.getHand()).getType() == ItemTypes.END_CRYSTAL) isClick = true;
        } else if (type == PacketType.Play.Client.CLIENT_TICK_END) {
            onTick(player.yaw, player.pitch, isClick);
            isClick = false;
        }
    }

    private void onAttack(int entityId) {
        PacketEntity entity = player.compensatedEntities.entityMap.get(entityId);
        if (entity != null && entity.getType() == EntityTypes.END_CRYSTAL) isClick = true;
    }

    void onTick(float yaw, float pitch, boolean isClick) {
        double yaw0 = Math.IEEEremainder(yaw - lastYaw, 360), pitch0 = pitch - lastPitch;
        if (wasClick) {
            double turn = Math.hypot(yaw1, pitch1);
            onClick(turn >= MIN_TURN
                    && Math.hypot(yaw1 - yaw2, pitch1 - pitch2) >= turn * MIN_CHANGE
                    && Math.hypot(yaw1 - yaw0, pitch1 - pitch0) >= turn * MIN_CHANGE);
        }
        wasClick = isClick;
        lastYaw = yaw;
        lastPitch = pitch;
        yaw2 = yaw1;
        pitch2 = pitch1;
        yaw1 = yaw0;
        pitch1 = pitch0;
    }

    private void onClick(boolean isTurn) {
        turns = (turns << 1 | (isTurn ? 1 : 0)) & (1 << WINDOW) - 1;
        if (!isTurn || Integer.bitCount(turns) < TURNS_TO_FLAG) return;
        if (flag(V.write(verbose()).uint(Integer.bitCount(turns)).uint(WINDOW)) && shouldModifyPackets()) player.checkManager.get(AttackBlocker.class).onCombatFlag();
    }
}
