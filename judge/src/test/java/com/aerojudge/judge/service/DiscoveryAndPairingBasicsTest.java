package com.aerojudge.judge.service;

import com.aerojudge.judge.dto.DiscoveryConfig;
import com.aerojudge.judge.dto.ManagerAnnouncement;
import com.aerojudge.judge.dto.PairingRecord;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DiscoveryAndPairingBasicsTest {
    private Path workspaceTemp() throws IOException {
        return Files.createTempDirectory(Path.of("target"), "discovery-test-");
    }

    @Test void configurationDefaultsValidAndInvalidFiles() throws Exception {
        Path file = workspaceTemp().resolve("discovery.json");
        assertEquals(DiscoveryConfig.defaults(), DiscoveryConfig.load(file));
        Files.writeString(file, """
                {"multicastGroup":"239.192.0.11","multicastPort":41001,
                "announcementIntervalMs":6000,"announcementJitterMs":100,"ttl":2}
                """);
        assertEquals(new DiscoveryConfig("239.192.0.11", 41001, 6000, 100, 2), DiscoveryConfig.load(file));
        List<String> invalid = List.of("[]", "{", "{}",
                "{\"multicastGroup\":\"127.0.0.1\",\"multicastPort\":41000,\"announcementIntervalMs\":5000,\"announcementJitterMs\":500,\"ttl\":1}",
                "{\"multicastGroup\":\"239.192.0.10\",\"multicastPort\":0,\"announcementIntervalMs\":5000,\"announcementJitterMs\":500,\"ttl\":1}",
                "{\"multicastGroup\":\"239.192.0.10\",\"multicastPort\":41000,\"announcementIntervalMs\":0,\"announcementJitterMs\":500,\"ttl\":1}",
                "{\"multicastGroup\":\"239.192.0.10\",\"multicastPort\":41000,\"announcementIntervalMs\":5000,\"announcementJitterMs\":5000,\"ttl\":1}",
                "{\"multicastGroup\":\"239.192.0.10\",\"multicastPort\":41000,\"announcementIntervalMs\":5000,\"announcementJitterMs\":500,\"ttl\":256}",
                "{\"multicastGroup\":\"239.192.0.10\",\"multicastPort\":\"41000\",\"announcementIntervalMs\":5000,\"announcementJitterMs\":500,\"ttl\":1}");
        for (String content : invalid) {
            Files.writeString(file, content);
            assertEquals(DiscoveryConfig.defaults(), DiscoveryConfig.load(file), content);
        }
        String valid = "{\"multicastGroup\":\"239.192.0.10\",\"multicastPort\":41000,\"announcementIntervalMs\":5000,\"announcementJitterMs\":500,\"ttl\":1}";
        for (String field : List.of("multicastGroup", "multicastPort", "announcementIntervalMs", "announcementJitterMs", "ttl")) {
            var object = JsonParser.parseString(valid).getAsJsonObject();
            object.remove(field);
            Files.writeString(file, object.toString());
            assertEquals(DiscoveryConfig.defaults(), DiscoveryConfig.load(file), field);
        }
        for (String field : List.of("multicastPort", "announcementIntervalMs", "announcementJitterMs", "ttl")) {
            var object = JsonParser.parseString(valid).getAsJsonObject();
            object.addProperty(field, "wrong type");
            Files.writeString(file, object.toString());
            assertEquals(DiscoveryConfig.defaults(), DiscoveryConfig.load(file), field);
        }
        for (String invalidValue : List.of("0", "65536")) {
            var object = JsonParser.parseString(valid).getAsJsonObject();
            object.addProperty("multicastPort", Integer.parseInt(invalidValue));
            Files.writeString(file, object.toString());
            assertEquals(DiscoveryConfig.defaults(), DiscoveryConfig.load(file));
        }
        for (String fieldAndValue : List.of("announcementIntervalMs:0", "announcementJitterMs:-1",
                "announcementJitterMs:5000", "ttl:0", "ttl:256")) {
            String[] parts = fieldAndValue.split(":");
            var object = JsonParser.parseString(valid).getAsJsonObject();
            object.addProperty(parts[0], Integer.parseInt(parts[1]));
            Files.writeString(file, object.toString());
            assertEquals(DiscoveryConfig.defaults(), DiscoveryConfig.load(file), fieldAndValue);
        }
        var wrongGroupType = JsonParser.parseString(valid).getAsJsonObject();
        wrongGroupType.addProperty("multicastGroup", 239);
        Files.writeString(file, wrongGroupType.toString());
        assertEquals(DiscoveryConfig.defaults(), DiscoveryConfig.load(file));
    }

    @Test void deviceIdentityRetriesAndFallsBack() {
        class Identity extends DeviceIdentityService {
            byte[] eeprom;
            String pi = "000000001234abcd\0";
            boolean fail;
            @Override protected byte[] readEeprom() throws IOException {
                if (fail) throw new IOException("EEPROM unavailable");
                return eeprom;
            }
            @Override protected String readPiSerial() throws IOException {
                if (pi == null) throw new IOException("Pi serial unavailable");
                return pi;
            }
        }
        Identity id = new Identity();
        id.fail = true;
        assertTrue(id.getDeviceId().isEmpty());
        id.fail = false;
        id.eeprom = "AJ1;A12;1.2;DPG-131\0".getBytes(StandardCharsets.US_ASCII);
        assertEquals("DPG-131", id.getDeviceId().orElseThrow());
        id.eeprom = new byte[0];
        assertEquals("DPG-131", id.getDeviceId().orElseThrow());
        for (String record : List.of("AJ1;A12;1.2;NO-SN\0", "\0", "AJ1;BAD;1.2;DPG-131\0")) {
            Identity fallback = new Identity();
            fallback.eeprom = record.getBytes(StandardCharsets.US_ASCII);
            assertEquals("000000001234abcd", fallback.getDeviceId().orElseThrow());
        }
        Identity missingPi = new Identity();
        missingPi.eeprom = new byte[0];
        missingPi.pi = null;
        assertTrue(missingPi.getDeviceId().isEmpty());
    }

    @Test void announcementsAndManagerPackets() {
        String manager = "317b6d34-06aa-45ad-a45d-3b3d541477ca";
        assertEquals("{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"device\",\"id\":\"DPG-131\",\"managerId\":"
                + "\"" + manager + "\",\"eventId\":\"1599\"}",
                DiscoveryService.buildAnnouncement("DPG-131", manager, "1599", false));
        assertEquals("{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"device\",\"id\":\"DPG-131\",\"managerId\":null,\"eventId\":null}",
                DiscoveryService.buildAnnouncement("DPG-131", null, null, false));
        assertTrue(DiscoveryService.buildAnnouncement("DPG-131", null, "0", false).contains("\"eventId\":\"0\""));
        assertEquals("{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"device\",\"id\":\"DPG-131\",\"managerId\":\""
                + manager + "\",\"eventId\":\"1599\",\"pairing\":true}",
                DiscoveryService.buildAnnouncement("DPG-131", manager, "1599", true));
        String accepted = "{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"manager\",\"id\":\"" + manager + "\",\"eventId\":\"1599\"}";
        byte[] bytes = accepted.getBytes(StandardCharsets.UTF_8);
        assertEquals(new ManagerAnnouncement(manager, "1599"),
                DiscoveryService.parseManagerAnnouncement(bytes, bytes.length).orElseThrow());
        String noEvent = accepted.replace("\"1599\"", "null");
        byte[] noEventBytes = noEvent.getBytes(StandardCharsets.UTF_8);
        assertEquals(new ManagerAnnouncement(manager, null),
                DiscoveryService.parseManagerAnnouncement(noEventBytes, noEventBytes.length).orElseThrow());
        for (String field : List.of("protocol", "version", "type", "id", "eventId")) {
            var object = JsonParser.parseString(accepted).getAsJsonObject();
            object.remove(field);
            byte[] missing = object.toString().getBytes(StandardCharsets.UTF_8);
            assertTrue(DiscoveryService.parseManagerAnnouncement(missing, missing.length).isEmpty(), field);
        }
        for (String value : List.of("123", "true", "\"\"")) {
            String invalid = accepted.replace("\"1599\"", value);
            byte[] invalidBytes = invalid.getBytes(StandardCharsets.UTF_8);
            assertTrue(DiscoveryService.parseManagerAnnouncement(invalidBytes, invalidBytes.length).isEmpty(), value);
        }
        for (String invalid : List.of("not JSON", "[]", "{}", "{\"type\":\"manager\",\"version\":1,\"id\":\"x\"}",
                "{\"protocol\":\"other\",\"version\":1,\"type\":\"manager\",\"id\":\"x\"}",
                "{\"protocol\":\"aerojudge\",\"type\":\"manager\",\"id\":\"x\"}",
                "{\"protocol\":\"aerojudge\",\"version\":2,\"type\":\"manager\",\"id\":\"x\"}",
                "{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"device\",\"id\":\"x\"}",
                "{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"unknown\",\"id\":\"x\"}",
                "{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"manager\",\"id\":\"\"}",
                "{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"manager\"}")) {
            byte[] invalidBytes = invalid.getBytes(StandardCharsets.UTF_8);
            assertTrue(DiscoveryService.parseManagerAnnouncement(invalidBytes, invalidBytes.length).isEmpty(), invalid);
        }
        assertTrue(DiscoveryService.parseManagerAnnouncement(new byte[1025], 1025).isEmpty());
    }

    @Test void pairingStorageAndManagerAddress() throws Exception {
        Path file = workspaceTemp().resolve("pairing.json");
        PairingStore store = new PairingStore(file);
        class Address extends ManagerAddressService {
            long time;
            Address(PairingStore pairingStore) { super(pairingStore); }
            @Override protected long nanoTime() { return time; }
            void advanceSeconds(long seconds) { time += TimeUnit.SECONDS.toNanos(seconds); }
        }
        Address address = new Address(store);
        assertTrue(store.get().isEmpty());
        assertEquals("This device is not paired with an Event Manager.",
                assertThrows(IOException.class, address::requireBaseUrl).getMessage());
        PairingRecord record = new PairingRecord("manager-a", "Laptop", "1599", "Nationals");
        store.save(record);
        assertEquals(record, new PairingStore(file).get().orElseThrow());
        assertEquals("The paired Event Manager has not been found on the network.",
                assertThrows(IOException.class, address::requireBaseUrl).getMessage());
        address.recordManager("manager-b", "1599", InetAddress.getByName("192.168.8.22"));
        assertTrue(address.recentManagers().contains(new ManagerAnnouncement("manager-b", "1599")));
        assertTrue(address.getBaseUrl().isEmpty());
        address.recordManager("manager-a", "1599", InetAddress.getByName("192.168.8.10"));
        assertEquals("http://192.168.8.10:8080", address.requireBaseUrl());
        address.recordManager("manager-a", "1600", InetAddress.getByName("192.168.8.11"));
        assertEquals("The paired Event Manager has a different event open.",
                assertThrows(IOException.class, address::requireBaseUrl).getMessage());
        address.recordManager("manager-a", null, InetAddress.getByName("192.168.8.11"));
        assertTrue(address.getBaseUrl().isEmpty());
        address.recordManager("manager-a", "1599", InetAddress.getByName("192.168.8.11"));
        assertEquals("http://192.168.8.11:8080", address.requireBaseUrl());
        address.advanceSeconds(15);
        assertEquals("http://192.168.8.11:8080", address.requireBaseUrl());
        address.advanceSeconds(1);
        assertTrue(address.getBaseUrl().isEmpty());
        assertTrue(address.recentManagers().isEmpty());
        address.recordManager("manager-a", "1599", InetAddress.getByName("192.168.8.12"));
        assertEquals("http://192.168.8.12:8080", address.requireBaseUrl());
        PairingRecord unnamed = new PairingRecord("manager-a", null, "1599", null);
        store.save(unnamed);
        assertEquals(unnamed, new PairingStore(file).get().orElseThrow());
        Files.writeString(file, "{broken");
        assertTrue(new PairingStore(file).get().isEmpty());
    }
}
