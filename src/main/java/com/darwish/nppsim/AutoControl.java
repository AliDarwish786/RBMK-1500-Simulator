package com.darwish.nppsim;

import static com.darwish.nppsim.Loader.soundProvider;
import static com.darwish.nppsim.NPPSim.TG1InletValves;
import static com.darwish.nppsim.NPPSim.TG2InletValves;
import static com.darwish.nppsim.NPPSim.auxFeederValves;
import static com.darwish.nppsim.NPPSim.condensate1B;
import static com.darwish.nppsim.NPPSim.condensate2B;
import static com.darwish.nppsim.NPPSim.core;
import static com.darwish.nppsim.NPPSim.dearatorValves;
import static com.darwish.nppsim.NPPSim.mainFeederValves;
import static com.darwish.nppsim.NPPSim.msvLoop1;
import static com.darwish.nppsim.NPPSim.msvLoop2;
import static com.darwish.nppsim.NPPSim.pcs;
import static com.darwish.nppsim.NPPSim.sdv_a;
import static com.darwish.nppsim.NPPSim.sdv_c;
import java.io.Serializable;
import java.util.ArrayList;
import static com.darwish.nppsim.NPPSim.mcc;
import static com.darwish.nppsim.NPPSim.tg1;
import static com.darwish.nppsim.NPPSim.tg2;
import java.util.Arrays;

public class AutoControl extends Component {
    private static final long serialVersionUID = -1287557602209759059L;
    ArrayList<String> eventLog = new ArrayList<>();
    ArrayList<OutflowWaterLevelControl> condenserWaterLevelControl = new ArrayList<>();
    ArrayList<InflowWaterLevelControl> dearatorWaterControl = new ArrayList<>();
    ArrayList<InflowWaterLevelControl> dearatorMakeupControl = new ArrayList<>();
    ArrayList<InflowWaterLevelControl> dearatorWaterAndMakeupControl = new ArrayList<>();
    ArrayList<InletSteamPressureControl> dearatorPressureControl = new ArrayList<>();
    ArrayList<InflowWaterLevelControl> auxFeederControl = new ArrayList<>();
    ArrayList<InflowWaterLevelControl> mainFeederControl = new ArrayList<>();
    ArrayList<OutletSteamPressureControl> sdv_cControl = new ArrayList<>();
    ArrayList<OutletSteamPressureControl> sdv_aControl = new ArrayList<>();
    ArrayList<OutletSteamPressureControl> tgValveControl = new ArrayList<>();
    ArrayList<OutletSteamPressureControl> msv1Control = new ArrayList<>();
    ArrayList<OutletSteamPressureControl> msv2Control = new ArrayList<>();
    AZ1Control az1Control;
    FASRControl fasrControl;
    transient ReactorProtection protection;
    FluidAutomaticRodController automaticRodController, lepController;
    //AutomaticRodController ar1Control, ar2Control, ar12Control, larControl;
    ArrayList<ControlRodChannel> ar1 = new ArrayList<>();
    ArrayList<ControlRodChannel> ar2 = new ArrayList<>();
    ArrayList<ControlRodChannel> lar = new ArrayList<>();
    private long simulationTime = 0; //simulation time in seconds
    private boolean timeUpdated = false;

    public AutoControl() {
        condenserWaterLevelControl.add(new OutflowWaterLevelControl(tg1.condenser, new WaterValve[] {condensate1B.get(0).dischargeValve, condensate1B.get(1).dischargeValve, condensate1B.get(2).dischargeValve}));
        condenserWaterLevelControl.add(new OutflowWaterLevelControl(tg2.condenser, new WaterValve[] {condensate2B.get(0).dischargeValve, condensate2B.get(1).dischargeValve, condensate2B.get(2).dischargeValve}));
        dearatorValves.forEach(valve -> {
            dearatorWaterControl.add(new InflowWaterLevelControl(valve.drain, new WaterValve[] {valve}));
            dearatorPressureControl.add(new InletSteamPressureControl(valve.drain, new SteamValve[] {((Dearator)valve.drain).steamInlet}));
        });
        short valveIterator[] = {0};
        pcs.dearatorMakeupValves.forEach(valve -> {
            dearatorMakeupControl.add(new InflowWaterLevelControl(valve.drain, new WaterValve[] {valve}));
            dearatorWaterAndMakeupControl.add(new InflowWaterLevelControl(valve.drain, new WaterValve[] {dearatorWaterControl.get(valveIterator[0]).valveArray[0], valve}));
            valveIterator[0]++;
        });
        auxFeederControl.add(new InflowWaterLevelControl(mcc.drum1, new WaterValve[] {auxFeederValves.get(0)}));
        auxFeederControl.add(new InflowWaterLevelControl(mcc.drum2, new WaterValve[] {auxFeederValves.get(1)}));
        mainFeederControl.add(new InflowWaterLevelControl(
            mcc.drum1,
            new WaterValve[] {mainFeederValves.get(0), mainFeederValves.get(1), mainFeederValves.get(2)})
        );
        mainFeederControl.add(new InflowWaterLevelControl(
            mcc.drum2,
            new WaterValve[] {mainFeederValves.get(3), mainFeederValves.get(4), mainFeederValves.get(5)})
        );
        sdv_cControl.add(new OutletSteamPressureControl(mcc.drum1, new SteamValve[] {sdv_c.get(0), sdv_c.get(1), sdv_c.get(2), sdv_c.get(3), sdv_c.get(4), sdv_c.get(5), sdv_c.get(6), sdv_c.get(7)}));
        sdv_cControl.add(new OutletSteamPressureControl(mcc.drum2, new SteamValve[] {sdv_c.get(0), sdv_c.get(1), sdv_c.get(2),sdv_c.get(3), sdv_c.get(4), sdv_c.get(5), sdv_c.get(6), sdv_c.get(7)}));
        sdv_aControl.add(new OutletSteamPressureControl(mcc.drum1, new SteamValve[] {sdv_a.get(0)}));
        sdv_aControl.add(new OutletSteamPressureControl(mcc.drum2, new SteamValve[] {sdv_a.get(1)}));
        msv1Control.add(new OutletSteamPressureControl(mcc.drum1, new SteamValve[] {msvLoop1.get(0)}));
        msv1Control.add(new OutletSteamPressureControl(mcc.drum1, new SteamValve[] {msvLoop1.get(1), msvLoop1.get(2)}));
        msv1Control.add(new OutletSteamPressureControl(mcc.drum1, new SteamValve[] {msvLoop1.get(3), msvLoop1.get(4), msvLoop1.get(5)}));
        msv2Control.add(new OutletSteamPressureControl(mcc.drum2, new SteamValve[] {msvLoop2.get(0)}));
        msv2Control.add(new OutletSteamPressureControl(mcc.drum2, new SteamValve[] {msvLoop2.get(1), msvLoop2.get(2)}));
        msv2Control.add(new OutletSteamPressureControl(mcc.drum2, new SteamValve[] {msvLoop2.get(3), msvLoop2.get(4), msvLoop2.get(5)}));
        tgValveControl.add(new OutletSteamPressureControl(mcc.drum1, new SteamValve[] {TG1InletValves.get(0), TG1InletValves.get(1)}));
        tgValveControl.add(new OutletSteamPressureControl(mcc.drum2, new SteamValve[] {TG1InletValves.get(0), TG1InletValves.get(1)}));
        tgValveControl.add(new OutletSteamPressureControl(mcc.drum1, new SteamValve[] {TG2InletValves.get(0), TG2InletValves.get(1)}));
        tgValveControl.add(new OutletSteamPressureControl(mcc.drum2, new SteamValve[] {TG2InletValves.get(0), TG2InletValves.get(1)}));
        tgValveControl.forEach(controller -> {
            controller.setpoint = 6.90;
        });
        dearatorPressureControl.forEach(controller -> {
            controller.setpoint = 1.0;
        });
        sdv_cControl.forEach(controller -> {
            controller.setEnabled(true);
            controller.setpoint = 6.98; 
            controller.activationTreshold = 6.98;
        });
        sdv_aControl.forEach(controller -> {
        controller.setEnabled(true);
        controller.setpoint = 7.06; 
        controller.activationTreshold = 7.06;
        });
        //activate msv controllers and set setpoints for group 1(0), 2(1-2), 3(3-5)
        msv1Control.forEach(controller -> {
        controller.setEnabled(true);
        });
        msv1Control.get(0).setpoint = 7.36; 
        msv1Control.get(0).activationTreshold = 7.36; 
        msv1Control.get(1).setpoint = 7.45; 
        msv1Control.get(1).activationTreshold = 7.45; 
        msv1Control.get(2).setpoint = 7.55; 
        msv1Control.get(2).activationTreshold = 7.55; 
        
        msv2Control.forEach(controller -> {
        controller.setEnabled(true);
        });
        msv2Control.get(0).setpoint = 7.36;
        msv2Control.get(0).activationTreshold = 7.36; 
        msv2Control.get(1).setpoint = 7.45;
        msv2Control.get(1).activationTreshold = 7.45; 
        msv2Control.get(2).setpoint = 7.55;
        msv2Control.get(2).activationTreshold = 7.55; 
        
        az1Control = new AZ1Control();
        fasrControl = new FASRControl();

        core.coreArray.forEach(row -> {
            row.forEach(channel -> {
                if (channel instanceof ACRChannel) {
                    ar1.add((ControlRodChannel)channel);
                } else if (channel instanceof SACRChannel) {
                    ar2.add((ControlRodChannel)channel);
                } else if (channel instanceof LACChannel) {
                    lar.add((ControlRodChannel)channel);
                }
            });
        });
        automaticRodController = new FluidAutomaticRodController();
        protection = new ReactorProtection();
    }

    ReactorProtection protection() {
        if (protection == null) {
            protection = new ReactorProtection();
        }
        return protection;
    }

    public void tripAz1(String reason) {
        protection().tripAz1(reason);
    }

    public void tripBaz(String reason) {
        protection().tripBaz(reason);
    }

    public void tripBsm(String reason) {
        protection().tripBsm(reason);
    }

    public void resetProtection() {
        protection().reset();
    }

    public void update() {
        sdv_c.forEach(valve -> {
            valve.setLocked(valve.drain.getPressure() > 0.023 || valve.drain.getSteamTemperature() > 100.0);
        });
        if(sdv_cControl.get(0).isEnabled()) {
            Runnable controller = mcc.drum1.getPressure() > mcc.drum2.getPressure() ? sdv_cControl.get(0)::update: sdv_cControl.get(1)::update;
            controller.run();
        }
        if(tgValveControl.get(0).isEnabled()) {
            Runnable controller = mcc.drum1.getPressure() > mcc.drum2.getPressure() ? tgValveControl.get(0)::update: tgValveControl.get(1)::update;
            controller.run();
        }
        if(tgValveControl.get(2).isEnabled()) {
            Runnable controller = mcc.drum1.getPressure() > mcc.drum2.getPressure() ? tgValveControl.get(2)::update: tgValveControl.get(3)::update;
            controller.run();
        }
        condenserWaterLevelControl.forEach(controller -> {
            if(controller.isEnabled()) {
                controller.update();
            }
        });
        for (short i = 0; i < 4; i++) {
            if (dearatorWaterAndMakeupControl.get(i).isEnabled()) {
                dearatorWaterAndMakeupControl.get(i).update();
            } else if (dearatorWaterControl.get(i).isEnabled()) {
                dearatorWaterControl.get(i).update();
            } else if (dearatorMakeupControl.get(i).isEnabled()) {
                dearatorMakeupControl.get(i).update();
            }
        }
        dearatorPressureControl.forEach(controller -> {
            if (controller.isEnabled()) {
                controller.update();
            }
        });
        auxFeederControl.forEach(controller -> {
            if (controller.isEnabled()) {
                controller.update();
            }
        });
        mainFeederControl.forEach(controller -> {
            if(controller.isEnabled()) {
                controller.update();
            }
        });
        sdv_aControl.forEach(controller -> {
            if(controller.isEnabled()) {
                controller.update();
            }
        });
        msv1Control.forEach(controller -> {
            if(controller.isEnabled()) {
                controller.update();
            }
        });
        msv2Control.forEach(controller -> {
            if(controller.isEnabled()) {
                controller.update();
            }
        });
        protection().update();
        fasrControl.update();
        if (!protection().isShutdown()) {
            automaticRodController.update();
        }
    }

    class InflowWaterLevelControl implements Serializable {
        WaterValve[] valveArray;
        Connectable target;
        private boolean enabled = false;
        protected double previousLevel, currentLevel, deltaLevel, deltaLevelSetpoint, setpoint = 0.0;
    
        public InflowWaterLevelControl(Connectable target, WaterValve[] valveArray) {
            this.valveArray = valveArray;
            this.target = target;
        }
        
        public void setWaterValveStateByLevel(double level, double setPoint) {
            
        }
        
        public void setWaterValveStateByLevel(double level) {
            setWaterValveStateByLevel(level, 0.0);
        }
    
        public void update() {
            currentLevel = target.getWaterLevel();
            deltaLevel = currentLevel - previousLevel;
            deltaLevelSetpoint = (setpoint - currentLevel) / 200;
            if (deltaLevel > deltaLevelSetpoint + 0.001) {
                for (WaterValve valve: valveArray) {
                    valve.setAutoState(0);
                }
            } else if (deltaLevel < deltaLevelSetpoint - 0.001) {
                for (WaterValve valve: valveArray) {
                    valve.setAutoState(2);
                }
            } else {
                for (WaterValve valve: valveArray) {
                    valve.setAutoState(1);
                }
            }
            previousLevel = currentLevel;
        }
    
        public void setSetpoint(double setpoint) {
            this.setpoint = setpoint;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
            if (!enabled) {
                for (WaterValve valve: valveArray) {
                    valve.setAutoState(1);
                }
            }
        }
    }
    
    class OutflowWaterLevelControl extends InflowWaterLevelControl implements Serializable {
        
        public OutflowWaterLevelControl(Connectable target, WaterValve[] valveArray) {
            super(target, valveArray);
        }
        
        @Override
        public void update() {
            currentLevel = target.getWaterLevel();
            deltaLevel = currentLevel - previousLevel;
            deltaLevelSetpoint = (setpoint - currentLevel) / 200;
            if (deltaLevel > deltaLevelSetpoint + 0.001) {
                for (WaterValve valve: valveArray) {
                    valve.setAutoState(2);
                }
            } else if (deltaLevel < deltaLevelSetpoint - 0.001) {
                for (WaterValve valve: valveArray) {
                    valve.setAutoState(0);
                }
            } else {
                for (WaterValve valve: valveArray) {
                    valve.setAutoState(1);
                }
            }
            previousLevel = currentLevel;
        }
        
    }
     
    class InletSteamPressureControl implements Serializable {
        SteamValve[] valveArray;
        Connectable target;
        private boolean enabled = false;
        protected double previousPressure, currentPressure, deltaPressure, deltaPressureSetpoint, setpoint = 0.0;

        public InletSteamPressureControl(Connectable target, SteamValve[] valveArray) {
            this.valveArray = valveArray;
            this.target = target;
        }

        public void update() {
            currentPressure = target.getPressure();
            deltaPressure = currentPressure - previousPressure;
            deltaPressureSetpoint = (setpoint - currentPressure) / 200;
            if (deltaPressure > deltaPressureSetpoint + 0.0001) {
                for (SteamValve valve: valveArray) {
                    valve.setAutoState(0);
                }
            } else if (deltaPressure < deltaPressureSetpoint - 0.0001) {
                for (SteamValve valve: valveArray) {
                    valve.setAutoState(2);
                }
            } else {
                for (SteamValve valve: valveArray) {
                    valve.setAutoState(1);
                }
            }
            previousPressure = currentPressure;
        }

        public void setSetpoint(double setpoint) {
            this.setpoint = setpoint;
        }
        
        public double getSetpoint() {
            return setpoint;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
            if (!enabled) {
                for (SteamValve valve: valveArray) {
                    valve.setAutoState(1);
                }
            }
        }
    }

    class OutletSteamPressureControl extends InletSteamPressureControl {
        private double activationTreshold = 0.0;

        public OutletSteamPressureControl(Connectable target, SteamValve[] valveArray) {
            super(target, valveArray);
        }

        @Override
        public void update() {
            currentPressure = target.getPressure() - 0.02;
            deltaPressure = currentPressure - previousPressure;
            deltaPressureSetpoint = (setpoint - currentPressure) / 200;
            if (deltaPressure < deltaPressureSetpoint - 0.0001) {
                for (SteamValve valve: valveArray) {
                    valve.setAutoState(0);
                }
            } else if (deltaPressure > deltaPressureSetpoint + 0.0001 && (target.getPressure() > activationTreshold || valveArray[0].getPosition() != 0.0)) {
                for (SteamValve valve: valveArray) {
                    valve.setAutoState(2);
                }
            } else {
                for (SteamValve valve: valveArray) {
                    valve.setAutoState(1);
                }
            }
            previousPressure = currentPressure;
        } 

        public void setActivationTreshold(double treshold) {
            this.activationTreshold = treshold;
        }
    }
    
    class AZ1Control implements Serializable {
        private static final long serialVersionUID = 7404365472010829281L;
        private boolean tripped = false;
        boolean persistentReactivity = false;
        private boolean enabled = true;
        
        public void update() {
            if (mcc.drum1.getPressure() > 7.26 || mcc.drum2.getPressure() > 7.26) {
                trip("High Drum Pressure");
            }
            if (mcc.drum1.getWaterLevel() > 30 || mcc.drum2.getWaterLevel() > 30 ) {
                trip("High Water Level");
            }
            if (mcc.drum1.getWaterLevel() < -40 || mcc.drum2.getWaterLevel() < -40) {
                trip("Low Water Level");
            }
            if (core.getReactivity() > 0.02) {
                if (persistentReactivity) {
                    trip("High Neutron Rate");
                    persistentReactivity = false;
                }
                new Thread(() -> {
                    try {
                        Thread.sleep(500);
                        persistentReactivity = true;
                    } catch (InterruptedException e) {
                        persistentReactivity = true;
                    }
                }).start();
            }
            if (core.getThermalPower() > 5800) {
                trip("High Thermal Power");
            }
        }
        
        void markTripped() {
            tripped = true;
        }

        void markReset() {
            tripped = false;
        }

        public void trip(String reason) {
            tripAz1(reason);
        }   
        
        public void reset() {
            recordEvent("AZ-1 Reset");
            tripped = false;
            soundProvider.stop(soundProvider.ALARM_2);
            core.coreArray.forEach(row -> {
                row.forEach(channel -> {
                    if (channel instanceof ControlRodChannel) {
                        ((ControlRodChannel) channel).setAutoState(1);
                        ((ControlRodChannel) channel).setState(1);
                        ((ControlRodChannel) channel).setScram(tripped);
                    }
                });
            });
        }
        
        public boolean isTripped() {
            return tripped;
        }
        
        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
        
        public boolean isEnabled() {
            return enabled;
        }
    }
    
     class FASRControl implements Serializable {
        private static final long serialVersionUID = 9066978668486761715L;
        private boolean tripped = false, sequenceLock = false;
        private ArrayList<FASRChannel> channels = new ArrayList<>();
        
        public FASRControl() {
            core.coreArray.forEach(row -> {
                row.forEach(channel -> {
                    if (channel instanceof FASRChannel) {
                        channels.add((FASRChannel)channel);
                    }
                });
            });
        }
        
        public void update() {
            for (FASRChannel channel: channels) {
                if (channel.getPosition() > 0) {
                    sequenceLock = true;
                    return;
                }
            }
            sequenceLock = false;
        }
        
        void markTripped() {
            tripped = true;
        }

        void markReset() {
            tripped = false;
        }

        public void trip(String reason) {
            tripBaz(reason);
        }

                public void reset() {
            recordEvent("BAZ Reset");
            soundProvider.stop(soundProvider.ALARM_2);
            tripped = false;
            core.coreArray.forEach(row -> {
                row.forEach(channel -> {
                    if (channel instanceof ControlRodChannel) {
                        ((ControlRodChannel) channel).setAutoState(1);
                        ((ControlRodChannel) channel).setState(1);
                        ((ControlRodChannel) channel).setScram(tripped);
                    }
                });
            });
            channels.forEach(channel -> {
                channel.setFastScram(false);
            });
        }
        
        public boolean isTripped() {
            return tripped;
        }
        
        public boolean getSequenceBlock() {
            return sequenceLock;
        }
    }
    
    class AutomaticRodController implements Serializable {
        private double setpoint = 0.0;
        double ro, roSetpoint, thermalPower, averagePower;
        final ControlRodChannel[] linkedChannels;
        final ArrayList<ControlRodChannel> toControl = new ArrayList<>();
        private boolean enabled = false, error = false, limit = false, busy = false;
        public AutomaticRodController(ControlRodChannel[] linkedChannels) {
            this.linkedChannels = linkedChannels;
        }
        
        public void update() {
            thermalPower = core.getThermalPower();
            toControl.clear();
            toControl.addAll(Arrays.asList(linkedChannels));
            averagePower = 0;
            boolean upperLimit = false;
            boolean lowerLimit = false;
            boolean checkError = false;
            boolean checkBusy = false;
            for (ControlRodChannel channel: linkedChannels) {
                averagePower += channel.getNeutronPopulation()[0];
                if (channel.getPosition() == 0) {
                    upperLimit = true;
                } else if (channel.getPosition() == 1) {
                    lowerLimit = true;
                }
            }
            averagePower /= linkedChannels.length;
            ro = core.getReactivity();
            roSetpoint = 0 + ((setpoint - thermalPower) / 20000); 
            if (ro  > roSetpoint + 0.00005) {
                limit = lowerLimit;
                if (limit) {
                    checkError = true;
                }
                for (ControlRodChannel channel: linkedChannels) {
                    if (channel.getNeutronPopulation()[0] < averagePower * 0.95) {
                        toControl.remove(channel);
                    }
                }
                if (toControl.isEmpty()) {
                    toControl.addAll(Arrays.asList(linkedChannels));
                }
                for (ControlRodChannel rod: toControl) {
                    rod.setAutoState(2);
                    if (rod.getPosition() < 1) {
                        checkBusy = true;
                    }
                }
            } else if (ro < roSetpoint - 0.00005) {
                limit = upperLimit;
                if (fasrControl.getSequenceBlock()) {
                    error = true;
                    busy = false;
                    for (ControlRodChannel rod: linkedChannels) {
                        rod.setAutoState(1);
                    }
                    return;
                }
                for (ControlRodChannel channel: linkedChannels) {
                    if (channel.getNeutronPopulation()[0] > averagePower * 1.05) {
                        toControl.remove(channel);
                    }
                }
                if (toControl.isEmpty()) {
                    toControl.addAll(Arrays.asList(linkedChannels));
                }
                for (ControlRodChannel rod: toControl) {
                    rod.setAutoState(0);
                    if (rod.getPosition() > 0) {
                        checkBusy = true;
                    }
                }
            } else {
                limit = false;
                busy = false;
                for (ControlRodChannel rod: linkedChannels) {
                    rod.setAutoState(1);
                }
            }
            error = checkError;
            busy = checkBusy;
        }
        
        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
            if (!enabled) {
                for (ControlRodChannel channel: linkedChannels) {
                    channel.setAutoState(1);
                }
            }
        }
        
        public void setSetpoint(double setpoint) {
            this.setpoint = setpoint;
        }
        
        public double getSetpoint() {
            return setpoint;
        }
        
        public boolean hasError() {
            return error;
        }
        
        public boolean onLimit() {
            return limit;
        }
        
        public boolean isBusy() {
            return busy;
        }
    }
    
    public long getSimulationTime() {
        return simulationTime;
    }
    
    public void updateSimulationTime() {
        simulationTime++;
        timeUpdated = true;
    }
    
    public void resetTimeUpdatedFlag() {
        timeUpdated = false;
    }
    
    public boolean getTimeUpdatedFlag() {
        return timeUpdated;
    }
    
    public void recordEvent(String event) {
        eventLog.add(NPPMath.formatSecondsToDaysAndTime(simulationTime, false) + "  " + event);
    }
    
    class FluidAutomaticRodController implements Serializable {
    private static final long serialVersionUID = 5660065036421002896L;
    private double setpoint = 0.0;
    double ro, roSetpoint, thermalPower, averagePower;
    final ArrayList<ControlRodChannel> linkedChannels = new ArrayList<>();
    final ArrayList<ControlRodChannel> toControl = new ArrayList<>();
    private final boolean[] enabled = {false, false, false}; //{lar, 1ar, 2ar}
    private final boolean[] error = {false, false, false};
    private final boolean[] limit = {false, false, false};
    private final boolean[] busy = {false, false, false};
    private transient java.util.HashSet<ControlRodChannel> lacLimitRods = new java.util.HashSet<>();

        public void update() {
            thermalPower = core.getThermalPower();
            for (int i = 0; i < 3; i++) {
                busy[i] = false;
                error[i] = false;
                limit[i] = false;
            }
            if (lacLimitRods == null) {
                lacLimitRods = new java.util.HashSet<>();
            }
            lacLimitRods.clear();
            ReactorProtection protection = protection();
            if (protection.isAz2() || protection.isAz3() || protection.isAz4() || protection.isAz6()) {
                // Protection owns the rods it is driving this tick. Holding them here
                // cancelled the AZ-2, AZ-3 and AZ-4 insertion commands.
                if (!protection.isDrivingLac()) {
                    holdGroup(lar, 0);
                }
                if (!protection.isDrivingAr()) {
                    holdGroup(ar1, 1);
                    holdGroup(ar2, 2);
                }
                for (ControlRodChannel rod : lar) {
                    if (rod.getAutoState() == 2 && rod.getPosition() >= 0.999f) {
                        lacLimitRods.add(rod);
                    }
                }
                limit[0] = !lacLimitRods.isEmpty();
                return;
            }
            if (setpoint <= 0 && thermalPower > 1) {
                setpoint = thermalPower;
            }
            boolean lacOn = enabled[0];
            boolean ar1On = enabled[1];
            boolean ar2On = enabled[2];
            int workingAr = 0;
            int neededMove = 1;
            if (thermalPower > setpoint + 8) {
                neededMove = 2;
            } else if (thermalPower < setpoint - 8) {
                neededMove = 0;
            }
            if (ar1On && ar2On) {
                // Keep 1AR in control while it can still move the way the power error needs.
                // Hand over to 2AR only when 1AR is exhausted in that direction and 2AR can move.
                if (neededMove == 1 || canMove(ar1, neededMove) || !canMove(ar2, neededMove)) {
                    workingAr = 1;
                } else {
                    workingAr = 2;
                }
            } else if (ar1On) {
                workingAr = 1;
            } else if (ar2On) {
                workingAr = 2;
            }
            if (workingAr == 1) {
                drivePowerGroup(ar1, 1, thermalPower, setpoint);
                if (ar2On) {
                    markPowerGroup(ar2, 2, thermalPower, setpoint);
                }
                holdGroup(ar2, 2);
            } else if (workingAr == 2) {
                drivePowerGroup(ar2, 2, thermalPower, setpoint);
                if (ar1On) {
                    markPowerGroup(ar1, 1, thermalPower, setpoint);
                }
                holdGroup(ar1, 1);
            } else {
                holdGroup(ar1, 1);
                holdGroup(ar2, 2);
            }
            if (lacOn) {
                driveLac(workingAr != 0);
            } else {
                holdGroup(lar, 0);
            }
        }

        private void drivePowerGroup(ArrayList<ControlRodChannel> rods, int index, double power, double target) {
            int direction = markPowerGroup(rods, index, power, target);
            for (ControlRodChannel rod : rods) {
                rod.setAutoState(direction);
                if (direction != 1 && rod.getPosition() > 0 && rod.getPosition() < 1) {
                    busy[index] = true;
                }
            }
        }

        private int markPowerGroup(ArrayList<ControlRodChannel> rods, int index, double power, double target) {
            boolean inserted = groupAtLimit(rods, 1);
            boolean withdrawn = groupAtLimit(rods, 0);
            limit[index] = (power > target + 8 && inserted) || (power < target - 8 && withdrawn);
            error[index] = limit[index];
            int direction = 1;
            if (power > target + 8) {
                direction = 2;
            } else if (power < target - 8) {
                direction = fasrControl.getSequenceBlock() ? 1 : 0;
                if (fasrControl.getSequenceBlock()) {
                    error[index] = true;
                }
            }
            return direction;
        }

        private void driveLac(boolean shapingOnly) {
            ReactorProtection protection = protection();
            double average = 0;
            int zones = Math.min(lar.size(), protection.zoneCount());
            for (int z = 0; z < zones; z++) {
                average += protection.zoneDetectorPower(z);
            }
            average = zones == 0 ? 0 : average / zones;
            boolean anyBusy = false;
            boolean anyLimit = false;
            // With AR off, LAC also has to hold total power. The zone band alone can
            // leave every zone inside its limit while reactor power drifts away.
            boolean powerHigh = !shapingOnly && setpoint > 0 && thermalPower > setpoint + 8;
            boolean powerLow = !shapingOnly && setpoint > 0 && thermalPower < setpoint - 8;
            boolean lowZoneCanWithdraw = false;
            boolean highZoneCanInsert = false;
            if (powerLow || powerHigh) {
                for (int z = 0; z < zones; z++) {
                    double zonePower = protection.zoneDetectorPower(z);
                    ControlRodChannel rod = lar.get(z);
                    if (powerLow && zonePower < average && rod.getPosition() > 0.001f) {
                        lowZoneCanWithdraw = true;
                    }
                    if (powerHigh && zonePower > average && rod.getPosition() < 0.999f) {
                        highZoneCanInsert = true;
                    }
                }
            }
            for (int z = 0; z < zones; z++) {
                ControlRodChannel rod = lar.get(z);
                // Detector patches sit in the hotter interior, so their average is
                // the shaping target. Total power is held separately when AR is off.
                double zoneTarget = average;
                double zonePower = protection.zoneDetectorPower(z);
                int direction = 1;
                double band = 0.04;
                boolean insertForPower = powerHigh && (zonePower > zoneTarget || !highZoneCanInsert);
                boolean withdrawForPower = powerLow && (zonePower < zoneTarget || !lowZoneCanWithdraw);
                if (zonePower > zoneTarget * (1.0 + band) + 4 || insertForPower) {
                    direction = 2;
                } else if (zonePower < zoneTarget * (1.0 - band) - 4 || withdrawForPower) {
                    direction = fasrControl.getSequenceBlock() ? 1 : 0;
                }
                if ((direction == 2 && rod.getPosition() >= 1) || (direction == 0 && rod.getPosition() <= 0)) {
                    anyLimit = true;
                    lacLimitRods.add(rod);
                    direction = 1;
                }
                rod.setAutoState(direction);
                if (direction != 1) {
                    anyBusy = true;
                }
            }
            busy[0] = anyBusy;
            limit[0] = anyLimit;
            error[0] = anyLimit;
        }

        private void holdGroup(ArrayList<ControlRodChannel> rods, int index) {
            for (ControlRodChannel rod : rods) {
                if (!enabled[index] || index != 0) {
                    rod.setAutoState(1);
                }
            }
            if (!enabled[index]) {
                for (ControlRodChannel rod : rods) {
                    rod.setAutoState(1);
                }
            }
        }

        private boolean canMove(ArrayList<ControlRodChannel> rods, int direction) {
            for (ControlRodChannel rod : rods) {
                if (direction == 2 && rod.getPosition() < 0.999f) {
                    return true;
                }
                if (direction == 0 && rod.getPosition() > 0.001f) {
                    return true;
                }
            }
            return false;
        }

        private boolean groupAtLimit(ArrayList<ControlRodChannel> rods) {
            return groupAtLimit(rods, 0) || groupAtLimit(rods, 1);
        }

        private boolean groupAtLimit(ArrayList<ControlRodChannel> rods, int position) {
            if (rods.isEmpty()) {
                return false;
            }
            for (ControlRodChannel rod : rods) {
                if (position == 0 && rod.getPosition() > 0.001f) {
                    return false;
                }
                if (position == 1 && rod.getPosition() < 0.999f) {
                    return false;
                }
            }
            return true;
        }
        
        public void setSetpoint(double setpoint) {
            this.setpoint = setpoint;
        }
        
        public double getSetpoint() {
            return setpoint;
        }
        
        public boolean[] isEnabled() {
            return enabled;
        }
        
        public boolean[] hasError() {
            return error;
        }
        
        public boolean[] onLimit() {
            return limit;
        }

        public boolean isLacRodOnLimit(ControlRodChannel rod) {
            return lacLimitRods != null && lacLimitRods.contains(rod);
        }
        
        public boolean[] isBusy() {
            return busy;
        }
        
        public void enableLAR() {
            if (enabled[0]) {
                return;
            }
            linkedChannels.addAll(lar);
            enabled[0] = true;
        }
        
        public void disableLar() {
            if(!enabled[0]) {
                return;
            }
            lar.forEach(channel -> {
                channel.setAutoState(1);
            });
            linkedChannels.removeAll(lar);
            enabled[0] = false;
        }
        
        public void enable1AR() {
            if (enabled[1]) {
                return;
            }
            linkedChannels.addAll(ar1);
            enabled[1] = true;
        }
        
        public void disable1AR() {
            if (!enabled[1]) {
                return;
            }
            ar1.forEach(channel -> {
                channel.setAutoState(1);
            });
            linkedChannels.removeAll(ar1);
            enabled[1] = false;
        }
        
        public void enable2AR() {
            if (enabled[2]) {
                return;
            }
            linkedChannels.addAll(ar2);
            enabled[2] = true;
        }
        
        public void disable2AR() {
            if (!enabled[2]) {
                return;
            }
            ar2.forEach(channel -> {
                channel.setAutoState(1);
            });
            linkedChannels.removeAll(ar2);
            enabled[2] = false;
        }
    }
}
