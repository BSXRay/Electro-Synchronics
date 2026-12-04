package de.yumii.electrosynchronics.alternator;

import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.config.CRotor;
import net.createmod.catnip.config.ConfigBase;

import java.lang.reflect.Field;

/**
 * 1:1 copy of CEE 1.2.0's {@code com.george_vi.electroenergetics.content.rotor.VirtualRotor}
 * (its advance()/swing() are package-private there, so it can't be reused directly).
 */
public class VirtualRotor {
    public float rpm;
    public float stress;
    public double voltage;

    /**
     * Used as speed instead of rpm.
     */
    public double actualOmega;
    public double angle;

    public int totalMicroTicks;

    double torqueAccumulated;
    double angleError;

    void advance() {
        angle = (angle + actualOmega) % 360;
        if (Double.isNaN(angle))
            angle = 0;
    }

    void swing() {
        double inertia = 30000;
        double damping = 0.1;
        double nominalOmega = 360 * (rpm / hertzPerRPM()) / 20 / totalMicroTicks;

        double netEnergy = torqueAccumulated;

        angleError += netEnergy / inertia;
        angleError *= (1.0 - damping);

        actualOmega = nominalOmega + (angleError / totalMicroTicks);

        torqueAccumulated = 0;
    }

    // CEE 1.2.0 config "hertzPerRPM"; compile jar is older and lacks it, so read it reflectively.
    private static final Field HERTZ_PER_RPM;

    static {
        Field f = null;
        try {
            f = CRotor.class.getField("hertzPerRPM");
        } catch (NoSuchFieldException ignored) {
        }
        HERTZ_PER_RPM = f;
    }

    static double hertzPerRPM() {
        if (HERTZ_PER_RPM != null) {
            try {
                Object value = HERTZ_PER_RPM.get(CEEConfigs.server().rotorValues);
                if (value instanceof ConfigBase.ConfigFloat cf)
                    return cf.get();
            } catch (IllegalAccessException ignored) {
            }
        }
        return 6.4;
    }
}
