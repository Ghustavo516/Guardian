package com.harlley.guardian.application.port.out;

import com.harlley.guardian.domain.model.AlarmEvent;

public interface AlarmEventPublisherPort {

    void publish(AlarmEvent event);
}
