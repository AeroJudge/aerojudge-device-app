package com.aerojudge.judge.dto;

import java.util.List;

public record PairingView(String phase, String deviceId, String code, int secondsRemaining,
        String managerName, String eventName, Boolean sameEvent,
        PairingRecord pairing, PairingRequest pendingRequest, List<ManagerAnnouncement> managers) {}
