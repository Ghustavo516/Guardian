package com.harlley.guardian.application.port.out;

import com.harlley.guardian.domain.model.AlarmPanel;

public interface AlarmPanelStatePublisherPort {

    void publish(AlarmPanel panel);

    default void unavailable() {}
}
