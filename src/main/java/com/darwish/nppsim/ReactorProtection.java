package com.darwish.nppsim;

import static com.darwish.nppsim.Loader.soundProvider;
import static com.darwish.nppsim.NPPSim.autoControl;
import static com.darwish.nppsim.NPPSim.core;
import static com.darwish.nppsim.NPPSim.mcc;
import static com.darwish.nppsim.NPPSim.tg1;
import static com.darwish.nppsim.NPPSim.tg2;

import java.util.ArrayList;

/**
 * Ignalina RBMK-1500 protection and runback logic.
 * AZ-5 is not used. There is no positive scram effect.
 */
class ReactorProtection {
    static final double NOMINAL_POWER = 4800.0;

    private boolean baz;
    private boolean az1;
    private boolean az2;
    private boolean az3;
    private boolean az4;
    private boolean az6;
    private boolean lepActive;
    private transient boolean drivingAr;
    private transient boolean drivingLac;
    private boolean bsm;
    private String lastReason = "";
    private double runbackTarget = NOMINAL_POWER;
    private double runbackRateMwPerSec;
    private double operatorSetpoint = -1;
    private int reactivityHoldTicks;
    private boolean mcpArmed;
    private final boolean[] mcpWasActive = new boolean[8];
    private final boolean[] tgWasSynced = new boolean[2];
    private int mcpWarmup;
    private int protectionWarmup;
    private int periodHoldTicks;
    private final double[] zoneReference = new double[12];
    private final boolean[] zoneAz6 = new boolean[12];
    private final ArrayList<ControlRodChannel> fasr = new ArrayList<>();
    private final ArrayList<ControlRodChannel> lac = new ArrayList<>();
    private final ArrayList<ControlRodChannel> lep = new ArrayList<>();
    private final ArrayList<ControlRodChannel> manual = new ArrayList<>();
    private final ArrayList<ArrayList<FuelChannel>> zones = new ArrayList<>();
    private final ArrayList<ArrayList<ControlRodChannel>> zoneLep = new ArrayList<>();
    private final double[] zonePower = new double[12];
    private final double[] zoneDetectorPower = new double[12];
    private final int[] zoneFuelCount = new int[12];
    private final int[][] lacPos = new int[12][2];
    private int totalFuelChannels;
    private static final int DETECTOR_RADIUS2 = 16;

    ReactorProtection() {
        for (int i = 0; i < 12; i++) {
            zones.add(new ArrayList<FuelChannel>());
            zoneLep.add(new ArrayList<ControlRodChannel>());
        }
        ArrayList<int[]> lacPositions = new ArrayList<>();
        for (int x = 0; x < core.coreArray.size(); x++) {
            for (int y = 0; y < core.coreArray.get(x).size(); y++) {
                Channel channel = core.coreArray.get(x).get(y);
                if (channel instanceof FASRChannel) {
                    fasr.add((ControlRodChannel) channel);
                } else if (channel instanceof LACChannel) {
                    int index = lac.size();
                    lac.add((ControlRodChannel) channel);
                    lacPositions.add(new int[] {x, y});
                    if (index < lacPos.length) {
                        lacPos[index][0] = x;
                        lacPos[index][1] = y;
                    }
                } else if (channel instanceof LEPChannel) {
                    lep.add((ControlRodChannel) channel);
                } else if (channel instanceof ControlRodChannel && !(channel instanceof FASRChannel)) {
                    manual.add((ControlRodChannel) channel);
                }
            }
        }
        for (int x = 0; x < core.coreArray.size(); x++) {
            for (int y = 0; y < core.coreArray.get(x).size(); y++) {
                Channel channel = core.coreArray.get(x).get(y);
                if (channel instanceof FuelChannel) {
                    zones.get(nearestLac(lacPositions, x, y)).add((FuelChannel) channel);
                } else if (channel instanceof LEPChannel) {
                    zoneLep.get(nearestLac(lacPositions, x, y)).add((ControlRodChannel) channel);
                }
            }
        }
        totalFuelChannels = 0;
        for (int z = 0; z < zones.size(); z++) {
            zoneFuelCount[z] = zones.get(z).size();
            totalFuelChannels += zoneFuelCount[z];
        }
    }

    void update() {
        syncLoadedTrips();
        measureZones();
        if (!baz && !az1) {
            evaluateSignals();
        }
        applyRodMotion();
    }

    boolean isBaz() { return baz; }
    boolean isAz1() { return az1; }
    boolean isAz2() { return az2; }
    boolean isAz3() { return az3; }
    boolean isAz4() { return az4; }
    boolean isAz6() { return az6; }
    boolean isLepActive() { return lepActive; }
    boolean isDrivingAr() { return drivingAr; }
    boolean isDrivingLac() { return drivingLac; }
    boolean isBsm() { return bsm; }
    boolean isShutdown() { return baz || az1 || bsm; }
    String getLastReason() { return lastReason; }

    void tripBaz(String reason) {
        if (baz) {
            return;
        }
        baz = true;
        az1 = true;
        clearRunbacks();
        lastReason = reason;
        autoControl.recordEvent("BAZ Trip Signal: " + reason);
        soundProvider.playContinuously(soundProvider.ALARM_2);
        autoControl.fasrControl.markTripped();
        autoControl.az1Control.markTripped();
        insertAllRods(true);
    }

    void tripAz1(String reason) {
        if (az1 || baz) {
            return;
        }
        az1 = true;
        clearRunbacks();
        lastReason = reason;
        autoControl.recordEvent("AZ-1 Trip Signal: " + reason);
        soundProvider.playContinuously(soundProvider.ALARM_2);
        autoControl.az1Control.markTripped();
        insertAllRods(false);
    }

    void tripBsm(String reason) {
        if (bsm || baz || az1) {
            return;
        }
        bsm = true;
        clearRunbacks();
        lastReason = reason;
        autoControl.recordEvent("BSM Shutdown: " + reason);
        soundProvider.playContinuously(soundProvider.ALARM_1);
        insertBsmRods();
    }

    void tripAz2(String reason) {
        if (isShutdown() || az2) {
            return;
        }
        az2 = true;
        startRunback(0.50 * NOMINAL_POWER, 0.02 * NOMINAL_POWER, "AZ-2", reason);
    }

    void tripAz3(String reason) {
        if (isShutdown() || az3) {
            return;
        }
        az3 = true;
        az4 = false;
        startRunback(0.50 * NOMINAL_POWER, 0.02 * NOMINAL_POWER, "AZ-3", reason);
    }

    void tripAz4(String reason) {
        if (isShutdown() || az4 || az3 || az2) {
            return;
        }
        az4 = true;
        startRunback(0.60 * NOMINAL_POWER, 0.01 * NOMINAL_POWER, "AZ-4", reason);
    }

    void reset() {
        baz = false;
        az1 = false;
        az2 = false;
        az3 = false;
        az4 = false;
        az6 = false;
        lepActive = false;
        bsm = false;
        lastReason = "";
        runbackTarget = NOMINAL_POWER;
        if (operatorSetpoint >= 0) {
            autoControl.automaticRodController.setSetpoint(operatorSetpoint);
            operatorSetpoint = -1;
        }
        reactivityHoldTicks = 0;
        for (int i = 0; i < zoneAz6.length; i++) {
            zoneAz6[i] = false;
        }
        autoControl.recordEvent("Protection reset");
        soundProvider.stop(soundProvider.ALARM_1);
        soundProvider.stop(soundProvider.ALARM_2);
        autoControl.az1Control.markReset();
        autoControl.fasrControl.markReset();
        core.coreArray.forEach(row -> row.forEach(channel -> {
            if (channel instanceof ControlRodChannel) {
                ControlRodChannel rod = (ControlRodChannel) channel;
                rod.setAutoState(1);
                rod.setState(1);
                rod.setScram(false);
                rod.setFastScram(false);
            }
        }));
    }

    private void evaluateSignals() {
        double power = core.getThermalPower();
        double period = core.getPeriod();
        double reactivity = core.getReactivity();

        if (reactivity > 0.015) {
            reactivityHoldTicks++;
        } else {
            reactivityHoldTicks = 0;
        }

        int[] mcpTrips = countMcpTrips();
        int loop1Trips = mcpTrips[0];
        int loop2Trips = mcpTrips[1];
        boolean bothTurbinesDown = tg1.isTripped() && tg2.isTripped();
        boolean oneTurbineDown = tg1.isTripped() ^ tg2.isTripped();
        boolean[] tgSyncedNow = new boolean[] {
            !tg1.isTripped() && tg1.isSynced(),
            !tg2.isTripped() && tg2.isSynced()
        };
        int generatorLosses = 0;
        int generatorsOnline = 0;
        for (int i = 0; i < tgSyncedNow.length; i++) {
            if (tgWasSynced[i] && !tgSyncedNow[i]) {
                generatorLosses++;
            }
            if (tgSyncedNow[i]) {
                generatorsOnline++;
            }
        }

        // BAZ: fast shutdown for neutronic excursions. Five initiating signals.
        if (protectionWarmup > 40 && power > 480 && period > 0 && period < 20) {
            periodHoldTicks++;
        } else {
            periodHoldTicks = 0;
        }
        if (periodHoldTicks > 10) {
            tripBaz("Short reactor period");
        }
        if (power > 1.10 * NOMINAL_POWER) {
            tripBaz("Power above 110%");
        }
        if (power > 480 && reactivityHoldTicks > 10) {
            tripBaz("High reactivity");
        }
        if (maxFuelPower() > 6.5) {
            tripAz1("High fuel channel power");
        }
        if (mcpArmed && power > 2400 && (loop1Trips >= 3 || loop2Trips >= 3)) {
            tripBaz("Loss of loop circulation");
        }

        // AZ-1: slower full shutdown. Process and backup neutronic signals.
        if (mcc.drum1.getPressure() > 7.26 || mcc.drum2.getPressure() > 7.26) {
            tripAz1("High drum pressure");
        }
        if (mcc.drum1.getWaterLevel() > 30 || mcc.drum2.getWaterLevel() > 30) {
            tripAz1("High drum level");
        }
        if (mcc.drum1.getWaterLevel() < -40 || mcc.drum2.getWaterLevel() < -40) {
            tripAz1("Low drum level");
        }
        if (mcpArmed && power > 2400 && (loop1Trips >= 2 || loop2Trips >= 2)) {
            tripAz1("Two MCP trips in one loop");
        }
        if (power > 2400 && bothTurbinesDown) {
            tripAz1("Both turbines tripped");
        }
        if (protectionWarmup > 40 && power > 2400 && generatorLosses > 0 && generatorsOnline == 0) {
            tripAz1("Loss of generator output");
        }
        if (power > 5800) {
            tripAz1("High thermal power");
        }
        if (protectionWarmup > 40 && power > 480 && period > 0 && period < 10) {
            tripAz1("Very short reactor period");
        }

        // AZ-6: local protection when a zone is more than 10% over its setpoint.
        az6 = false;
        protectionWarmup++;
        double zoneDemand = zoneDemand();
        double detectorAverage = averageDetectorPower();
        for (int z = 0; z < zones.size(); z++) {
            if (protectionWarmup <= 40) {
                zoneReference[z] = zoneDetectorPower(z);
                zoneAz6[z] = false;
                continue;
            }
            double zoneLevel = zoneDetectorPower(z);
            boolean localHigh = power > 0.20 * NOMINAL_POWER && zoneDemand > 1.0 && detectorAverage > 1.0 && zoneLevel > detectorAverage * 1.10;
            // A saved state can already be outside the limit. Hold AZ-6 until that
            // zone either comes back inside the limit or rises further.
            if (localHigh && zoneReference[z] > detectorAverage * 1.10 && zoneLevel <= zoneReference[z] * 1.01) {
                localHigh = false;
            } else if (!localHigh) {
                zoneReference[z] = Math.min(zoneReference[z], zoneLevel);
            }
            zoneAz6[z] = localHigh;
            if (localHigh) {
                az6 = true;
            }
        }
        if (az6 && power > 0.50 * NOMINAL_POWER) {
            tripAz3("AZ-6 local overpower");
        }

        // AZ-3: one turbine or generator loss, or AZ-6 above 50% power.
        if (power > 0.50 * NOMINAL_POWER && oneTurbineDown) {
            tripAz3("One turbine tripped");
        }
        if (protectionWarmup > 40 && power > 0.50 * NOMINAL_POWER && generatorLosses > 0 && generatorsOnline > 0) {
            tripAz3("Loss of generator output");
        }
        tgWasSynced[0] = tgSyncedNow[0];
        tgWasSynced[1] = tgSyncedNow[1];

        // AZ-4: runback to 60% at 1%/s.
        if (mcpArmed && power > 0.60 * NOMINAL_POWER && (loop1Trips + loop2Trips) == 1) {
            tripAz4("One MCP tripped");
        }
        if (power > 0.60 * NOMINAL_POWER && (mcc.drum1.getPressure() > 7.10 || mcc.drum2.getPressure() > 7.10)) {
            tripAz4("High drum pressure warning");
        }
        if (power > 0.60 * NOMINAL_POWER && (Math.abs(mcc.drum1.getWaterLevel()) > 25 || Math.abs(mcc.drum2.getWaterLevel()) > 25)) {
            tripAz4("Drum level deviation");
        }

        // AZ-2: runback to 50% at 2%/s using the working regulator and compensation rods.
        if (power > 1.05 * NOMINAL_POWER) {
            tripAz2("Power above 105%");
        }

    }

    private void applyRodMotion() {
        drivingAr = false;
        drivingLac = false;
        if (baz || az1) {
            insertAllRods(baz);
            updateLepActive();
            return;
        }
        if (bsm) {
            insertBsmRods();
            updateLepActive();
            return;
        }

        if (az2 || az3 || az4) {
            runbackTarget = Math.max(selectedRunbackFloor(), runbackTarget - runbackRateMwPerSec * 0.05);
            autoControl.automaticRodController.setSetpoint(runbackTarget);
            if (core.getThermalPower() > runbackTarget + 20) {
                if (az2) {
                    insertGroup(autoControl.ar1, true);
                    insertGroup(autoControl.ar2, true);
                    insertCompensationRods();
                    drivingAr = true;
                } else {
                    // AZ-3 and AZ-4 use the LAC rods first. If those rods are fully in
                    // and power is still high, the AR banks and then manual rods follow.
                    insertGroup(lac, true);
                    drivingLac = true;
                    if (groupFullyInserted(lac)) {
                        insertGroup(autoControl.ar1, true);
                        insertGroup(autoControl.ar2, true);
                        drivingAr = true;
                        if (groupFullyInserted(autoControl.ar1) && groupFullyInserted(autoControl.ar2)) {
                            insertCompensationRods();
                        }
                    }
                }
            } else if ((az3 || az4) && core.getThermalPower() < runbackTarget - 20) {
                // The runback can undershoot while coolant voids collapse. Withdraw the
                // AR banks until power comes back to the runback target.
                insertGroup(lac, false);
                withdrawGroup(autoControl.ar1);
                withdrawGroup(autoControl.ar2);
                drivingAr = true;
            } else {
                if (!az2) {
                    insertGroup(lac, false);
                }
                insertGroup(autoControl.ar1, false);
                insertGroup(autoControl.ar2, false);
                if (core.getThermalPower() <= selectedRunbackFloor() + 15) {
                    if (az2) {
                        az2 = false;
                    }
                    if (az3 && !az6) {
                        az3 = false;
                    }
                    if (az4) {
                        az4 = false;
                    }
                }
            }
        }

        if (az6 && !drivingLac) {
            insertGroup(lac, false);
        }

        driveLep();
        updateLepActive();
    }

    private void updateLepActive() {
        lepActive = false;
        for (ControlRodChannel rod : lep) {
            if (rod.getAutoState() == 2 && rod.getPosition() < 0.999f) {
                lepActive = true;
                return;
            }
        }
    }

    /**
     * LEP/LAP rods only insert. Above 5% zone overpower one rod inserts, then the
     * second. AZ-6 inserts both rods in that zone and keeps going until the signal clears.
     */
    private void driveLep() {
        double power = core.getThermalPower();
        double zoneDemand = zoneDemand();
        double detectorAverage = averageDetectorPower();
        boolean localSystemInService = power > 0.20 * NOMINAL_POWER && zoneDemand > 1.0 && detectorAverage > 1.0 && protectionWarmup > 40;
        for (int z = 0; z < zoneLep.size(); z++) {
            ArrayList<ControlRodChannel> rods = zoneLep.get(z);
            for (ControlRodChannel rod : rods) {
                rod.setAutoState(1);
            }
            if (!localSystemInService) {
                continue;
            }
            if (zoneAz6[z]) {
                for (ControlRodChannel rod : rods) {
                    rod.setAutoState(2);
                }
                continue;
            }
            if (zoneDetectorPower(z) > detectorAverage * 1.05) {
                insertFirstAvailable(rods);
            }
        }
        // Below 50% power AZ-6 keeps reducing the affected zone until the local signal clears.
        if (az6 && power <= 0.50 * NOMINAL_POWER) {
            for (int z = 0; z < lac.size() && z < zoneAz6.length; z++) {
                if (zoneAz6[z]) {
                    lac.get(z).setAutoState(2);
                    drivingLac = true;
                }
            }
        }
    }

    private boolean groupFullyInserted(ArrayList<ControlRodChannel> rods) {
        if (rods.isEmpty()) {
            return true;
        }
        for (ControlRodChannel rod : rods) {
            if (rod.getPosition() < 0.999f) {
                return false;
            }
        }
        return true;
    }

    private void insertFirstAvailable(ArrayList<ControlRodChannel> rods) {
        for (ControlRodChannel rod : rods) {
            if (rod.getPosition() < 0.999f) {
                rod.setAutoState(2);
                return;
            }
        }
    }

    private double zoneDemand() {
        double demand = autoControl.automaticRodController.getSetpoint();
        int zoneCount = Math.max(1, lac.size());
        return demand / zoneCount;
    }

    private void startRunback(double floor, double rate, String mode, String reason) {
        if (operatorSetpoint < 0) {
            operatorSetpoint = autoControl.automaticRodController.getSetpoint();
        }
        lastReason = reason;
        runbackRateMwPerSec = rate;
        runbackTarget = Math.min(core.getThermalPower(), NOMINAL_POWER);
        if (runbackTarget < floor) {
            runbackTarget = floor;
        }
        autoControl.recordEvent(mode + " Signal: " + reason);
        soundProvider.playContinuously(soundProvider.ALARM_1);
    }

    private double selectedRunbackFloor() {
        if (az2 || az3) {
            return 0.50 * NOMINAL_POWER;
        }
        return 0.60 * NOMINAL_POWER;
    }

    private void clearRunbacks() {
        az2 = false;
        az3 = false;
        az4 = false;
        az6 = false;
    }

    private void insertAllRods(boolean fast) {
        core.coreArray.forEach(row -> row.forEach(channel -> {
            if (channel instanceof ControlRodChannel) {
                ControlRodChannel rod = (ControlRodChannel) channel;
                rod.setAutoState(2);
                rod.setState(2);
                rod.setScram(true);
                rod.setFastScram(fast && rod instanceof FASRChannel);
            }
        }));
    }

    private void insertBsmRods() {
        core.coreArray.forEach(row -> row.forEach(channel -> {
            if (channel instanceof ControlRodChannel && !(channel instanceof FASRChannel)) {
                ControlRodChannel rod = (ControlRodChannel) channel;
                rod.setScram(false);
                rod.setFastScram(false);
                rod.setState(2);
                rod.setAutoState(2);
            }
        }));
    }

    private void insertGroup(ArrayList<ControlRodChannel> rods, boolean insert) {
        for (ControlRodChannel rod : rods) {
            rod.setAutoState(insert ? 2 : 1);
        }
    }

    private void withdrawGroup(ArrayList<ControlRodChannel> rods) {
        boolean blocked = autoControl.fasrControl != null && autoControl.fasrControl.getSequenceBlock();
        for (ControlRodChannel rod : rods) {
            rod.setAutoState(blocked ? 1 : 0);
        }
    }

    private void insertCompensationRods() {
        int moved = 0;
        for (ControlRodChannel rod : manual) {
            if (rod instanceof LACChannel || rod instanceof ACRChannel || rod instanceof SACRChannel || rod instanceof LEPChannel) {
                continue;
            }
            if (rod.getPosition() < 1.0f) {
                rod.setAutoState(2);
                moved++;
            }
            if (moved >= 12) {
                break;
            }
        }
    }

    private void measureZones() {
        for (int z = 0; z < zones.size(); z++) {
            double sum = 0;
            for (FuelChannel fuel : zones.get(z)) {
                sum += fuel.getThermalPower();
            }
            zonePower[z] = sum;
        }
        for (int z = 0; z < lac.size() && z < zoneDetectorPower.length; z++) {
            double sum = 0;
            int count = 0;
            int lx = lacPos[z][0];
            int ly = lacPos[z][1];
            for (int x = 0; x < core.coreArray.size(); x++) {
                for (int y = 0; y < core.coreArray.get(x).size(); y++) {
                    Channel channel = core.coreArray.get(x).get(y);
                    if (!(channel instanceof FuelChannel)) {
                        continue;
                    }
                    int dx = x - lx;
                    int dy = y - ly;
                    if (dx * dx + dy * dy <= DETECTOR_RADIUS2) {
                        sum += ((FuelChannel) channel).getThermalPower();
                        count++;
                    }
                }
            }
            zoneDetectorPower[z] = count == 0 ? 0 : sum / count;
        }
    }

    /**
     * Zone power scaled to an equal share of the core. The 12 LAC zones do not
     * contain the same number of fuel channels, so the raw sum would make a
     * small hot zone look low and a large cool zone look high.
     */
    double zonePower(int zone) {
        return zonePower[zone];
    }

    /**
     * Zone power scaled to an equal share of the core. The 12 LAC zones do not
     * contain the same number of fuel channels, so LAC uses this value when it
     * compares zones. A small hot zone would otherwise look low, and a large
     * cool zone would look high.
     */
    double zoneBalancePower(int zone) {
        if (zoneFuelCount[zone] == 0 || totalFuelChannels == 0) {
            return 0;
        }
        return zonePower[zone] * totalFuelChannels / (zones.size() * (double) zoneFuelCount[zone]);
    }

    /**
     * Local zone signal for LAC and local protection. The plant uses radial
     * detectors in each zone. Averaging every channel nearest the LAC rod
     * includes the cold rim and hides a hot ring around the outer rods.
     * The reading is scaled to an equal share of core power so the existing
     * zone band stays in megawatts.
     */
    double zoneDetectorPower(int zone) {
        if (totalFuelChannels == 0) {
            return 0;
        }
        return zoneDetectorPower[zone] * totalFuelChannels / zones.size();
    }

    private double averageDetectorPower() {
        double sum = 0;
        int n = 0;
        for (int z = 0; z < lac.size() && z < zoneDetectorPower.length; z++) {
            double power = zoneDetectorPower(z);
            if (power > 0) {
                sum += power;
                n++;
            }
        }
        return n == 0 ? 0 : sum / n;
    }

    int zoneCount() {
        return zones.size();
    }

    ControlRodChannel lacRod(int zone) {
        return lac.get(zone);
    }

    ArrayList<FuelChannel> zoneFuels(int zone) {
        return zones.get(zone);
    }

    private double averageZonePower() {
        double sum = 0;
        int n = 0;
        for (double power : zonePower) {
            if (power > 0) {
                sum += power;
                n++;
            }
        }
        return n == 0 ? 0 : sum / n;
    }

    private double maxFuelPower() {
        double max = 0;
        for (ArrayList<FuelChannel> zone : zones) {
            for (FuelChannel fuel : zone) {
                if (fuel.getThermalPower() > max) {
                    max = fuel.getThermalPower();
                }
            }
        }
        return max;
    }

    private int[] countMcpTrips() {
        int[] trips = new int[] {0, 0};
        for (int i = 0; i < mcc.mcp.size() && i < mcpWasActive.length; i++) {
            boolean active = mcc.mcp.get(i).isActive() && mcc.mcp.get(i).getRPM() >= 200;
            if (mcpArmed && mcpWasActive[i] && !active) {
                trips[i < 4 ? 0 : 1]++;
            }
            mcpWasActive[i] = active;
        }
        if (!mcpArmed) {
            mcpWarmup++;
            if (mcpWarmup > 40) {
                mcpArmed = true;
            }
        }
        return trips;
    }

    private int nearestLac(ArrayList<int[]> lacPos, int x, int y) {
        int best = 0;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < lacPos.size(); i++) {
            int dx = lacPos.get(i)[0] - x;
            int dy = lacPos.get(i)[1] - y;
            int dist = dx * dx + dy * dy;
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return best;
    }

    void syncLoadedTrips() {
        if (autoControl.az1Control != null && autoControl.az1Control.isTripped()) {
            az1 = true;
        }
        if (autoControl.fasrControl != null && autoControl.fasrControl.isTripped()) {
            baz = true;
        }
    }
}
