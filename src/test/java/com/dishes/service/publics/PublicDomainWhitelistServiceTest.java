package com.dishes.service.publics;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dishes.api.BusinessErrorCode;
import com.dishes.api.BusinessException;
import com.dishes.extension.DishesSettings;
import com.dishes.service.DishesSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.reactive.ServerHttpRequest;

class PublicDomainWhitelistServiceTest {

    private DishesSettingsService settingsService;
    private PublicDomainWhitelistService service;

    @BeforeEach
    void setUp() {
        settingsService = mock(DishesSettingsService.class);
        service = new PublicDomainWhitelistService(settingsService);
    }

    @Test
    void emptyWhitelistAllowsSameOriginPost() {
        when(settingsService.safeReadSpec()).thenReturn(specWithWhitelist(""));
        var request = request(HttpMethod.POST, "https://blog.example", "blog.example");
        assertDoesNotThrow(() -> service.ensureAllowed(request));
    }

    @Test
    void emptyWhitelistRejectsCrossOriginPost() {
        when(settingsService.safeReadSpec()).thenReturn(specWithWhitelist(""));
        var request = request(HttpMethod.POST, "https://evil.example", "blog.example");
        var ex = assertThrows(BusinessException.class, () -> service.ensureAllowed(request));
        assertEquals(BusinessErrorCode.ACCESS_DENIED, ex.code());
    }

    @Test
    void emptyWhitelistAllowsCrossOriginGet() {
        when(settingsService.safeReadSpec()).thenReturn(specWithWhitelist(""));
        var request = request(HttpMethod.GET, "https://evil.example", "blog.example");
        assertDoesNotThrow(() -> service.ensureAllowed(request));
    }

    @Test
    void configuredWhitelistAllowsListedOriginEvenIfHostDiffers() {
        when(settingsService.safeReadSpec()).thenReturn(specWithWhitelist("dishes.example"));
        var request = request(HttpMethod.POST, "https://dishes.example", "blog.example");
        assertDoesNotThrow(() -> service.ensureAllowed(request));
    }

    @Test
    void configuredWhitelistRejectsUnlistedOrigin() {
        when(settingsService.safeReadSpec()).thenReturn(specWithWhitelist("dishes.example"));
        var request = request(HttpMethod.POST, "https://evil.example", "blog.example");
        var ex = assertThrows(BusinessException.class, () -> service.ensureAllowed(request));
        assertEquals(BusinessErrorCode.ACCESS_DENIED, ex.code());
    }

    private static DishesSettings.Spec specWithWhitelist(String whitelist) {
        var spec = new DishesSettings.Spec();
        spec.setPublicDomainWhitelist(whitelist);
        return spec;
    }

    private static ServerHttpRequest request(HttpMethod method, String origin, String host) {
        var request = mock(ServerHttpRequest.class);
        var headers = new HttpHeaders();
        if (origin != null) {
            headers.set(HttpHeaders.ORIGIN, origin);
        }
        headers.set(HttpHeaders.HOST, host);
        when(request.getMethod()).thenReturn(method);
        when(request.getHeaders()).thenReturn(headers);
        return request;
    }
}
