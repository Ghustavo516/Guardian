package com.harlley.guardian.infrastructure.configuration.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "guardian.intelbras")
public record IntelbrasProperties (

    @NotBlank
    String host,

    @Min(1)
    @Max(65535)
    int port,

    @NotBlank
    String bindAddress
){
}
