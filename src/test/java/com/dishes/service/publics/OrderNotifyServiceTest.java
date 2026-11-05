package com.dishes.service.publics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dishes.extension.DishesSettings;
import com.dishes.service.DishesSettingsService;
import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;

class OrderNotifyServiceTest {

    private DishesSettingsService settingsService;
    private OrderNotifyService notifyService;

    @BeforeEach
    void setUp() {
        settingsService = mock(DishesSettingsService.class);
        when(settingsService.normalizePublicPathForPage(any())).thenAnswer(inv -> {
            var raw = inv.getArgument(0, String.class);
            return (raw == null || raw.isBlank()) ? "/dishes" : raw;
        });
        when(settingsService.normalizeLogoUrl(any())).thenAnswer(inv -> {
            var raw = inv.getArgument(0, String.class);
            return raw == null ? "" : raw.trim();
        });
        notifyService = new OrderNotifyService(settingsService);
    }

    @Test
    void pageUrlUsesConfiguredPublicBaseInsteadOfLoopback() {
        var spec = new DishesSettings.Spec();
        spec.setPublicBaseUrl("https://blog.example.com");
        spec.setPublicAccessUrl("/dishes");

        var request = mockRequest("http://127.0.0.1:8090/apis/plugins/dishes/public/meal-orders", null);
        var pageUrl = notifyService.resolvePublicPageUrl(spec, request);
        assertEquals("https://blog.example.com/dishes", pageUrl);
    }

    @Test
    void pageUrlPrefersBrowserOriginOverPrivateRequestUri() {
        var spec = new DishesSettings.Spec();
        spec.setPublicBaseUrl("");
        spec.setPublicAccessUrl("/menu");

        var request = mockRequest(
            "http://10.0.0.3:8090/apis/plugins/dishes/public/meal-orders",
            "https://halo.example.com"
        );
        var pageUrl = notifyService.resolvePublicPageUrl(spec, request);
        assertEquals("https://halo.example.com/menu", pageUrl);
    }

    @Test
    void logoUrlUsesPublicAssetsPath() {
        var spec = new DishesSettings.Spec();
        spec.setPublicBaseUrl("https://blog.example.com");
        spec.setPublicLogoUrl("");

        var request = mockRequest("http://127.0.0.1:8090/x", null);
        var logo = notifyService.resolveLogoUrl(spec, request);
        assertTrue(logo.startsWith("https://blog.example.com/plugins/dishes/assets/dishes-frontend/"));
    }

    private static ServerHttpRequest mockRequest(String uri, String origin) {
        var request = mock(ServerHttpRequest.class);
        var headers = new HttpHeaders();
        if (origin != null) {
            headers.set(HttpHeaders.ORIGIN, origin);
        }
        when(request.getHeaders()).thenReturn(headers);
        when(request.getURI()).thenReturn(URI.create(uri));
        return request;
    }
}
