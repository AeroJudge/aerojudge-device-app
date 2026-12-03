package com.aerojudge.judge.dto;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public record DiscoveryConfig(String multicastGroup, int multicastPort,
        int announcementIntervalMs, int announcementJitterMs, int ttl) {
    private static final Logger logger = LoggerFactory.getLogger(DiscoveryConfig.class);

    public static DiscoveryConfig defaults() {
        return new DiscoveryConfig("239.192.0.10", 41000, 5000, 500, 1);
    }

    public static DiscoveryConfig load(Path file) {
        if (!Files.exists(file)) return defaults();
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(file));
            if (!parsed.isJsonObject()) throw new IllegalArgumentException("expected a JSON object");
            JsonObject object = parsed.getAsJsonObject();
            JsonElement groupValue = object.get("multicastGroup");
            if (groupValue == null || !groupValue.isJsonPrimitive()
                    || !groupValue.getAsJsonPrimitive().isString())
                throw new IllegalArgumentException("invalid multicastGroup");
            String group = groupValue.getAsString();
            if (!group.matches("[0-9]+\\.[0-9]+\\.[0-9]+\\.[0-9]+"))
                throw new IllegalArgumentException("invalid multicastGroup");
            InetAddress address = InetAddress.getByName(group);
            if (!(address instanceof Inet4Address) || !address.isMulticastAddress())
                throw new IllegalArgumentException("invalid multicastGroup");
            int port = number(object, "multicastPort");
            int interval = number(object, "announcementIntervalMs");
            int jitter = number(object, "announcementJitterMs");
            int ttl = number(object, "ttl");
            if (port < 1 || port > 65535 || interval < 1 || jitter < 0 || jitter >= interval || ttl < 1 || ttl > 255)
                throw new IllegalArgumentException("value outside allowed range");
            return new DiscoveryConfig(group, port, interval, jitter, ttl);
        } catch (Exception e) {
            logger.warn("Invalid discovery configuration {}: {}. Using defaults.", file, e.getMessage());
            return defaults();
        }
    }

    private static int number(JsonObject object, String name) {
        JsonElement value = object.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !value.getAsString().matches("-?[0-9]+"))
            throw new IllegalArgumentException("invalid " + name);
        return Integer.parseInt(value.getAsString());
    }
}
