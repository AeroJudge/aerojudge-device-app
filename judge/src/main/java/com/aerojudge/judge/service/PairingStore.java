package com.aerojudge.judge.service;

import com.aerojudge.judge.dto.PairingRecord;
import com.aerojudge.judge.utils.SettingUtils;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PairingStore {
    private static final Logger logger = LoggerFactory.getLogger(PairingStore.class);
    private final Path file;
    private PairingRecord pairing;

    public PairingStore() { this(Path.of(SettingUtils.getApplicationConfigPath(), "pairing.json")); }

    PairingStore(Path file) {
        this.file = file;
        if (!Files.exists(file)) return;
        try {
            JsonObject object = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            pairing = new PairingRecord(value(object, "managerId"), optionalName(object, "managerName"),
                    value(object, "eventId"), optionalName(object, "eventName"));
        } catch (Exception e) {
            logger.warn("Could not read pairing file {}: {}", file, e.getMessage());
        }
    }

    private static String value(JsonObject object, String name) {
        if (!object.has(name) || !object.get(name).isJsonPrimitive()
                || !object.get(name).getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("invalid " + name);
        String value = object.get(name).getAsString();
        if (("managerId".equals(name) || "eventId".equals(name)) && value.isBlank())
            throw new IllegalArgumentException("blank " + name);
        return value;
    }

    private static String optionalName(JsonObject object, String name) {
        if (!object.has(name)) throw new IllegalArgumentException("missing " + name);
        if (object.get(name).isJsonNull()) return null;
        return value(object, name);
    }

    public synchronized Optional<PairingRecord> get() { return Optional.ofNullable(pairing); }

    public synchronized void save(PairingRecord record) throws IOException {
        Path temporary = Files.createTempFile(file.getParent(), "pairing-", ".tmp");
        try {
            Files.writeString(temporary, new GsonBuilder().serializeNulls().create().toJson(record), StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            pairing = record;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
