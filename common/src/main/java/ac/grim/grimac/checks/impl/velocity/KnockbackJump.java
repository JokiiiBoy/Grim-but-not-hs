package ac.grim.grimac.checks.impl.velocity;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;

/**
 * Jumping in the same tick as the knockback makes it smaller. People try to time that too, but they can't see the hit
 * coming every time, so they are often a tick early or late. Cheats always press the key in the right one.
 */
@CheckData(name = "KnockbackJump", stableKey = "grim.velocity.knockback_jump", description = "Jumped at the exact tick of the knockback too often")
public class KnockbackJump extends Check implements PacketReceiveListener, PacketSendListener {
    private static final Verbose V = Verbose.of("jumps={uint}/{uint}");

    static final int WINDOW = 16;
    static final int JUMPS_TO_FLAG = 14;
    private static final double MIN_KNOCKBACK = 0.1;

    private Vector3d knockback;
    private boolean wasOnGround, wasJumping;
    // The last knockbacks, one bit each, set if they jumped in that tick
    private int jumps;

    public KnockbackJump(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick(); // Older clients don't tell which keys they press
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.ENTITY_VELOCITY) return;
        WrapperPlayServerEntityVelocity velocity = new WrapperPlayServerEntityVelocity(event);
        if (velocity.getEntityId() != player.entityID) return;
        Vector3d vector = velocity.getVelocity();
        // KnockbackHandler sends one transaction before this packet, and one after it
        player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get() + 1, () -> knockback = vector);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.CLIENT_TICK_END) return;
        boolean isJumping = player.packetStateData.knownInput.jump();
        if (knockback != null && !player.inVehicle()) onKnockback(knockback, player.yaw, isJumping);
        knockback = null;
        wasOnGround = player.onGround;
        wasJumping = isJumping;
    }

    private void onKnockback(Vector3d knockback, float yaw, boolean isJumping) {
        // Only counts if they could start a jump, and it would have helped. That's when it comes from the front.
        double size = Math.hypot(knockback.x, knockback.z);
        if (!wasOnGround || wasJumping || knockback.y <= 0 || size < MIN_KNOCKBACK) return;
        double forward = (-Math.sin(Math.toRadians(yaw)) * knockback.x + Math.cos(Math.toRadians(yaw)) * knockback.z) / size;
        if (forward < -0.5) onChance(isJumping);
    }

    void onChance(boolean jumped) {
        jumps = (jumps << 1 | (jumped ? 1 : 0)) & (1 << WINDOW) - 1;
        if (jumped && Integer.bitCount(jumps) >= JUMPS_TO_FLAG) flag(V.write(verbose()).uint(Integer.bitCount(jumps)).uint(WINDOW));
    }
}
