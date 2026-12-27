package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Stops players from attacking while they keep flagging combat checks. A few flags in a short time are needed, so that
 * a single false one doesn't cost anyone a hit. Attacks that are stopped are still checked, and every flag they cause
 * makes it last longer.
 */
public class AttackBlocker extends GrimProcessor implements PacketReceiveListener {
    static final int FLAGS_TO_BLOCK = 4;
    static final long FLAG_WINDOW = (long) 10e9;
    static final long BLOCK_TIME = (long) 5e9;

    private final Deque<Long> flags = new ArrayDeque<>();
    private boolean blocked;
    private long blockedUntil;

    public AttackBlocker(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!isAttack(event) || !isBlocked(System.nanoTime()) || player.disableGrim || player.noModifyPacketPermission) return;
        event.setCancelled(true);
        player.onPacketCancel();
    }

    private static boolean isAttack(PacketReceiveEvent event) {
        return event.getPacketType() == PacketType.Play.Client.ATTACK
                || event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK;
    }

    /**
     * To be called when a combat check flagged
     */
    public void onCombatFlag() {
        onCombatFlag(System.nanoTime());
    }

    void onCombatFlag(long now) {
        flags.addLast(now);
        while (now - flags.getFirst() > FLAG_WINDOW || flags.size() > FLAGS_TO_BLOCK) flags.removeFirst();
        if (flags.size() == FLAGS_TO_BLOCK || isBlocked(now)) {
            blocked = true;
            blockedUntil = now + BLOCK_TIME;
        }
    }

    boolean isBlocked(long now) {
        return blocked && now - blockedUntil < 0;
    }
}
