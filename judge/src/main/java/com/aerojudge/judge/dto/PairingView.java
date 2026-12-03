package com.aerojudge.judge.dto;

public record PairingView(String phase, String deviceId, String code, int secondsRemaining,
        String managerName, String eventName, Boolean sameEvent,
        PairingRecord pairing, PairingRequest pendingRequest) {}
