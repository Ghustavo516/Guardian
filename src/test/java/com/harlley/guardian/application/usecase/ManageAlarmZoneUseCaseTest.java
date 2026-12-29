package com.harlley.guardian.application.usecase;

import com.harlley.guardian.application.port.out.AdminPinVerifierPort;
import com.harlley.guardian.application.port.out.AlarmZoneManagementPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ManageAlarmZoneUseCaseTest {

    private static final String PIN = "123456";
    private static final int ZONE = 30;

    private AdminPinVerifierPort pinVerifier;
    private AlarmZoneManagementPort zoneManagement;
    private ManageAlarmZoneUseCase useCase;

    @BeforeEach
    void setUp() {
        pinVerifier = mock(AdminPinVerifierPort.class);
        zoneManagement = mock(AlarmZoneManagementPort.class);

        useCase = new ManageAlarmZoneUseCase(
                pinVerifier,
                zoneManagement
        );

        when(pinVerifier.verify(PIN)).thenReturn(true);
    }

    @Test
    void shouldBypassZone() throws IOException {

        when(zoneManagement.isBypassed(ZONE))
                .thenReturn(false, true);

        useCase.bypass(ZONE, PIN);

        verify(zoneManagement).setBypassed(ZONE, true);
        verify(zoneManagement, times(2)).isBypassed(ZONE);
    }

    @Test
    void shouldReactivateZone() throws IOException {

        when(zoneManagement.isBypassed(ZONE))
                .thenReturn(true, false);

        useCase.reactivate(ZONE, PIN);

        verify(zoneManagement).setBypassed(ZONE, false);
        verify(zoneManagement, times(2)).isBypassed(ZONE);
    }

    @Test
    void shouldRejectInvalidPin() {

        assertThrows(SecurityException.class,
                () -> useCase.bypass(ZONE, "999999"));

        verifyNoInteractions(zoneManagement);
    }

    @Test
    void shouldRejectInvalidZone() {

        assertThrows(IllegalArgumentException.class,
                () -> useCase.bypass(20, PIN));

        verifyNoInteractions(zoneManagement);
    }

    @Test
    void shouldNotBypassAlreadyBypassedZone() throws IOException {

        when(zoneManagement.isBypassed(ZONE)).thenReturn(true);

        useCase.bypass(ZONE, PIN);

        verify(zoneManagement, never())
                .setBypassed(anyInt(), anyBoolean());
    }

    @Test
    void shouldNotReactivateAlreadyActiveZone() throws IOException {

        when(zoneManagement.isBypassed(ZONE)).thenReturn(false);

        useCase.reactivate(ZONE, PIN);

        verify(zoneManagement, never())
                .setBypassed(anyInt(), anyBoolean());
    }

    @Test
    void shouldRejectUnconfirmedOperation() throws IOException {

        when(zoneManagement.isBypassed(ZONE))
                .thenReturn(false, false);

        assertThrows(IOException.class,
                () -> useCase.bypass(ZONE, PIN));

        verify(zoneManagement, times(1))
                .setBypassed(ZONE, true);
    }

    @Test
    void shouldNotRetryAfterCommunicationFailure() throws IOException {
        when(zoneManagement.isBypassed(ZONE)).thenReturn(false);

        doThrow(new IOException("Falha de comunicação"))
                .when(zoneManagement)
                .setBypassed(ZONE, true);

        assertThrows(IOException.class,
                () -> useCase.bypass(ZONE, PIN));

        verify(zoneManagement, times(1))
                .setBypassed(ZONE, true);
    }
}