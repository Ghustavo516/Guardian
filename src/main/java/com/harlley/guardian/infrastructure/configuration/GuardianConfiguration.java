package com.harlley.guardian.infrastructure.configuration;

import com.harlley.guardian.application.port.out.AlarmEventPublisherPort;
import com.harlley.guardian.application.usecase.ProcessAlarmEventUseCase;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GuardianConfiguration {

    @Bean
    public ProcessAlarmEventUseCase processAlarmEventUseCase(AlarmEventPublisherPort publisher){
        return new ProcessAlarmEventUseCase(publisher);
    }
}
