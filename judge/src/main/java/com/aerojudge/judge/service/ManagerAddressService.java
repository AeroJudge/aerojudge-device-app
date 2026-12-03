package com.aerojudge.judge.service;

import java.io.IOException;
import java.net.InetAddress;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

@Service
public class ManagerAddressService {
    public static final int MANAGER_HTTP_PORT = 8080;
    private final PairingStore pairingStore;
    private final Map<String, InetAddress> addresses = new ConcurrentHashMap<>();

    public ManagerAddressService(PairingStore pairingStore) { this.pairingStore = pairingStore; }

    public void recordManager(String managerId, InetAddress source) {
        addresses.put(managerId, source);
    }

    public Optional<String> getBaseUrl() {
        return pairingStore.get().map(pairing -> addresses.get(pairing.managerId()))
                .map(address -> "http://" + address.getHostAddress() + ":" + MANAGER_HTTP_PORT);
    }

    public String requireBaseUrl() throws IOException {
        if (pairingStore.get().isEmpty()) throw new IOException("This device is not paired with an Event Manager.");
        return getBaseUrl().orElseThrow(() -> new IOException("The paired Event Manager has not been found on the network."));
    }
}
