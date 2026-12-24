package banshee;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

public class BansheePlugin extends BaseModPlugin {
    private static final Logger LOG = Global.getLogger(BansheePlugin.class);

    static final String FACTION = "tritachyon";
    static final String HULL = "banshee_banshee";
    static final String VARIANT = "banshee_banshee_Standard";
    static final String REVENANT = "revenant";
    static final String DOOM = "doom";
    static final String HANDLED = "$banshee_spawn_handled";
    static final String FX_ID = "banshee_fleet_effect";

    static final int LARGE_PHASE = 7;
    static final int MAX_BANSHEES = 2;

    static final float NPC_BURN_BONUS = 2f;
    static final float NPC_STEALTH_MULT = 0.88f;
    static final float FUEL_PERCENT_PER_BANSHEE = 12f;

    @Override
    public void onApplicationLoad() {
        LOG.info("BANSHEE: [plugin] onApplicationLoad");
    }

    @Override
    public void onGameLoad(boolean newGame) {
        try {
            FactionAPI tt = Global.getSector().getFaction(FACTION);
            if (tt != null) {
                tt.addKnownShip(HULL, false);
                tt.getHullFrequency().put(HULL, 1f);
                tt.clearShipRoleCache();
                LOG.info("BANSHEE: knows=" + tt.knowsShip(HULL)
                        + " hullFrequency=" + tt.getHullFrequency().get(HULL));
            } else {
                LOG.warn("BANSHEE: faction " + FACTION + " not found");
            }
            Global.getSector().addTransientScript(new BansheeFleetEffect());
            Global.getSector().addTransientListener(new SpawnListener());
            Global.getSector().addTransientScript(new ZigguratSweep());
        } catch (Throwable t) {
            LOG.error("BANSHEE: onGameLoad setup failed", t);
        }
    }

    static int countHull(CampaignFleetAPI fleet, String hullId) {
        int n = 0;
        for (FleetMemberAPI m : fleet.getFleetData().getMembersListCopy()) {
            if (m.isFighterWing()) continue;
            if (hullId.equals(m.getHullId())) n++;
        }
        return n;
    }

    static int countPhase(CampaignFleetAPI fleet) {
        int n = 0;
        for (FleetMemberAPI m : fleet.getFleetData().getMembersListCopy()) {
            if (!m.isFighterWing() && m.getHullSpec().isPhase()) n++;
        }
        return n;
    }

    static boolean hasRevenant(CampaignFleetAPI fleet) {
        return countHull(fleet, REVENANT) > 0;
    }

    static void applyBonus(CampaignFleetAPI fleet) {
        if (fleet == null || fleet.isPlayerFleet() || fleet.getFleetData() == null) return;
        int n = countHull(fleet, HULL);
        if (n > 0) {
            float fuelPct = n * FUEL_PERCENT_PER_BANSHEE;
            fleet.getStats().getFleetwideMaxBurnMod().modifyFlat(FX_ID, NPC_BURN_BONUS, "Deep phase travel");
            fleet.getStats().getDetectedRangeMod().modifyMult(FX_ID, NPC_STEALTH_MULT, "Deep phase emissions");
            fleet.getStats().getFuelUseNormalMult().modifyPercent(FX_ID, fuelPct, "Deep phase emissions");
            fleet.getStats().getFuelUseHyperMult().modifyPercent(FX_ID, fuelPct, "Deep phase emissions");
        } else {
            fleet.getStats().getFleetwideMaxBurnMod().unmodify(FX_ID);
            fleet.getStats().getDetectedRangeMod().unmodify(FX_ID);
            fleet.getStats().getFuelUseNormalMult().unmodify(FX_ID);
            fleet.getStats().getFuelUseHyperMult().unmodify(FX_ID);
        }
    }

    static boolean isZigguratAmbush(CampaignFleetAPI fleet) {
        if (fleet == null || fleet.isPlayerFleet() || fleet.getFleetData() == null) return false;
        try {
            for (String key : fleet.getMemoryWithoutUpdate().getKeys()) {
                if (key != null && key.toLowerCase().contains("ziggurat")) return true;
            }
        } catch (Throwable ignored) {
        }
        String name = fleet.getName();
        if (name != null && name.toLowerCase().contains("ziggurat")) return true;
        return fleet.getMemoryWithoutUpdate().getBoolean("$isZigguratMerc")
                || (countHull(fleet, DOOM) >= 3
                && countPhase(fleet) >= 6
                && fleet.getMemoryWithoutUpdate().getBoolean("entity_mission_important"));
    }

    static int desired(CampaignFleetAPI fleet) {
        if (isZigguratAmbush(fleet)) return 2;
        if (fleet.getFaction() == null || !FACTION.equals(fleet.getFaction().getId())) return 0;
        boolean phaseHeavy = countPhase(fleet) >= LARGE_PHASE;
        if (phaseHeavy) return 1;
        return 0;
    }

    static void setCount(CampaignFleetAPI fleet, int want) {
        if (want > MAX_BANSHEES) want = MAX_BANSHEES;
        if (want < 0) want = 0;

        List<FleetMemberAPI> banshees = new ArrayList<FleetMemberAPI>();
        for (FleetMemberAPI m : fleet.getFleetData().getMembersListCopy()) {
            if (!m.isFighterWing() && HULL.equals(m.getHullId())) banshees.add(m);
        }

        boolean changed = false;
        while (banshees.size() > want) {
            FleetMemberAPI extra = banshees.remove(banshees.size() - 1);
            fleet.getFleetData().removeFleetMember(extra);
            changed = true;
        }
        while (banshees.size() < want) {
            FleetMemberAPI added = fleet.getFleetData().addFleetMember(VARIANT);
            if (added == null) break;
            added.getRepairTracker().setCR(added.getRepairTracker().getMaxCR());
            banshees.add(added);
            changed = true;
        }
        if (!changed) return;

        fleet.getFleetData().setSyncNeeded();
        fleet.getFleetData().syncIfNeeded();
        fleet.getFleetData().sort();
        fleet.getMemoryWithoutUpdate().set(HANDLED, true);
        LOG.info("BANSHEE: " + fleet.getName() + " set to " + want
                + " ziggurat=" + isZigguratAmbush(fleet)
                + " revenant=" + hasRevenant(fleet)
                + " phase=" + countPhase(fleet));
    }

    static void handle(CampaignFleetAPI fleet) {
        if (fleet == null || fleet.isPlayerFleet() || fleet.getFleetData() == null) return;
        if (fleet.getMemoryWithoutUpdate().getBoolean(HANDLED)) {
            int have = countHull(fleet, HULL);
            if (have > MAX_BANSHEES) setCount(fleet, MAX_BANSHEES);
            applyBonus(fleet);
            return;
        }
        int want = desired(fleet);
        int have = countHull(fleet, HULL);
        if (have > MAX_BANSHEES) {
            setCount(fleet, MAX_BANSHEES);
            applyBonus(fleet);
            return;
        }
        if (want == 0 && have == 0) {
            fleet.getMemoryWithoutUpdate().set(HANDLED, true, 0f);
            applyBonus(fleet);
            return;
        }
        if (want > have) setCount(fleet, want);
        else fleet.getMemoryWithoutUpdate().set(HANDLED, true, 0f);
        applyBonus(fleet);
    }

    private static class SpawnListener extends BaseCampaignEventListener {
        SpawnListener() {
            super(false);
        }

        @Override
        public void reportFleetSpawned(CampaignFleetAPI fleet) {
            try {
                handle(fleet);
            } catch (Throwable t) {
                LOG.error("BANSHEE: spawn listener failed", t);
            }
        }
    }

    /** Reapplies the burn bonus to fleets already in the system, and catches quest fleets. */
    private static class ZigguratSweep implements EveryFrameScript {
        private float timer = 0f;

        public boolean isDone() { return false; }
        public boolean runWhilePaused() { return false; }

        public void advance(float amount) {
            timer += amount;
            if (timer < 1f) return;
            timer = 0f;
            try {
                if (Global.getSector().getPlayerFleet() == null) return;
                LocationAPI loc = Global.getSector().getPlayerFleet().getContainingLocation();
                if (loc == null) return;
                for (CampaignFleetAPI fleet : loc.getFleets()) {
                    if (isZigguratAmbush(fleet) || countHull(fleet, HULL) > 0) {
                        handle(fleet);
                    }
                }
            } catch (Throwable t) {
                LOG.error("BANSHEE: ziggurat sweep failed", t);
            }
        }
    }
}
