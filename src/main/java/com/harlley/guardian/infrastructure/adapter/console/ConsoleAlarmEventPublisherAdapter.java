package com.harlley.guardian.infrastructure.adapter.console;

import com.harlley.guardian.application.port.out.AlarmEventPublisherPort;
import com.harlley.guardian.domain.model.AlarmEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(
        prefix = "guardian.mqtt",
        name = "enabled",
        havingValue = "false",
        matchIfMissing = true
)
public class ConsoleAlarmEventPublisherAdapter implements AlarmEventPublisherPort {

    @Override
    public void publish(AlarmEvent event) {
        log.info(
                "Evento: {} | Zona: {} | Sem fio: {} | Horário: {}",
                event.type(),
                event.zoneNumber(),
                event.wireless(),
                event.observedAt()
        );
    }
}