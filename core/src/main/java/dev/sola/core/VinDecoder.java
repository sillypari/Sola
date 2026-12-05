package dev.sola.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** Model and generation rules adapted from OlaVinLookup's offline VIN decoder. */
public final class VinDecoder {
    private static final Pattern VIN = Pattern.compile("[A-HJ-NPR-Z0-9]{17}");

    public static final class Identity {
        public final String model;
        public final String generation;
        public final String nominalBattery;

        private Identity(String model, int generation, String nominalBattery) {
            this.model = model;
            this.generation = "Gen " + generation;
            this.nominalBattery = nominalBattery;
        }
    }

    private VinDecoder() {}

    public static Identity decode(String rawVin) {
        if (rawVin == null) return null;
        String vin = rawVin.trim().toUpperCase(Locale.ROOT);
        if (!VIN.matcher(vin).matches()) return null;
        String series = vin.substring(0, 5);
        switch (series) {
            case "P53AB":
            case "P53AC": return new Identity("Ola S1", 1, "3.0 kWh");
            case "P53AF": return new Identity("Ola S1 Pro / Pro Upgrade", 1, "4.0 kWh");
            case "P53AU": return new Identity("Ola S1 Air", 2, "3.0 kWh");
            case "P53AW": return new Identity("Ola S1 Pro", 2, "4.0 kWh");
            case "P53BA": return new Identity("Ola S1 X+ Phase 1", 2, "3.0 kWh");
            case "P53BD": return new Identity("Ola S1 X+ Phase 1", 2, "3.0 / 4.0 kWh");
            case "P53BE": return new Identity("Ola S1 X+ Phase 2", 2, "3.0 kWh");
            case "P53BF": return new Identity("Ola S1 X+ Phase 2", 2, "4.0 kWh");
            case "P53BP": return new Identity("Ola S1 Pro", 3, "3.0 kWh");
            case "P53BR": return new Identity("Ola S1 Pro", 3, "4.0 kWh");
            case "P53BS": return new Identity("Ola S1 Pro+", 3, "4.0 kWh");
            case "P53BT": return new Identity("Ola S1 X+", 3, "4.0 kWh");
            case "P53BU": return new Identity("Ola S1 X", 3, "4.0 kWh");
            case "P53BV": return new Identity("Ola S1 X", 3, "3.0 kWh");
            case "P53BW": return new Identity("Ola S1 X", 3, "2.0 kWh");
            case "P53CC": return new Identity("Ola S1 Pro+ (4680)", 3, "5.2 kWh");
            case "P53BB":
            case "P53BC":
            case "P53BG": return new Identity("Ola S1 X", 2, "2.0 / 3.0 kWh");
            case "P53BH":
            case "P53BJ":
            case "P53BK": return new Identity("Ola Roadster X", 3, "");
            case "P53BX": return new Identity("Ola Roadster X+", 3, "");
            case "P53AD": return new Identity("Ola S1 family", 1, "");
            default:
                if (series.startsWith("P53A") && "EGHJKLMNPR".indexOf(series.charAt(4)) >= 0) {
                    return new Identity("Ola S1 Pro family", 1, "4.0 kWh");
                }
                return null;
        }
    }
}
