package banshee;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.MutableFleetStatsAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import org.apache.log4j.Logger;

public class BansheeFleetEffect implements EveryFrameScript {
    private static final Logger LOG = Global.getLogger(BansheeFleetEffect.class);
    private static final String ID = "banshee_fleet_effect";
    private static final String HULL = "banshee_banshee";

    private static final float BURN_PER_BANSHEE = 2f;
    private static final float FUEL_PERCENT_PER_BANSHEE = 12f;
    private static final float[] STEALTH = {0f, 0.12f, 0.24f};
    private static final int OTHER_PHASE_NEEDED = 5;
    private static final float PHASE_BONUS = 0.10f;

    private final IntervalUtil interval = new IntervalUtil(0.2f, 0.3f);
    private int lastBanshees = -1;
    private int lastOtherPhase = -1;
    private boolean cleaned = false;

    public BansheeFleetEffect() {
        LOG.info("BANSHEE: [effect] constructed");
    }

    public boolean isDone() { return false; }
    public boolean runWhilePaused() { return false; }

    public void advance(float amount) {
        interval.advance(amount);
        if (!interval.intervalElapsed()) return;

        try {
            CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
            if (fleet == null || fleet.getFleetData() == null) return;

            int banshees = 0, phase = 0, total = 0;
            for (FleetMemberAPI m : fleet.getFleetData().getMembersListCopy()) {
                if (!cleaned) m.getStats().getSuppliesPerMonth().unmodify(ID);
                if (m.isFighterWing() || m.isMothballed()) continue;
                if (m.getHullSpec() == null) continue;
                total++;
                if (HULL.equals(m.getHullSpec().getBaseHullId())) banshees++;
                if (m.getHullSpec().isPhase()) phase++;
            }
            cleaned = true;

            int otherPhase = phase - banshees;
            if (otherPhase < 0) otherPhase = 0;

            MutableFleetStatsAPI fs = fleet.getStats();
            fs.getFuelUseNormalMult().unmodify(ID);
            fs.getFuelUseHyperMult().unmodify(ID);

            float burn = banshees * BURN_PER_BANSHEE;
            float fuelPct = banshees * FUEL_PERCENT_PER_BANSHEE;
            float mult = 1f;
            if (banshees > 0) {
                float phaseBonus = (otherPhase >= OTHER_PHASE_NEEDED) ? PHASE_BONUS : 0f;
                mult = Math.max(0.1f, 1f - STEALTH[Math.min(banshees, 2)] - phaseBonus);
                fs.getFleetwideMaxBurnMod().modifyFlat(ID, burn, "Deep phase travel");
                fs.getDetectedRangeMod().modifyMult(ID, mult, "Deep phase emissions");
                fs.getFuelUseNormalMult().modifyPercent(ID, fuelPct, "Deep phase emissions");
                fs.getFuelUseHyperMult().modifyPercent(ID, fuelPct, "Deep phase emissions");
            } else {
                fs.getFleetwideMaxBurnMod().unmodify(ID);
                fs.getDetectedRangeMod().unmodify(ID);
            }

            if (banshees != lastBanshees || otherPhase != lastOtherPhase) {
                lastBanshees = banshees;
                lastOtherPhase = otherPhase;
                LOG.info("BANSHEE: [effect] count=" + banshees + ", burn +" + burn
                        + ", fuel +" + fuelPct + "%"
                        + ", other phase " + otherPhase + "/" + total
                        + ", detected range x" + mult);
            }
        } catch (Throwable t) {
            LOG.error("BANSHEE: effect advance failed", t);
        }
    }
}
