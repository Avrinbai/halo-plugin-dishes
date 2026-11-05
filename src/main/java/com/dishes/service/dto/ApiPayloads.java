package com.dishes.service.dto;

import com.dishes.domain.DishesStore;
import com.dishes.extension.DishesSettings;
import java.time.LocalDate;
import java.util.Map;

public final class ApiPayloads {

    private ApiPayloads() {}

    public static Map<String, Object> idCreated(long id) {
        return Map.of("id", id);
    }

    public static Map<String, Object> updated(long id) {
        return Map.of("updated", true, "id", id);
    }

    public static Map<String, Object> deleted(long id) {
        return Map.of("deleted", true, "id", id);
    }

    public static Map<String, Object> updatedOnly() {
        return Map.of("updated", true);
    }

    public static Map<String, Object> itemList(Object items) {
        return Map.of("items", items);
    }

    public static Map<String, Object> pagedRange(LocalDate fromDate, LocalDate toDate, Map<String, Object> result) {
        return Map.of(
            "range", Map.of("from", fromDate.toString(), "to", toDate.toString()),
            "items", result.get("items"),
            "meta", Map.of("total", result.get("total"), "limit", result.get("limit"), "offset", result.get("offset"))
        );
    }

    public static Map<String, Object> orderDetail(DishesStore.Order order, Object orderApi) {
        return Map.of(
            "id", order.id(),
            "orderDate", order.orderDate().toString(),
            "mealPeriod", Map.of(
                "id", order.mealPeriod().id(),
                "code", order.mealPeriod().code(),
                "name", order.mealPeriod().name()
            ),
            "order", orderApi
        );
    }

    public static Map<String, Object> settingsPayload(DishesSettings.Spec spec, String mode) {
        var basic = new java.util.LinkedHashMap<String, Object>();
        basic.put("accessMode", mode);
        basic.put("accessPassword", spec.getAccessPassword() == null ? "" : spec.getAccessPassword());
        basic.put("accessPasswordSet", spec.getAccessPassword() != null && !spec.getAccessPassword().isBlank());
        basic.put("publicAccessUrl", spec.getPublicAccessUrl() == null ? "" : spec.getPublicAccessUrl());
        basic.put("publicLogoUrl", spec.getPublicLogoUrl() == null ? "" : spec.getPublicLogoUrl());
        basic.put("publicSiteTitle", spec.getPublicSiteTitle() == null ? "" : spec.getPublicSiteTitle());
        basic.put("publicBrandTitle", spec.getPublicBrandTitle() == null ? "" : spec.getPublicBrandTitle());
        basic.put("publicBrandSubtitle", spec.getPublicBrandSubtitle() == null ? "" : spec.getPublicBrandSubtitle());
        basic.put("publicDomainWhitelist", spec.getPublicDomainWhitelist() == null ? "" : spec.getPublicDomainWhitelist());
        basic.put("defaultPublicAccessUrl", "/dishes");

        var notify = new java.util.LinkedHashMap<String, Object>();
        notify.put("enabled", spec.getNotifyEnabled() != null && spec.getNotifyEnabled());
        notify.put("channel", spec.getNotifyChannel() == null ? "" : spec.getNotifyChannel());
        notify.put("webhookUrl", spec.getNotifyWebhookUrl() == null ? "" : spec.getNotifyWebhookUrl());
        notify.put("publicBaseUrl", spec.getPublicBaseUrl() == null ? "" : spec.getPublicBaseUrl());
        notify.put("orderNowEnabled", spec.getNotifyOrderNowEnabled() == null || spec.getNotifyOrderNowEnabled());
        notify.put("orderReservationEnabled", spec.getNotifyOrderReservationEnabled() != null && spec.getNotifyOrderReservationEnabled());

        return Map.of("basic", basic, "notify", notify);
    }
}
