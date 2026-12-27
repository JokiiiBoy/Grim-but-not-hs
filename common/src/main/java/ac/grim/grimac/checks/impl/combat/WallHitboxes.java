package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.player.GrimPlayer;

/**
 * Flagged by {@link Reach}
 */
@CheckData(name = "WallHitboxes", stableKey = "grim.combat.wall_hitboxes", description = "Hit an entity through a block")
public class WallHitboxes extends Check {
    public WallHitboxes(GrimPlayer player) {
        super(player);
    }
}
