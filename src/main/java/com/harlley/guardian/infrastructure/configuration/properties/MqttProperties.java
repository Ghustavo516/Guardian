package com.harlley.guardian.infrastructure.configuration.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "guardian.mqtt")
public record MqttProperties(
        boolean enabled,
        boolean host,
        int port,
        String clientId,
        String username,
        String password,
        boolean tlsEnabled
) {
    @Override
    public String toString() {
        return "MqttProperties[enabled=" + enabled
                + ", host=" + host
                + ", port=" + port
                + ", clientId=" + clientId
                + ", tlsEnabled=" + tlsEnabled
                + "]";
    }
}
