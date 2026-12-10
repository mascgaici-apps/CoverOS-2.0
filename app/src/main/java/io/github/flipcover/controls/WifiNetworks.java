package io.github.flipcover.controls;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative reader for AOSP shell tables. No credentials, commands or persistence. */
final class WifiNetworks {
    private static final Pattern MAC = Pattern.compile("(?i)[0-9a-f]{2}(?::[0-9a-f]{2}){5}");
    private static final Pattern SCAN_ROW = Pattern.compile(
        "^\\s*([0-9a-fA-F]{2}(?::[0-9a-fA-F]{2}){5})\\s+(\\d+)\\s+(-?\\d+)\\s+(\\S+)\\s+(.+?)\\s+(\\[[^]]+\\](?:\\[[^]]+\\])*)\\s*$"
    );

    record Network(String name, boolean saved, boolean connected) { }

    static List<Network> read(String status, String saved, String scanned) {
        LinkedHashMap<String, Network> networks = new LinkedHashMap<>();
        String current = connectedName(status);
        if (!current.isEmpty()) networks.put(current, new Network(current, false, true));
        readSaved(saved, current, networks);
        readScanned(scanned, current, networks);
        return new ArrayList<>(networks.values());
    }

    private static String connectedName(String status) {
        for (String line : status.split("\\R")) {
            if (!line.startsWith("Wifi is connected to ")) continue;
            String name = line.substring(21).trim();
            if (name.length() > 1 && name.startsWith("\"") && name.endsWith("\"")) {
                name = name.substring(1, name.length() - 1);
            }
            return name.equals("<unknown ssid>") ? "" : name;
        }
        return "";
    }

    private static void readSaved(String output, String current, LinkedHashMap<String, Network> networks) {
        String[] lines = output.split("\\R");
        int header = -1, ssidStart = -1, ssidEnd = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].contains("Network Id") || !lines[i].contains("SSID")) continue;
            header = i;
            ssidStart = Math.max(lines[i].indexOf("SSID"), 13);
            ssidEnd = lines[i].indexOf("Security type", ssidStart);
            if (ssidEnd < 0) ssidEnd = lines[i].indexOf("BSSID", ssidStart);
            if (ssidEnd < 0) ssidEnd = ssidStart + 32;
            break;
        }
        if (header < 0) return;
        for (int i = header + 1; i < lines.length && networks.size() < 30; i++) {
            String line = lines[i];
            if (line.trim().isEmpty()) continue;
            String name = tabularSavedName(line);
            if (name.isEmpty()) {
                int split = Math.min(ssidStart, line.length());
                if (!line.substring(0, split).trim().matches("[0-9]+")) continue;
                if (ssidEnd <= ssidStart || line.length() <= ssidStart) continue;
                name = line.substring(ssidStart, Math.min(ssidEnd, line.length())).trim();
            }
            if (!name.isEmpty()) networks.put(name, new Network(name, true, name.equals(current)));
        }
    }

    private static String tabularSavedName(String line) {
        if (line.indexOf('\t') < 0) return "";
        String[] columns = line.split("\\t", -1);
        return columns.length >= 2 && columns[0].trim().matches("[0-9]+")
            ? columns[1].trim() : "";
    }

    private static void readScanned(String output, String current, LinkedHashMap<String, Network> networks) {
        if (!output.contains("BSSID") || !output.contains("SSID")) return;
        for (String line : output.split("\\R")) {
            if (networks.size() >= 30) break;
            String name = scannedName(line);
            if (!name.isEmpty()) networks.putIfAbsent(name, new Network(name, false, name.equals(current)));
        }
    }

    private static String scannedName(String line) {
        Matcher row = SCAN_ROW.matcher(line);
        if (row.matches()) return row.group(5).trim();

        if (line.length() >= 56 && MAC.matcher(line.substring(1, 18)).matches()) {
            return line.substring(56, Math.min(88, line.length())).trim();
        }
        return "";
    }
}
