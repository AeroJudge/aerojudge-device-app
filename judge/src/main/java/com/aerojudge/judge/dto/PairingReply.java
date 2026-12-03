package com.aerojudge.judge.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PairingReply(String result, String deviceId, String message) {
    public static PairingReply ok(String deviceId) { return new PairingReply("ok", deviceId, null); }
    public static PairingReply rejected(String message) { return new PairingReply("rejected", null, message); }
}
