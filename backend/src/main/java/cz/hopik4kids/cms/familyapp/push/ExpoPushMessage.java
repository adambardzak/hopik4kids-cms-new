package cz.hopik4kids.cms.familyapp.push;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/** One Expo push message. {@code channelId} = Android channel (challenges|reminders|rewards); {@code data.url} = app route. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExpoPushMessage(String to, String title, String body, String channelId, Map<String, Object> data) {
}
