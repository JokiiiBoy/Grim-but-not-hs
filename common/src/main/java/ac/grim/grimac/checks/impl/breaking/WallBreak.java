package ac.grim.grimac.checks.impl.breaking;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockBreakListener;
import ac.grim.grimac.checks.type.PostFlyingBlockBreakListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockBreak;
import ac.grim.grimac.utils.nmsutil.WallSight;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;

@CheckData(name = "WallBreak", stableKey = "grim.breaking.wall_break", description = "Broke a block through a wall")
public class WallBreak extends Check implements BlockBreakListener, PostFlyingBlockBreakListener {
    public WallBreak(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockBreak(BlockBreak blockBreak) {
        // The look isn't known until the end of the tick, so only stop it if no look could be right
        if (isExempt(blockBreak) || !WallSight.isLookBlocked(player, blockBreak.position) || !WallSight.isHidden(player, blockBreak.position)) return;
        if (flag() && shouldModifyPackets()) blockBreak.cancel();
    }

    @Override
    public void onPostFlyingBlockBreak(BlockBreak blockBreak) {
        if (!isExempt(blockBreak) && WallSight.isLookBlocked(player, blockBreak.position)) flag();
    }

    private boolean isExempt(BlockBreak blockBreak) {
        return blockBreak.action == DiggingAction.CANCELLED_DIGGING || !player.cameraEntity.isSelf() || player.inVehicle();
    }
}
