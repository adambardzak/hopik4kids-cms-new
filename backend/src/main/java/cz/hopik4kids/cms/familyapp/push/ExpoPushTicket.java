package cz.hopik4kids.cms.familyapp.push;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/** Expo's answer for one message, in request order: {@code status} ok|error, {@code details.error} e.g. DeviceNotRegistered. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExpoPushTicket(String status, String id, String message, Map<String, Object> details) {

    public boolean deviceNotRegistered() {
        return "error".equals(status) && details != null && "DeviceNotRegistered".equals(details.get("error"));
    }
}
