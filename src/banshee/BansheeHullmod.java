package banshee;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;

public class BansheeHullmod extends BaseHullMod {
    @Override
    public String getDescriptionParam(int index, HullSize hullSize) {
        if (index == 0) return "+2";
        if (index == 1) return "12%";
        if (index == 2) return "24%";
        if (index == 3) return "10%";
        if (index == 4) return "5";
        return null;
    }
}
