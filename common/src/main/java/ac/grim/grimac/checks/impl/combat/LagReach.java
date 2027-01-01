package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.TrackerData;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.nmsutil.BoundingBoxSize;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.attribute.Attributes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * {@link Reach} believes the player about when packets arrived, so a cheat can hold them back while its target walks away
 * and still hit it where it was. To gain something it has to start with the packet in which the target leaves its reach.
 * Real lag starts at any time.
 */
@CheckData(name = "LagReach", stableKey = "grim.combat.lag_reach", description = "Delayed packets whenever a target left their reach")
public class LagReach extends Check implements PacketReceiveListener, PacketSendListener {
    private static final Verbose V = Verbose.of("delays={uint}/{uint}");

    private static final long MILLI = 1_000_000;
    static final int WINDOW = 10;
    static final int DELAYS_TO_FLAG = 9;
    // Without an answer, while the client still ticks
    private static final int DELAY_TICKS = 3;
    private static final long LEAVE_TIME = 110 * MILLI;
    private static final long TARGET_TIME = 3000 * MILLI;
    // Cheats start a little before the target is really out of reach
    private static final double MIN_LEAVE = 0.15, MAX_LEAVE = 0.1;

    private final Deque<Sent> sent = new ArrayDeque<>();
    private int target = -1;
    private long lastAttack;
    private int lastReceived, ticksSinceReceived;
    private double x, y, z;
    // The last delays, one bit each, set if the target left their reach at the start
    private int delays;
    private boolean isCheating; // Until the current delay ends

    public LagReach(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick();
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (target == -1 || event.getPacketType() != PacketType.Play.Server.PING) return;
        TrackerData data = player.compensatedEntities.getTrackedEntity(target);
        if (data == null) {
            target = -1;
            sent.clear();
            return;
        }
        sent.add(new Sent(player.lastTransactionSent.get(), System.nanoTime(), data.getX(), data.getY(), data.getZ()));
        while (sent.size() > 200) sent.removeFirst();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            onTickEnd();
        } else if (event.getPacketType() == PacketType.Play.Client.ATTACK) {
            onAttack(event, new WrapperPlayClientAttack(event).getEntityId());
        } else if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) onAttack(event, interact.getEntityId());
        }
    }

    private void onAttack(PacketReceiveEvent event, int entityId) {
        lastAttack = System.nanoTime();
        if (isCheating && shouldModifyPackets()) {
            event.setCancelled(true);
            player.onPacketCancel();
        }
        if (entityId == target) return;
        target = entityId;
        sent.clear();
    }

    private void onTickEnd() {
        int received = player.lastTransactionReceived.get();
        if (received != lastReceived) {
            lastReceived = received;
            ticksSinceReceived = 0;
            isCheating = false;
            x = player.x;
            y = player.y;
            z = player.z;
        } else if (++ticksSinceReceived == DELAY_TICKS && target != -1 && !player.inVehicle() && System.nanoTime() - lastAttack < TARGET_TIME) {
            onNoAnswer(received);
        }
    }

    private void onNoAnswer(int received) {
        PacketEntity entity = player.compensatedEntities.entityMap.get(target);
        if (entity == null || entity.isDead || !entity.isLivingEntity || entity.riding != null) return;

        while (!sent.isEmpty() && sent.getFirst().transaction < received) sent.removeFirst();
        Sent before = sent.peekFirst();
        if (before == null || before.transaction != received) return;

        double reach = player.compensatedEntities.self.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
        double start = getDistance(before, entity), farthest = start;
        boolean isSent = false;
        for (Sent next : sent) {
            if (next.time - before.time > LEAVE_TIME) break;
            if (next != before) isSent = true;
            farthest = Math.max(farthest, getDistance(next, entity));
        }
        if (isSent) onDelay(isLeaving(start, farthest, reach)); // Otherwise the server lags
    }

    static boolean isLeaving(double start, double farthest, double reach) {
        return start <= reach + MAX_LEAVE && farthest > reach - MIN_LEAVE && farthest - start > 0.02;
    }

    void onDelay(boolean isLeaving) {
        delays = (delays << 1 | (isLeaving ? 1 : 0)) & (1 << WINDOW) - 1;
        if (!isLeaving || Integer.bitCount(delays) < DELAYS_TO_FLAG) return;
        if (!flag(V.write(verbose()).uint(Integer.bitCount(delays)).uint(WINDOW))) return;
        isCheating = true;
        if (shouldModifyPackets()) player.checkManager.get(AttackBlocker.class).onCombatFlag();
    }

    private double getDistance(Sent sent, PacketEntity entity) {
        double scale = entity.getAttributeValue(Attributes.SCALE);
        double side = BoundingBoxSize.getWidth(player, entity) * scale / 2;
        double height = BoundingBoxSize.getHeight(player, entity) * scale;
        double eye = y + player.getEyeHeight();
        double distanceX = Math.max(0, Math.abs(x - sent.x) - side);
        double distanceY = Math.max(0, Math.max(sent.y - eye, eye - sent.y - height));
        double distanceZ = Math.max(0, Math.abs(z - sent.z) - side);
        return Math.sqrt(distanceX * distanceX + distanceY * distanceY + distanceZ * distanceZ);
    }

    private record Sent(int transaction, long time, double x, double y, double z) {}
}
