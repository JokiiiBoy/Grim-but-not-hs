package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PostFlyingBlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.nmsutil.WallSight;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;

@CheckData(name = "WallPlace", stableKey = "grim.scaffolding.wall_place", description = "Used or placed a block through a wall")
public class WallPlace extends BlockPlaceCheck implements BlockPlaceListener, PostFlyingBlockPlaceListener {
    public WallPlace(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(BlockPlace place) {
        // The look isn't known until the end of the tick, so only stop it if no look could be right
        if (isExempt(place) || !WallSight.isLookBlocked(player, place.position) || !WallSight.isHidden(player, place.position)) return;
        if (flag() && shouldModifyPackets()) place.resync();
    }

    @Override
    public void onPostFlyingBlockPlace(BlockPlace place) {
        if (!isExempt(place) && WallSight.isLookBlocked(player, place.position)) flag();
    }

    private boolean isExempt(BlockPlace place) {
        return place.material == StateTypes.SCAFFOLDING || !player.cameraEntity.isSelf() || player.inVehicle();
    }
}
