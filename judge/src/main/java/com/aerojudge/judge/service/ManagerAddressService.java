package com.aerojudge.judge.service;

import com.aerojudge.judge.dto.ManagerAnnouncement;
import java.io.IOException;
import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

@Service
public class ManagerAddressService {
    public static final int MANAGER_HTTP_PORT = 8080;
    private static final long AVAILABLE_NANOS = TimeUnit.SECONDS.toNanos(15);
    private final PairingStore pairingStore;
    private final Map<String, HeardManager> managers = new ConcurrentHashMap<>();

    private record HeardManager(InetAddress address, String eventId, long lastHeardNanos) {}

    public ManagerAddressService(PairingStore pairingStore) { this.pairingStore = pairingStore; }

    protected long nanoTime() { return System.nanoTime(); }

    public void recordManager(String managerId, String eventId, InetAddress source) {
        managers.put(managerId, new HeardManager(source, eventId, nanoTime()));
    }

    public List<ManagerAnnouncement> recentManagers() {
        long now = nanoTime();
        return managers.entrySet().stream()
                .filter(entry -> recent(entry.getValue(), now))
                .map(entry -> new ManagerAnnouncement(entry.getKey(), entry.getValue().eventId()))
                .toList();
    }

    public Optional<String> getBaseUrl() {
        long now = nanoTime();
        return pairingStore.get().flatMap(pairing -> Optional.ofNullable(managers.get(pairing.managerId()))
                .filter(manager -> recent(manager, now) && pairing.eventId().equals(manager.eventId()))
                .map(manager -> "http://" + manager.address().getHostAddress() + ":" + MANAGER_HTTP_PORT));
    }

    public String requireBaseUrl() throws IOException {
        if (pairingStore.get().isEmpty()) throw new IOException("This device is not paired with an Event Manager.");
        Optional<String> baseUrl = getBaseUrl();
        if (baseUrl.isPresent()) return baseUrl.get();
        var pairing = pairingStore.get().orElseThrow();
        HeardManager manager = managers.get(pairing.managerId());
        if (manager != null && recent(manager, nanoTime()) && !pairing.eventId().equals(manager.eventId()))
            throw new IOException("The paired Event Manager has a different event open.");
        throw new IOException("The paired Event Manager has not been found on the network.");
    }

    private static boolean recent(HeardManager manager, long now) {
        long age = now - manager.lastHeardNanos();
        return age >= 0 && age <= AVAILABLE_NANOS;
    }
}
