package org.dreeam.leaf.config.modules.fixes.world;

import org.dreeam.leaf.config.*;
import org.dreeam.leaf.config.annotations.*;

@ConfigClassInfo(category = ConfigCategory.FIXES, name = "gameplay-fixes")
public final class Fixes implements WorldConfigModule {

    @ConfigInfo(name = "broadcast-crit-animations-as-the-entity-being-critted")
    public boolean broadcastCritAnimationsAsTheEntityBeingCritted = false;

    @ConfigInfo(name = "mc-238526")
    public boolean mc238526 = false;

    @ConfigInfo(name = "mc-121706")
    public boolean mc121706 = false;

    @ConfigInfo(name = "prevent-detector-rail-update-loops", comments = {
        "Stops detector rail shape changes from looping through rail junctions and causing update skipping.",
        "防止探测铁轨变形与道岔换向形成循环，导致更新跳略。"
    })
    public boolean preventDetectorRailUpdateLoops = false;
}
