package com.harlley.guardian.application.port.out;

import java.io.IOException;

public interface AlarmZoneManagementPort {

    boolean isBypassed(int zoneNumber) throws IOException;

    void setBypassed(int zoneNumber, boolean bypassed) throws IOException;
}