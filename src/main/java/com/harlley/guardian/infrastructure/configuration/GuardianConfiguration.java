package com.harlley.guardian.infrastructure.configuration;

import com.harlley.guardian.application.port.out.AlarmControlPort;
import com.harlley.guardian.application.port.out.AlarmEventPublisherPort;
import com.harlley.guardian.application.port.out.AlarmSilentModePort;
import com.harlley.guardian.application.usecase.ControlAlarmUseCase;
import com.harlley.guardian.application.usecase.ControlSilentModeUseCase;
import com.harlley.guardian.application.usecase.ProcessAlarmEventUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class GuardianConfiguration {

    @Bean
    public ProcessAlarmEventUseCase processAlarmEventUseCase(AlarmEventPublisherPort publisher){
        return new ProcessAlarmEventUseCase(publisher);
    }

    @Bean
    public ControlAlarmUseCase controlAlarmUseCase(AlarmControlPort alarmControlPort, @Value("${guardian.intelbras.control-confirmation-timeout-seconds:90}") long timeoutSeconds) {
        return new ControlAlarmUseCase(alarmControlPort, Duration.ofSeconds(timeoutSeconds));
    }

    @Bean
    @ConditionalOnBean(AlarmSilentModePort.class)
    public ControlSilentModeUseCase controlSilentModeUseCase(AlarmSilentModePort alarmSilentModePort) {
        return new ControlSilentModeUseCase(alarmSilentModePort);
    }
}
