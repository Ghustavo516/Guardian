package com.harlley.guardian.infrastructure.adapter.intelbras;

import com.harlley.guardian.infrastructure.adapter.intelbras.connection.IntelbrasTcpClient;
import com.harlley.guardian.infrastructure.configuration.properties.IntelbrasProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(
        classes = IntelbrasSilentModeIT.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE
)
class IntelbrasSilentModeIT {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(IntelbrasProperties.class)
    @Import(IntelbrasTcpClient.class)
    static class Config {
    }

    @Autowired
    private IntelbrasTcpClient tcpClient;

    @Value("${guardian.intelbras.programming-password}")
    private String password;

    @Test
    void shouldReadSilentMode() throws Exception {
        boolean enabled = tcpClient.readSilentMode(password);
        System.out.println("MODO SILENCIOSO: " + (enabled ? "ATIVADO" : "DESATIVADO"));
    }

    @Test
    void shouldChangeSilentMode() throws Exception {

        boolean original = tcpClient.readSilentMode(password);

        try {
            tcpClient.setSilentMode(password, !original);
            boolean updated = tcpClient.readSilentMode(password);
            assertEquals(!original, updated);
            System.out.println(
                    "MODO SILENCIOSO ALTERADO: " +
                            (updated ? "ATIVADO" : "DESATIVADO")
            );

        } finally {
            tcpClient.setSilentMode(password, original);
            boolean restored = tcpClient.readSilentMode(password);
            assertEquals(original, restored);
            System.out.println(
                    "CONFIGURAÇÃO ORIGINAL RESTAURADA: " +
                            (restored ? "ATIVADO" : "DESATIVADO")
            );
        }
    }
}