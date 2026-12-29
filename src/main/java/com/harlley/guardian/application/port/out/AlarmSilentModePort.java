package com.harlley.guardian.application.port.out;

import java.io.IOException;

public interface AlarmSilentModePort {

    boolean isEnabled() throws IOException;

    void setEnabled(boolean enabled) throws IOException;
}