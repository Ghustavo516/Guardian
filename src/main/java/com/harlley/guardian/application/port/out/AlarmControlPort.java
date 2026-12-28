package com.harlley.guardian.application.port.out;

import com.harlley.guardian.domain.enums.AlarmPartition;
import com.harlley.guardian.domain.model.AlarmPanel;
import java.io.IOException;

public interface AlarmControlPort {

    void arm(AlarmPartition partition) throws IOException;

    void disarm(AlarmPartition partition) throws IOException;

    AlarmPanel readState() throws IOException;
}
