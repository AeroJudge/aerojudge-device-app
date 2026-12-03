package com.aerojudge.judge.service;

import com.aerojudge.judge.dto.CompDTO;
import com.aerojudge.judge.dto.DiscoveryConfig;
import com.aerojudge.judge.dto.ManagerAnnouncement;
import com.aerojudge.judge.utils.SettingUtils;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
public class DiscoveryService {
    private static final Logger logger = LoggerFactory.getLogger(DiscoveryService.class);
    private static final Gson gson = new Gson();
    private final DeviceIdentityService identity;
    private final PairingStore pairingStore;
    private final PairingService pairingService;
    private final CompService compService;
    private final ManagerAddressService managerAddress;
    private volatile boolean running;
    private volatile MulticastSocket socket;
    private Thread worker;

    public DiscoveryService(DeviceIdentityService identity, PairingStore pairingStore,
            PairingService pairingService, CompService compService, ManagerAddressService managerAddress) {
        this.identity = identity;
        this.pairingStore = pairingStore;
        this.pairingService = pairingService;
        this.compService = compService;
        this.managerAddress = managerAddress;
    }

    @EventListener(ApplicationReadyEvent.class)
    public synchronized void start() {
        if (running) return;
        running = true;
        worker = new Thread(this::run, "device-discovery");
        worker.setDaemon(true);
        worker.start();
    }

    @PreDestroy
    public synchronized void stop() {
        running = false;
        if (socket != null) socket.close();
        if (worker != null) worker.interrupt();
    }

    private void run() {
        DiscoveryConfig config = DiscoveryConfig.load(Path.of(SettingUtils.getApplicationConfigPath(), "config", "discovery.json"));
        InetAddress group;
        try { group = InetAddress.getByName(config.multicastGroup()); }
        catch (Exception e) { logger.error("Discovery group could not be resolved", e); return; }
        Set<String> joinedAddresses = null;
        boolean networkFailed = false;
        while (running) {
            try {
                Set<String> currentAddresses = ipv4Addresses();
                if (socket == null || !currentAddresses.equals(joinedAddresses)) {
                    if (socket != null) socket.close();
                    MulticastSocket opened = new MulticastSocket(config.multicastPort());
                    try {
                        opened.setTimeToLive(config.ttl());
                        opened.joinGroup(group);
                        opened.setSoTimeout(1000);
                    } catch (Exception e) {
                        opened.close();
                        throw e;
                    }
                    socket = opened;
                    joinedAddresses = currentAddresses;
                    if (networkFailed) logger.info("Discovery network is available again");
                    networkFailed = false;
                }
                Optional<String> deviceId = identity.getDeviceId();
                if (deviceId.isPresent()) {
                    CompDTO comp = compService.isCurrentComp() ? compService.getComp() : null;
                    String eventId = comp == null ? null : Integer.toString(comp.getComp_id());
                    String managerId = pairingStore.get().map(pairing -> pairing.managerId()).orElse(null);
                    byte[] data = buildAnnouncement(deviceId.get(), managerId, eventId,
                            pairingService.isCodeDisplayed()).getBytes(StandardCharsets.UTF_8);
                    socket.send(new DatagramPacket(data, data.length, group, config.multicastPort()));
                }
                long jitter = config.announcementJitterMs() == 0 ? 0
                        : ThreadLocalRandom.current().nextLong(-config.announcementJitterMs(),
                                (long) config.announcementJitterMs() + 1);
                long until = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(config.announcementIntervalMs() + jitter);
                while (running && System.nanoTime() < until) {
                    byte[] buffer = new byte[1025];
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    try {
                        socket.receive(packet);
                        parseManagerAnnouncement(packet.getData(), packet.getLength())
                                .ifPresent(manager -> managerAddress.recordManager(
                                        manager.id(), manager.eventId(), packet.getAddress()));
                    } catch (SocketTimeoutException ignored) { }
                }
            } catch (Exception e) {
                if (running && !networkFailed) logger.warn("Discovery network is unavailable: {}", e.getMessage());
                networkFailed = true;
                if (socket != null) socket.close();
                socket = null;
                try { Thread.sleep(config.announcementIntervalMs()); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
            }
        }
    }

    private static Set<String> ipv4Addresses() throws Exception {
        Set<String> addresses = new HashSet<>();
        var interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface network = interfaces.nextElement();
            if (!network.isUp() || network.isLoopback()) continue;
            var values = network.getInetAddresses();
            while (values.hasMoreElements()) {
                InetAddress address = values.nextElement();
                if (address instanceof Inet4Address && !address.isLoopbackAddress())
                    addresses.add(address.getHostAddress());
            }
        }
        return addresses;
    }

    static String buildAnnouncement(String deviceId, String managerId, String eventId, boolean pairing) {
        return "{\"protocol\":\"aerojudge\",\"version\":1,\"type\":\"device\",\"id\":"
                + gson.toJson(deviceId) + ",\"managerId\":" + gson.toJson(managerId)
                + ",\"eventId\":" + gson.toJson(eventId) + (pairing ? ",\"pairing\":true" : "") + "}";
    }

    static Optional<ManagerAnnouncement> parseManagerAnnouncement(byte[] data, int length) {
        if (length < 1 || length > 1024 || length > data.length) return Optional.empty();
        try {
            JsonElement parsed = JsonParser.parseString(new String(data, 0, length, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) return Optional.empty();
            JsonObject object = parsed.getAsJsonObject();
            if (!"aerojudge".equals(string(object, "protocol"))
                    || !"manager".equals(string(object, "type"))
                    || !object.has("version") || !object.get("version").isJsonPrimitive()
                    || !object.get("version").getAsJsonPrimitive().isNumber()
                    || !"1".equals(object.get("version").getAsString())) return Optional.empty();
            String id = string(object, "id");
            if (id == null || id.isBlank() || !object.has("eventId")) return Optional.empty();
            JsonElement event = object.get("eventId");
            if (event.isJsonNull()) return Optional.of(new ManagerAnnouncement(id, null));
            String eventId = string(object, "eventId");
            return eventId == null || eventId.isBlank() ? Optional.empty()
                    : Optional.of(new ManagerAnnouncement(id, eventId));
        } catch (Exception e) { return Optional.empty(); }
    }

    private static String string(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : null;
    }
}
