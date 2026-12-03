package com.aerojudge.judge.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class DeviceIdentityService {
    private static final Logger logger = LoggerFactory.getLogger(DeviceIdentityService.class);
    private static final Path EEPROM = Path.of("/sys/bus/nvmem/devices/rv3028_eeprom0/nvmem");
    private static final Path PI_SERIAL = Path.of("/proc/device-tree/serial-number");
    private static final Pattern BUILD_MARK = Pattern.compile("[A-HJ-M][0-9]{2}");
    private static final Pattern BOARD_REVISION = Pattern.compile("[0-9]{1,2}\\.[0-9]{1,2}");
    private static final Pattern SERIAL = Pattern.compile("[A-Z0-9-]{1,8}");
    private String deviceId;
    private boolean warned;

    public synchronized Optional<String> getDeviceId() {
        if (deviceId != null) return Optional.of(deviceId);
        try {
            byte[] bytes = readEeprom();
            int end = 0;
            while (end < bytes.length && bytes[end] != 0) end++;
            String serial = null;
            if (end < bytes.length) {
                String[] fields = new String(bytes, 0, end, StandardCharsets.US_ASCII).split(";", -1);
                if (fields.length == 4 && "AJ1".equals(fields[0])
                        && BUILD_MARK.matcher(fields[1]).matches()
                        && BOARD_REVISION.matcher(fields[2]).matches()
                        && SERIAL.matcher(fields[3]).matches() && !"NO-SN".equals(fields[3]))
                    serial = fields[3];
            }
            if (serial == null) {
                String pi = readPiSerial().replace("\0", "").trim();
                if (!pi.matches("[0-9a-fA-F]{16}")) throw new IOException("invalid Pi hardware serial");
                serial = pi;
            }
            deviceId = serial;
            if (warned) logger.info("Device ID is now available: {}", deviceId);
            warned = false;
            return Optional.of(deviceId);
        } catch (IOException e) {
            if (!warned) logger.warn("Device ID could not be read: {}", e.getMessage());
            warned = true;
            return Optional.empty();
        }
    }

    protected byte[] readEeprom() throws IOException { return Files.readAllBytes(EEPROM); }
    protected String readPiSerial() throws IOException {
        return Files.readString(PI_SERIAL, StandardCharsets.US_ASCII);
    }
}
