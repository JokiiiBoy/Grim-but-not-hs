package ac.grim.grimac.utils.nmsutil;

import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.collisions.CollisionData;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.HitData;
import ac.grim.grimac.utils.math.GrimMath;
import ac.grim.grimac.utils.math.Vector3dm;
import com.github.retrooper.packetevents.protocol.attribute.Attributes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.Nullable;

/**
 * Checks for walls between the player and the block they click. Only full blocks count as walls, as the shape of other
 * blocks is less certain.
 */
@UtilityClass
public class WallSight {
    // Looks that only touch the edge of a wall may also go past it
    private static final double WALL_MARGIN = 0.03;

    /**
     * @return whether the player looks at the block, but there is a wall in front of it
     */
    public static boolean isLookBlocked(GrimPlayer player, Vector3i target) {
        SimpleCollisionBox box = new SimpleCollisionBox(target);
        double distance = player.compensatedEntities.self.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
        float[][] looks = {{player.yaw, player.pitch}, {player.lastTickYaw, player.pitch}, {player.lastTickYaw, player.lastTickPitch}};

        boolean blocked = false;
        for (double eyeHeight : player.getPossibleEyeHeights()) {
            Vector3d eye = new Vector3d(player.x, player.y + eyeHeight, player.z);
            if (ReachUtils.isVecInside(box, eye)) return false;

            for (float[] look : looks) {
                Vector3dm direction = ReachUtils.getLook(player, look[0], look[1]).multiply(distance);
                Vector3d end = eye.add(direction.getX(), direction.getY(), direction.getZ());
                Vector3d hit = ReachUtils.calculateIntercept(box, eye, end).first();
                if (hit == null) continue;
                if (!isBlocked(player, eye, hit, target)) return false;
                blocked = true;
            }
        }
        return blocked;
    }

    /**
     * @return whether no part of the block can be seen, so that it doesn't matter where the player looks
     */
    public static boolean isHidden(GrimPlayer player, Vector3i target) {
        for (double eyeHeight : player.getPossibleEyeHeights()) {
            Vector3d eye = new Vector3d(player.x, player.y + eyeHeight, player.z);
            if (canSee(player, eye, new SimpleCollisionBox(target), target)) return false;
        }
        return true;
    }

    /**
     * @return whether any of 27 points that are spread over the box can be seen
     */
    public static boolean canSee(GrimPlayer player, Vector3d eye, SimpleCollisionBox box, @Nullable Vector3i ignored) {
        if (ReachUtils.isVecInside(box, eye)) return true;
        for (int i = 0; i < 27; i++) {
            Vector3d point = new Vector3d(
                    GrimMath.lerp(i % 3 / 2.0, box.minX, box.maxX),
                    GrimMath.lerp(i / 3 % 3 / 2.0, box.minY, box.maxY),
                    GrimMath.lerp(i / 9 / 2.0, box.minZ, box.maxZ));
            if (!isBlocked(player, eye, point, ignored)) return true;
        }
        return false;
    }

    private static boolean isBlocked(GrimPlayer player, Vector3d from, Vector3d to, @Nullable Vector3i ignored) {
        return WorldRayTrace.traverseBlocks(player, from, to, (block, x, y, z) -> {
            if (!block.getType().isSolid()) return null;
            if (ignored != null && ignored.x == x && ignored.y == y && ignored.z == z) return null;
            if (!CollisionData.getData(block.getType()).getMovementCollisionBox(player, player.getClientVersion(), block, x, y, z).isFullBlock()) return null;

            SimpleCollisionBox wall = new SimpleCollisionBox(x, y, z, x + 1, y + 1, z + 1).expand(-WALL_MARGIN);
            // The client may be inside of a block that was just placed
            if (ReachUtils.isVecInside(wall, from)) return null;
            Vector3d hit = ReachUtils.calculateIntercept(wall, from, to).first();
            return hit == null ? null : new HitData(new Vector3i(x, y, z), Vector3dm.from(hit), null, block);
        }) != null;
    }
}
